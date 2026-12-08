package app.dalbit.player.subtitles

import android.net.Uri
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.UUID

/** A font next to a video; [open] fetches the bytes and may do network or SAF reads. */
class FontSource(val name: String, val size: Long, val open: () -> InputStream)

/**
 * Normalized subtitle cache and mpv font folder shared by local and SMB playback.
 * Subtitles live in `root/<kind>/<sha256(source) prefix>/<original name>` so same-named files from
 * different folders never collide; fonts are replaced only when their set changes.
 */
class SidecarCache(
    private val root: File,
    private val fontsDirectory: File,
) {
    private val lock = Any()

    /** Drops the cached subtitles of one source kind ("local" or "smb"). */
    fun clear(kind: String) {
        synchronized(lock) { File(root, kind).deleteRecursively() }
    }

    fun write(
        kind: String,
        source: String,
        readUri: Uri,
        name: String,
        bytes: ByteArray,
        charset: Charset?,
    ): SidecarFile {
        val normalized = SubtitleNormalizer.normalize(bytes, name, charset)
        // The file keeps its original name because mpv shows it as the track title.
        val directory = File(File(root, kind), sha256(source).take(16))
        val file = File(directory, File(name).name)
        synchronized(lock) {
            directory.mkdirs()
            file.writeText(normalized.cleanText, Charsets.UTF_8)
        }
        return SidecarFile(file, source, readUri)
    }

    /** Rewrites [file] from [bytes]; the cache directory is recreated when the OS cleared it. */
    fun rewrite(file: SidecarFile, bytes: ByteArray, charset: Charset?) {
        val normalized = SubtitleNormalizer.normalize(bytes, file.file.name, charset)
        synchronized(lock) {
            val directory = file.file.parentFile ?: error("subtitle has no parent directory")
            directory.mkdirs()
            val temporary = File(directory, file.file.name + ".tmp")
            temporary.writeText(normalized.cleanText, Charsets.UTF_8)
            val renamed = temporary.renameTo(file.file)
            if (!renamed) temporary.delete()
            check(renamed) { "subtitle rewrite failed" }
        }
    }

    /**
     * Stages fonts for mpv. Each source is downloaded outside the lock into its own staging directory,
     * then the font directory is swapped under the lock. An empty list clears the previous video's
     * fonts. [shouldCommit] is re-checked under the lock, so a canceled preparation cannot overwrite
     * the next video's fonts.
     */
    fun stageFonts(fonts: List<FontSource>, shouldCommit: () -> Boolean = { true }) {
        val wanted = fonts.associate { File(it.name).name to it.size }
        val current = synchronized(lock) { fontsDirectory.listFiles().orEmpty().associate { it.name to it.length() } }
        if (wanted == current) return

        val directory = fontsDirectory.absoluteFile
        val staging = File(directory.parentFile, directory.name + ".staging-" + UUID.randomUUID())
        try {
            staging.mkdirs()
            var total = 0L
            for (font in fonts) {
                if (total >= MAX_FONT_BYTES) break
                val target = File(staging, File(font.name).name)
                // The budget is enforced while copying, so one oversized font never lands on disk whole.
                val copied = runCatching {
                    font.open().use { input -> target.outputStream().use { output -> copyCapped(input, output, MAX_FONT_BYTES - total) } }
                }.getOrNull()
                if (copied == null) {
                    target.delete()
                    continue
                }
                if (copied < 0) {
                    target.delete()
                    break
                }
                total += copied
            }
            synchronized(lock) {
                if (!shouldCommit()) return
                fontsDirectory.deleteRecursively()
                if (!staging.renameTo(fontsDirectory)) staging.copyRecursively(fontsDirectory, overwrite = true)
            }
        } finally {
            staging.deleteRecursively()
        }
    }

    /** Copies at most [budget] bytes; -1 when the source is larger. */
    private fun copyCapped(input: InputStream, output: java.io.OutputStream, budget: Long): Long {
        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return copied
            copied += read
            if (copied > budget) return -1
            output.write(buffer, 0, read)
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        const val MAX_SUBTITLE_BYTES = 10L * 1024 * 1024
        val FONT_EXTENSIONS: Set<String> = setOf("ttf", "otf", "ttc")
    }
}

private const val MAX_FONT_BYTES = 100L * 1024 * 1024
