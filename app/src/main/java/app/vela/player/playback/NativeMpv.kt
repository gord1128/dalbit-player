package app.vela.player.playback

import android.view.Surface

internal interface NativeMpvBridge {
    fun initialize(): Boolean
    fun load(uri: String): Boolean
    fun setPaused(paused: Boolean): Boolean
    fun attachSurface(surface: Surface): Boolean
    fun detachSurface()
    fun destroy()
}

internal object NativeMpv : NativeMpvBridge {
    private val loadFailure = runCatching {
        listOf("avutil", "swresample", "avcodec", "avformat", "swscale", "avfilter", "avdevice", "mpv", "vela_player")
            .forEach(System::loadLibrary)
    }.exceptionOrNull()

    override fun initialize(): Boolean = loadFailure == null && nativeInitialize()

    override fun load(uri: String): Boolean = loadFailure == null && nativeLoad(uri)

    override fun setPaused(paused: Boolean): Boolean = loadFailure == null && nativeSetPaused(paused)

    override fun attachSurface(surface: Surface): Boolean = loadFailure == null && nativeAttachSurface(surface)

    override fun detachSurface() {
        if (loadFailure == null) nativeDetachSurface()
    }

    override fun destroy() {
        if (loadFailure == null) nativeDestroy()
    }

    private external fun nativeInitialize(): Boolean
    private external fun nativeLoad(uri: String): Boolean
    private external fun nativeSetPaused(paused: Boolean): Boolean
    private external fun nativeAttachSurface(surface: Surface): Boolean
    private external fun nativeDetachSurface()
    private external fun nativeDestroy()
}
