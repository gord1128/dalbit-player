package app.dalbit.player.playback

import android.net.Uri
import android.view.Surface

enum class SurfaceStatus { Waiting, Ready, Failed }

interface PlaybackController {
    val surfaceStatus: SurfaceStatus get() = SurfaceStatus.Ready

    fun load(uri: Uri): Result<Unit>

    fun setPaused(paused: Boolean)

    fun playbackStatus(): PlaybackStatus

    fun timeline(): PlaybackTimeline = PlaybackTimeline()

    fun seekTo(seconds: Double): Boolean = false

    fun tracks(): List<MediaTrack> = emptyList()
    fun addSubtitle(uri: String, select: Boolean = true): Boolean = false
    fun selectTrack(type: String, id: Long?): Boolean = false
    /** Shows subtitle [id] alongside the primary one; null hides it. */
    fun selectSecondarySubtitle(id: Long?): Boolean = false
    /** In-memory engine log for the debug screen; off clears it. */
    fun setDebugLog(enabled: Boolean) {}
    fun debugLog(): String = ""
    fun reloadSubtitle(id: Long): Boolean = false
    fun setOption(name: String, value: String): Boolean = false
    fun saveWatchLater(): Boolean = false
    /** Forgets the saved resume state of the current file (e.g. after it was watched to the end). */
    fun deleteWatchLater(): Boolean = false
    /** Detaches the loaded file from the engine, leaving it idle (e.g. when the player closes). */
    fun stop(): Boolean = false
    /** Writes the frame on screen (no subtitles) to [path] while a file is loaded; the extension picks the format. */
    fun screenshotToFile(path: String): Boolean = false
    /** An engine property as mpv formats it, or null when unavailable. */
    fun property(name: String): String? = null
    fun chapters(): List<MediaChapter> = emptyList()
    fun setSubtitlePosition(position: Int): Boolean = setOption("sub-pos", position.toString())
}

/** Surface operations are synchronous; implementations must not retain the host Activity. */
interface SurfacePlaybackController : PlaybackController {
    fun attachSurface(surface: Surface)
    fun resizeSurface(width: Int, height: Int): Boolean
    fun detachSurface()
    fun destroy()
}
