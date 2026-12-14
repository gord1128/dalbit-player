package app.dalbit.player.playback

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.security.MessageDigest

/**
 * Last-frame thumbnails for "이어서 보기": mpv writes a full-size frame, this store shrinks it to a
 * small JPEG named `<key hash>-<capture time>.jpg` (a new name per capture, so the UI reloads it),
 * keeps one file per video and caps the folder size. Blocking IO: call off the main thread,
 * except [newFrameFile], which only builds a path.
 */
class ThumbnailStore(
    private val directory: File,
    private val maxBytes: Long = 50L * 1024 * 1024,
    /** Wide enough for the full-width "이어서 보기" strip on a tablet without visible upscaling. */
    private val width: Int = 960,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Where mpv should write the raw frame; [finish] consumes and deletes it. */
    fun newFrameFile(): File {
        directory.mkdirs()
        return File(directory, "frame-${System.nanoTime()}.png")
    }

    /** Shrinks [frame] into this video's thumbnail and returns its path, or null if the frame is unreadable. */
    @Synchronized
    fun finish(key: String, frame: File): String? {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(frame.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= width) sample *= 2
            val decoded = BitmapFactory.decodeFile(frame.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
            val height = (decoded.height.toLong() * width / decoded.width).toInt().coerceAtLeast(1)
            val scaled = if (decoded.width == width) decoded else Bitmap.createScaledBitmap(decoded, width, height, true)
            val prefix = prefixOf(key)
            val target = File(directory, "$prefix-${clock()}.jpg")
            try {
                target.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            } catch (error: Exception) {
                target.delete()
                throw error
            } finally {
                if (scaled !== decoded) scaled.recycle()
                decoded.recycle()
            }
            directory.listFiles { file -> file.name.startsWith("$prefix-") && file != target }?.forEach(File::delete)
            trim()
            return target.path
        } finally {
            frame.delete()
        }
    }

    /**
     * Renames an existing thumbnail to the new key's prefix, keeping its capture timestamp so the UI
     * reloads it. Returns the new absolute path, or null when the file is missing or outside this folder.
     */
    @Synchronized
    fun rekey(oldPath: String?, newKey: String): String? {
        val file = oldPath?.let(::File) ?: return null
        if (file.extension != "jpg") return null
        if (file.parentFile?.canonicalPath != directory.canonicalPath) return null
        val suffix = file.name.substringAfter('-', "")
        if (suffix.isEmpty() || !file.isFile) return null
        val target = File(directory, "${prefixOf(newKey)}-$suffix")
        if (!file.renameTo(target)) return null
        return target.absolutePath
    }

    /** Deletes a thumbnail this store wrote; paths outside its folder are ignored. */
    @Synchronized
    fun remove(path: String?) {
        val file = path?.let(::File) ?: return
        if (file.parentFile?.canonicalPath == directory.canonicalPath) file.delete()
    }

    @Synchronized
    fun sizeBytes(): Long = thumbnails().sumOf { it.length() }

    @Synchronized
    fun clear() {
        directory.listFiles()?.forEach(File::delete)
    }

    /**
     * Oldest thumbnails go first until the folder fits [maxBytes]. Raw frames left behind by a
     * capture that never finished (process death) are swept here too.
     */
    @Synchronized
    fun trim() {
        val staleBefore = clock() - STALE_FRAME_MILLIS
        directory.listFiles { file -> file.extension == "png" && file.lastModified() < staleBefore }?.forEach(File::delete)
        var total = sizeBytes()
        if (total <= maxBytes) return
        for (file in thumbnails().sortedBy { it.lastModified() }) {
            if (total <= maxBytes) break
            val size = file.length()
            if (file.delete()) total -= size
        }
    }

    private fun thumbnails(): List<File> = directory.listFiles { file -> file.extension == "jpg" }?.toList().orEmpty()

    private fun prefixOf(key: String): String =
        MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    private companion object {
        const val STALE_FRAME_MILLIS = 60_000L
    }
}
