package app.dalbit.player.update

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request

/** Downloads an APK into cacheDir/updates, replacing any earlier download. */
class UpdateDownloader(
    cacheDir: File,
    private val client: OkHttpClient = UpdateFeed.client(),
) {
    private val dir = File(cacheDir, "updates")
    val target = File(dir, "dalbit-update.apk")

    /** Deletes any earlier download (already installed, or abandoned with the old process). */
    fun clear() {
        dir.listFiles()?.forEach { it.deleteRecursively() }
    }

    /** Blocking download; [onProgress] gets 0f..1f only when a total size is known. */
    suspend fun download(url: String, expectedBytes: Long?, onProgress: (Float?) -> Unit): File {
        dir.mkdirs()
        clear()
        val temp = File(dir, "dalbit-update.apk.tmp")
        try {
            if (!UpdateFeed.isAllowedUrl(url)) throw IOException("plain http download")
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("empty body")
                val total = body.contentLength().takeIf { it > 0L } ?: expectedBytes?.takeIf { it > 0L }
                var lastPercent = -1
                body.byteStream().use { input ->
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            if (total != null) {
                                val percent = ((copied * 100) / total).toInt()
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress((copied.toFloat() / total).coerceIn(0f, 1f))
                                }
                            }
                        }
                        output.flush()
                        output.fd.sync()
                    }
                }
            }
            if (target.exists() && !target.delete()) throw IOException("cannot replace download")
            if (!temp.renameTo(target)) throw IOException("cannot rename download")
            return target
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
    }
}
