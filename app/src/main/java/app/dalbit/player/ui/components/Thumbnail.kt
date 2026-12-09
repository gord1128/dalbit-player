package app.dalbit.player.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decoded thumbnails, so rows that recompose or re-enter the list show their frame at once. */
private object ThumbnailCache : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

/**
 * Decodes a cached last-frame thumbnail off the main thread. A recapture writes a new file name
 * (ThumbnailStore puts the capture time in it), so keying on [path] alone picks up the new frame.
 * [maxWidthPx] > 0 decodes a power-of-two downsample that is still at least that wide.
 */
@Composable
fun rememberThumbnail(path: String?, maxWidthPx: Int = 0): State<ImageBitmap?> {
    val key = path?.let { "$it@$maxWidthPx" }
    return produceState(initialValue = key?.let { ThumbnailCache.get(it) }, key) {
        if (path == null || key == null) {
            value = null
            return@produceState
        }
        value = ThumbnailCache.get(key) ?: withContext(Dispatchers.IO) {
            decode(path, maxWidthPx)?.also { ThumbnailCache.put(key, it) }
        }
    }
}

private fun decode(path: String, maxWidthPx: Int): ImageBitmap? {
    val options = BitmapFactory.Options()
    if (maxWidthPx > 0) {
        options.inJustDecodeBounds = true
        BitmapFactory.decodeFile(path, options)
        var sample = 1
        while (options.outWidth / (sample * 2) >= maxWidthPx) sample *= 2
        options.inSampleSize = sample
        options.inJustDecodeBounds = false
    }
    return BitmapFactory.decodeFile(path, options)?.asImageBitmap()
}
