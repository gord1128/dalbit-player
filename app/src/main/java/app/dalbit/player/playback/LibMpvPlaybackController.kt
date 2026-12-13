package app.dalbit.player.playback

import android.net.Uri
import android.view.Surface

internal class LibMpvPlaybackController(
    private val native: NativeMpvBridge = NativeMpv,
) : SurfacePlaybackController {
    private var initialized = false
    private var surfaceAttached = false
    override var surfaceStatus: SurfaceStatus = SurfaceStatus.Waiting
        private set

    val isSurfaceAttached: Boolean
        get() = surfaceAttached

    override fun load(uri: Uri): Result<Unit> = runCatching {
        // Native surface failure recovery may have destroyed its engine.
        // initialize() is idempotent: query that boundary instead of trusting
        // the controller's previous successful initialization.
        initialized = native.initialize()
        check(initialized) { "native engine unavailable" }
        check(native.load(uri.toString())) { "native engine unavailable" }
    }

    override fun setPaused(paused: Boolean) {
        if (initialized) native.setPaused(paused)
    }

    override fun playbackStatus(): PlaybackStatus = native.playbackStatus()

    override fun timeline(): PlaybackTimeline = native.timeline()

    override fun seekTo(seconds: Double): Boolean =
        initialized && surfaceStatus == SurfaceStatus.Ready && native.seekTo(seconds)

    override fun tracks(): List<MediaTrack> = if (initialized) native.tracks() else emptyList()

    override fun addSubtitle(uri: String, select: Boolean): Boolean = initialized && native.addSubtitle(uri, select)

    override fun selectTrack(type: String, id: Long?): Boolean =
        initialized && native.selectTrack(type, id)

    override fun selectSecondarySubtitle(id: Long?): Boolean =
        initialized && native.selectSecondarySubtitle(id)

    // Process-wide in the engine, so it works before the first file is loaded.
    override fun setDebugLog(enabled: Boolean) = native.setDebugLog(enabled)

    override fun debugLog(): String = native.debugLog()

    override fun reloadSubtitle(id: Long): Boolean = initialized && native.reloadSubtitle(id)

    override fun setOption(name: String, value: String): Boolean =
        initialized && native.setOption(name, value)

    override fun saveWatchLater(): Boolean = initialized && native.saveWatchLater()

    override fun deleteWatchLater(): Boolean = initialized && native.deleteWatchLater()

    override fun stop(): Boolean = initialized && native.stop()

    override fun screenshotToFile(path: String): Boolean = initialized && native.screenshotToFile(path)

    override fun property(name: String): String? = if (initialized) native.property(name) else null

    override fun chapters(): List<MediaChapter> = if (initialized) native.chapters() else emptyList()

    override fun attachSurface(surface: Surface) {
        surfaceAttached = native.attachSurface(surface)
        surfaceStatus = if (surfaceAttached) SurfaceStatus.Waiting else SurfaceStatus.Failed
    }

    override fun detachSurface() {
        surfaceAttached = false
        surfaceStatus = SurfaceStatus.Waiting
        native.detachSurface()
    }

    override fun resizeSurface(width: Int, height: Int): Boolean {
        if (!surfaceAttached) return false
        val resized = native.resizeSurface(width, height)
        surfaceStatus = if (resized) SurfaceStatus.Ready else SurfaceStatus.Failed
        return resized
    }

    override fun destroy() {
        initialized = false
        surfaceAttached = false
        surfaceStatus = SurfaceStatus.Waiting
        native.destroy()
    }
}
