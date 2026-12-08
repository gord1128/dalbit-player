package app.dalbit.player.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.util.Locale

/**
 * Identifies a media file with one key no matter which URI opened it, so the library keeps a single
 * entry per file. Keys look like `local:<volume>/<path>`; an unidentified URI falls back to its string.
 */
object MediaKeys {
    private const val EXTERNAL_STORAGE_DOCUMENTS = "com.android.externalstorage.documents"
    private const val MEDIA_DOCUMENTS = "com.android.providers.media.documents"
    private const val PRIMARY = "primary"

    /** Same file, same string. Never throws; returns [uri.toString] when the file cannot be identified. */
    fun of(context: Context, uri: Uri): String = runCatching {
        val key: String? = when {
            uri.authority == MediaStore.AUTHORITY -> fromMediaStoreUri(context, uri)
            uri.authority == MEDIA_DOCUMENTS ->
                MediaStore.getMediaUri(context, uri)?.let { fromMediaStoreUri(context, it) }
            uri.authority == EXTERNAL_STORAGE_DOCUMENTS ->
                if (DocumentsContract.isDocumentUri(context, uri))
                    fromExternalStorageDocumentId(DocumentsContract.getDocumentId(uri))
                else null
            uri.scheme == "file" -> uri.path?.let { fromFilePath(it) }
            else -> null
        }
        key ?: uri.toString()
    }.getOrElse { uri.toString() }

    /** `local:primary/...` from a MediaStore row; null when the file name is unknown. */
    internal fun fromMediaStore(volumeName: String?, relativePath: String?, displayName: String?): String? {
        val name = displayName ?: return null
        if (name.isBlank()) return null
        return key(volumeKey(volumeName), relativePath.orEmpty() + "/" + name)
    }

    /** `local:...` from an externalstorage.documents document ID, e.g. `primary:Movies/A/b.mkv`. */
    internal fun fromExternalStorageDocumentId(documentId: String): String? {
        val separator = documentId.indexOf(':')
        if (separator <= 0) return null
        val volume = documentId.substring(0, separator)
        val path = documentId.substring(separator + 1)
        if (volume.isBlank() || path.split('/').none { it.isNotBlank() }) return null
        return when (volume.lowercase(Locale.ROOT)) {
            "raw" -> fromFilePath(path)
            "home" -> key(PRIMARY, "Documents/$path")
            else -> key(volumeKey(volume), path)
        }
    }

    /** `local:...` from a percent-decoded absolute file path; null when the volume is ambiguous. */
    internal fun fromFilePath(path: String): String? {
        val segments = path.split('/').filter { it.isNotEmpty() }
        if (segments.size < 2) return null
        return when {
            segments[0] == "sdcard" -> key(PRIMARY, segments.drop(1).joinToString("/"))
            segments[0] != "storage" -> null
            segments.size < 3 -> null
            segments[1] == "emulated" ->
                if (segments.size > 3 && segments[2] == "0")
                    key(PRIMARY, segments.drop(3).joinToString("/")) else null
            segments[1] == "self" ->
                if (segments.size > 3 && segments[2] == "primary")
                    key(PRIMARY, segments.drop(3).joinToString("/")) else null
            else -> key(volumeKey(segments[1]), segments.drop(2).joinToString("/"))
        }
    }

    private fun fromMediaStoreUri(context: Context, uri: Uri): String? {
        // Columns follow this projection's order.
        val projection = arrayOf(
            MediaStore.MediaColumns.VOLUME_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.DISPLAY_NAME,
        )
        return context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            fromMediaStore(cursor.getString(0), cursor.getString(1), cursor.getString(2))
        }
    }

    private fun volumeKey(volumeName: String?): String {
        val name = volumeName?.trim().orEmpty()
        return when (name.lowercase(Locale.ROOT)) {
            "", "external", "external_primary", "primary" -> PRIMARY
            else -> name.uppercase(Locale.ROOT)
        }
    }

    /** Null when no file name remains: a bare volume never identifies a file. */
    private fun key(volume: String, path: String): String? {
        val normalized = path.split('/').filter { it.isNotEmpty() }.joinToString("/")
        return if (normalized.isEmpty()) null else "local:$volume/$normalized"
    }
}
