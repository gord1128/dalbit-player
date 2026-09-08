package app.vela.player.playback

import android.net.Uri
import android.view.Surface

internal class LibMpvPlaybackController(
    private val native: NativeMpvBridge = NativeMpv,
) : PlaybackController {
    private var initialized = false

    override fun load(uri: Uri): Result<Unit> = runCatching {
        if (!initialized) {
            check(native.initialize()) { "native engine unavailable" }
            initialized = true
        }
        check(native.load(uri.toString())) { "native engine unavailable" }
    }

    override fun setPaused(paused: Boolean) {
        if (initialized) native.setPaused(paused)
    }

    fun attachSurface(surface: Surface) {
        if (!initialized) native.attachSurface(surface)
    }

    fun detachSurface() {
        native.detachSurface()
    }

    fun destroy() {
        initialized = false
        native.destroy()
    }
}
