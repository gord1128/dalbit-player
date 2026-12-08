package app.dalbit.player.subtitles

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset
import java.security.MessageDigest

/**
 * A normalized subtitle in the cache. [source] is the stable key of the original file (used for
 * per-video memory); [readUri] re-reads it, or is null when it cannot be re-read (e.g. SMB).
 */
data class SidecarFile(val file: File, val source: String, val readUri: Uri?)

/** Sidecar subtitles found for a local video; [folderAccessible] is false without a folder grant covering it. */
data class SidecarResult(val subtitles: List<SidecarFile>, val folderAccessible: Boolean)

/**
 * Finds same-named subtitles and fonts next to a local (SAF) video through persisted folder grants,
 * normalizes subtitles into the cache and stages fonts into mpv's sub-fonts-dir.
 */
class LocalSidecars(
    context: Context,
    private val fontsDirectory: File,
) {
    private val context = context.applicationContext
    private val resolver = context.contentResolver
    private val subtitleDirectory = File(context.cacheDir, "subtitles/local")
    private val lock = Mutex()

    /**
     * [reset] drops the previous video's cached subtitles (initial search only, never on a rescan).
     * [charsetFor] returns the remembered forced charset of a source key, null for detection.
     */
    suspend fun prepare(
        video: Uri,
        videoName: String,
        reset: Boolean,
        isCurrent: () -> Boolean,
        charsetFor: (String) -> Charset?,
    ): SidecarResult = withContext(Dispatchers.IO) {
        // Clear before the (possibly slow) folder lookup so a file picked meanwhile is never deleted.
        if (reset) lock.withLock { if (isCurrent()) subtitleDirectory.deleteRecursively() }
        val folder = runCatching { findFolder(video, videoName) }
            .onFailure { Log.w(TAG, "folder lookup failed for $video", it) }.getOrNull()
        val children = folder?.let { runCatching { children(it.tree, it.documentId) }.getOrNull() }.orEmpty()
        Log.i(TAG, "sidecars: folder=${folder?.documentId} entries=${children.size}")
        lock.withLock {
            if (!isCurrent()) return@withLock SidecarResult(emptyList(), folder != null)
            stageFonts(folder, children)
            val byName = children.associateBy { it.name }
            val subtitles = SubtitleMatcher.match(videoName, children.map { it.name }).mapNotNull { name ->
                val child = byName.getValue(name)
                if (child.size > MAX_SUBTITLE_BYTES) return@mapNotNull null
                // The plain document URI stays the same whichever folder grant covers the file.
                val source = DocumentsContract.buildDocumentUri(folder!!.tree.authority, child.documentId).toString()
                val readUri = child.uri(folder.tree)
                runCatching { write(source, readUri, name, charsetFor(source)) }.getOrNull()
            }
            SidecarResult(subtitles, folder != null)
        }
    }

    /** Normalizes a user-picked subtitle into the cache; null when it is not a supported, readable subtitle. */
    suspend fun import(subtitle: Uri, charset: Charset?): SidecarFile? = withContext(Dispatchers.IO) {
        val name = runCatching { displayName(subtitle) }.getOrNull() ?: return@withContext null
        if (name.substringAfterLast('.', "").lowercase() !in SubtitleMatcher.SUBTITLE_EXTENSIONS) return@withContext null
        runCatching { lock.withLock { write(subtitle.toString(), subtitle, name, charset) } }.getOrNull()
    }

    /** Rewrites [subtitle]'s cache file from its source with [charset] (null = detection). */
    suspend fun reencode(subtitle: SidecarFile, charset: Charset?): Boolean = withContext(Dispatchers.IO) {
        val readUri = subtitle.readUri ?: return@withContext false
        runCatching {
            val bytes = readCapped(readUri)
            val normalized = SubtitleNormalizer.normalize(bytes, subtitle.file.name, charset)
            lock.withLock {
                // The OS may clear the cache directory between runs; recreate it before writing.
                subtitle.file.parentFile?.mkdirs()
                val temporary = File(subtitle.file.parentFile, subtitle.file.name + ".tmp")
                temporary.writeText(normalized.cleanText, Charsets.UTF_8)
                val renamed = temporary.renameTo(subtitle.file)
                if (!renamed) temporary.delete()
                check(renamed)
            }
        }.isSuccess
    }

    private fun write(source: String, readUri: Uri, name: String, charset: Charset?): SidecarFile {
        val bytes = readCapped(readUri)
        val normalized = SubtitleNormalizer.normalize(bytes, name, charset)
        // One directory per source keeps same-named files from different folders apart; the file
        // keeps its original name because mpv shows it as the track title.
        val directory = File(subtitleDirectory, sha256(source).take(16)).apply { mkdirs() }
        val file = File(directory, File(name).name)
        file.writeText(normalized.cleanText, Charsets.UTF_8)
        return SidecarFile(file, source, readUri)
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Reads at most [MAX_SUBTITLE_BYTES]; some providers report no size, so the stream itself is bounded. */
    private fun readCapped(uri: Uri): ByteArray = resolver.openInputStream(uri)!!.use { input ->
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            check(output.size() <= MAX_SUBTITLE_BYTES) { "subtitle too large" }
        }
        output.toByteArray()
    }

    /** Fonts in the video folder and its fonts/ child; the directory is rewritten only when the set changes. */
    private fun stageFonts(folder: Folder?, children: List<Child>) {
        val fonts = if (folder == null) emptyList() else buildList {
            addAll(children.filter { it.isFont })
            children.filter { it.isDirectory && it.name.equals("fonts", ignoreCase = true) }.forEach { dir ->
                runCatching { children(folder.tree, dir.documentId) }.getOrNull()?.filter { it.isFont }?.let(::addAll)
            }
        }.distinctBy { it.name.lowercase() }
        val wanted = fonts.associate { it.name to it.size }
        val staged = fontsDirectory.listFiles().orEmpty().associate { it.name to it.length() }
        if (wanted == staged) return
        fontsDirectory.deleteRecursively()
        fontsDirectory.mkdirs()
        var total = 0L
        for (font in fonts) {
            if (total + font.size > MAX_FONT_BYTES) break
            runCatching {
                resolver.openInputStream(font.uri(folder!!.tree))!!.use { input ->
                    File(fontsDirectory, font.name).outputStream().use { input.copyTo(it) }
                }
                total += font.size
            }
        }
    }

    private fun findFolder(video: Uri, videoName: String): Folder? {
        val trees = resolver.persistedUriPermissions
            .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .map { it.uri }
        if (trees.isEmpty()) return null
        if (video.authority == EXTERNAL_STORAGE && DocumentsContract.isDocumentUri(context, video)) {
            // Path-like ids ("primary:Movies/Show/ep01.mkv"): the covering tree is a prefix.
            val documentId = DocumentsContract.getDocumentId(video)
            val tree = trees.filter { it.authority == EXTERNAL_STORAGE }
                .map { it to DocumentsContract.getTreeDocumentId(it) }
                .filter { (_, root) -> documentId.startsWith(if (root.endsWith(':')) root else "$root/") }
                .maxByOrNull { (_, root) -> root.length } ?: return null
            val parent = if ('/' in documentId) documentId.substringBeforeLast('/') else documentId.substringBefore(':') + ":"
            return Folder(tree.first, parent)
        }
        // Opaque ids (e.g. the picker's Videos tab): search the granted trees by name and size.
        val size = querySize(video) ?: return null
        return trees.firstNotNullOfOrNull { tree -> search(tree, videoName, size) }
    }

    private fun search(tree: Uri, name: String, size: Long): Folder? {
        var level = listOf(DocumentsContract.getTreeDocumentId(tree))
        var visited = 0
        repeat(MAX_SEARCH_DEPTH) {
            val next = mutableListOf<String>()
            for (directory in level) {
                if (++visited > MAX_SEARCH_DIRECTORIES) return null
                val entries = runCatching { children(tree, directory) }.getOrNull() ?: continue
                if (entries.any { !it.isDirectory && it.name == name && it.size == size }) return Folder(tree, directory)
                entries.filter { it.isDirectory }.mapTo(next) { it.documentId }
            }
            level = next
        }
        return null
    }

    private fun children(tree: Uri, documentId: String): List<Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
        return resolver.query(uri, projection, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1) ?: continue
                    add(Child(cursor.getString(0), name, cursor.getString(2) == Document.MIME_TYPE_DIR, cursor.getLong(3)))
                }
            }
        }.orEmpty()
    }

    private fun displayName(uri: Uri): String? = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }

    // MediaStore can report a NULL size for freshly added files; the descriptor size is authoritative.
    private fun querySize(uri: Uri): Long? = resolver.openFileDescriptor(uri, "r")?.use { it.statSize }?.takeIf { it >= 0 }

    private data class Folder(val tree: Uri, val documentId: String)

    private data class Child(val documentId: String, val name: String, val isDirectory: Boolean, val size: Long) {
        val isFont get() = !isDirectory && name.substringAfterLast('.', "").lowercase() in FONT_EXTENSIONS
        fun uri(tree: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
    }

    private companion object {
        const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"
        val FONT_EXTENSIONS = setOf("ttf", "otf", "ttc")
        const val MAX_SUBTITLE_BYTES = 10L * 1024 * 1024
        const val MAX_FONT_BYTES = 100L * 1024 * 1024
        const val MAX_SEARCH_DEPTH = 4
        const val MAX_SEARCH_DIRECTORIES = 300
        const val TAG = "DalbitSidecars"
    }
}
