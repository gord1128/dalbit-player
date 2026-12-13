package app.dalbit.player.playback

import android.content.Context
import android.view.Surface
import java.io.File
import app.dalbit.player.subtitles.SubtitleLanguage
import org.json.JSONArray

internal interface NativeMpvBridge {
    fun initialize(): Boolean
    fun load(uri: String): Boolean
    fun setPaused(paused: Boolean): Boolean
    fun attachSurface(surface: Surface): Boolean
    fun resizeSurface(width: Int, height: Int): Boolean
    fun detachSurface()
    fun destroy()
    fun playbackStatus(): PlaybackStatus
    fun timeline(): PlaybackTimeline = PlaybackTimeline()
    fun seekTo(seconds: Double): Boolean = false

    fun tracks(): List<MediaTrack> = emptyList()
    fun addSubtitle(uri: String, select: Boolean = true): Boolean = false
    fun selectTrack(type: String, id: Long?): Boolean = false
    /** Shows subtitle [id] alongside the primary one; null hides it. */
    fun selectSecondarySubtitle(id: Long?): Boolean = false
    /** Turns the in-memory mpv log on or off (off clears it); applies to later engines too. */
    fun setDebugLog(enabled: Boolean) {}
    /** The in-memory mpv log, oldest line first; unredacted. */
    fun debugLog(): String = ""
    fun reloadSubtitle(id: Long): Boolean = false
    fun setOption(name: String, value: String): Boolean = false
    fun saveWatchLater(): Boolean = false
    fun deleteWatchLater(): Boolean = false
    fun stop(): Boolean = false
    /** Writes the current frame (no subtitles) to [path]; the extension picks the image format. */
    fun screenshotToFile(path: String): Boolean = false
    /** Writes the rendered output (shaders applied at output resolution) to [path], with subtitles if asked. */
    fun screenshotWindowToFile(path: String, includeSubtitles: Boolean = false): Boolean = false
    fun property(name: String): String? = null
    fun chapters(): List<MediaChapter> = emptyList()
}

internal object NativeMpv : NativeMpvBridge {
    private val loadFailure = runCatching {
        listOf("avutil", "swresample", "avcodec", "avformat", "swscale", "avfilter", "avdevice", "mpv", "dalbit_player")
            .forEach(System::loadLibrary)
    }.exceptionOrNull()

    /** configure() reruns on every Activity onCreate (rotation); the stale-line sweep is needed once per process. */
    @Volatile
    private var watchLaterCleaned = false

    fun configure(context: Context): Boolean {
        if (loadFailure != null) return false
        val appContext = context.applicationContext
        val watchLaterDirectory = File(appContext.filesDir, "watch-later")
        if (!watchLaterDirectory.isDirectory && !watchLaterDirectory.mkdirs()) return false
        if (!watchLaterCleaned) {
            // The app owns sid and sub-delay now, so drop the stale lines mpv still writes into saved files.
            for (file in watchLaterDirectory.listFiles().orEmpty()) {
                if (!file.isFile) continue
                runCatching {
                    val text = file.readText()
                    val kept = text.lines()
                        .filterNot { it.startsWith("sid=") || it.startsWith("sub-delay=") }
                        .joinToString("\n")
                    if (kept != text) file.writeText(kept)
                }
            }
            watchLaterCleaned = true
        }
        val configDirectory = configDirectory(appContext)
        val fontsDirectory = fontsDirectory(appContext)
        if (!fontsDirectory.isDirectory && !fontsDirectory.mkdirs()) return false
        File(configDirectory, "fonts.conf").writeText(fontsConf(File(appContext.cacheDir, "fontconfig")))
        return nativeConfigure(appContext, watchLaterDirectory.absolutePath, configDirectory.absolutePath)
    }

    /** mpv config-dir; libass reads ~~/fonts.conf from here. */
    private fun configDirectory(context: Context) = File(context.filesDir, "mpv")

    /** mpv's default sub-fonts-dir (~~/fonts): fonts staged here are loaded when a subtitle track starts. */
    fun fontsDirectory(context: Context) = File(configDirectory(context), "fonts")

    // Mirrors mpv-android: Android ships no fontconfig config, so point it at the system fonts.
    private fun fontsConf(cacheDirectory: File) = """
        <fontconfig>
        <dir>/system/fonts/</dir>
        <dir>/product/fonts/</dir>
        <cachedir>${cacheDirectory.absolutePath}</cachedir>
        <alias><family>serif</family><prefer><family>Noto Serif</family></prefer></alias>
        <alias><family>sans-serif</family><prefer>
        <family>Roboto</family><family>Noto Sans CJK KR</family><family>Noto Sans</family>
        </prefer></alias>
        <alias><family>monospace</family><prefer><family>Droid Sans Mono</family></prefer></alias>
        </fontconfig>
    """.trimIndent()

    override fun initialize(): Boolean = loadFailure == null && nativeInitialize()

    override fun load(uri: String): Boolean = loadFailure == null && nativeLoad(uri)

    override fun setPaused(paused: Boolean): Boolean = loadFailure == null && nativeSetPaused(paused)

    override fun playbackStatus(): PlaybackStatus =
        if (loadFailure == null) PlaybackStatus.fromNative(nativePlaybackStatus()) else PlaybackStatus.Failed

    override fun timeline(): PlaybackTimeline {
        if (loadFailure != null) return PlaybackTimeline()
        val values = nativeTimeline() ?: return PlaybackTimeline()
        if (values.size < 3) return PlaybackTimeline()
        val buffered = values.size >= 6
        return PlaybackTimeline(
            positionSeconds = values[0].takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
            durationSeconds = values[1].takeIf { it.isFinite() && it > 0.0 },
            seekable = values[2] == 1.0,
            bufferedSeconds = if (buffered) values[3].takeIf { it.isFinite() && it >= 0.0 } else null,
            buffering = buffered && values[4] == 1.0,
            seeking = buffered && values[5] == 1.0,
        )
    }

    override fun seekTo(seconds: Double): Boolean =
        loadFailure == null && seconds.isFinite() && nativeSeekTo(seconds)

    override fun tracks(): List<MediaTrack> {
        if (loadFailure != null) return emptyList()
        val bytes = nativeTracks() ?: return emptyList()
        return runCatching {
            val entries = JSONArray(bytes.toString(Charsets.UTF_8))
            buildList {
                for (index in 0 until entries.length()) {
                    val track = entries.optJSONObject(index) ?: continue
                    val type = track.optString("type")
                    val id = track.optLong("id", -1)
                    if (id < 0 || type !in listOf("audio", "sub")) continue
                    val externalFilename = track.optString("externalFilename").takeIf { it.isNotBlank() }
                    // A sidecar carries no language tag: try its name suffix (name.ko.srt), then its text.
                    val language = track.optString("language").takeIf { it.isNotBlank() && !it.equals("und", true) }
                        ?: TrackLabels.languageFromFilename(externalFilename)
                        ?: SubtitleLanguage.guess(externalFilename)
                    val secondary = track.optBoolean("secondary")
                    add(MediaTrack(id, type, track.optString("title"), language,
                        track.optBoolean("selected") && !secondary, track.optBoolean("external"), externalFilename,
                        codec = track.optString("codec").takeIf { it.isNotBlank() },
                        channels = track.optInt("channels", 0).takeIf { it > 0 },
                        isDefault = track.optBoolean("default"),
                        forced = track.optBoolean("forced"),
                        secondary = secondary))
                }
            }
        }.getOrDefault(emptyList())
    }

    override fun chapters(): List<MediaChapter> {
        if (loadFailure != null) return emptyList()
        val bytes = nativeChapters() ?: return emptyList()
        return runCatching {
            val entries = JSONArray(bytes.toString(Charsets.UTF_8))
            buildList {
                for (index in 0 until entries.length()) {
                    val chapter = entries.optJSONObject(index) ?: continue
                    val time = chapter.optDouble("time", -1.0)
                    if (!time.isFinite() || time < 0.0) continue
                    add(MediaChapter(chapter.optString("title"), time))
                }
            }.sortedBy { it.startSeconds }
        }.getOrDefault(emptyList())
    }

    override fun addSubtitle(uri: String, select: Boolean): Boolean =
        loadFailure == null && uri.isNotBlank() && '\u0000' !in uri && nativeAddSubtitle(uri, select)

    override fun selectTrack(type: String, id: Long?): Boolean =
        loadFailure == null && type in listOf("audio", "sub") &&
            (id != null && id >= 0 || type == "sub" && id == null) &&
            nativeSelectTrack(type, id ?: -1)

    override fun selectSecondarySubtitle(id: Long?): Boolean =
        loadFailure == null && (id == null || id >= 0) && nativeSelectSecondarySubtitle(id ?: -1)

    override fun setDebugLog(enabled: Boolean) {
        if (loadFailure == null) nativeSetDebugLog(enabled)
    }

    override fun debugLog(): String =
        if (loadFailure != null) "" else nativeDebugLog()?.toString(Charsets.UTF_8).orEmpty()

    override fun reloadSubtitle(id: Long): Boolean =
        loadFailure == null && id >= 0 && nativeReloadSubtitle(id)

    override fun setOption(name: String, value: String): Boolean =
        loadFailure == null && '\u0000' !in name && '\u0000' !in value && nativeSetOption(name, value)

    override fun saveWatchLater(): Boolean = loadFailure == null && nativeSaveWatchLater()

    override fun deleteWatchLater(): Boolean = loadFailure == null && nativeDeleteWatchLater()

    override fun stop(): Boolean = loadFailure == null && nativeStop()

    override fun screenshotToFile(path: String): Boolean =
        loadFailure == null && '\u0000' !in path && nativeScreenshot(path)

    override fun screenshotWindowToFile(path: String, includeSubtitles: Boolean): Boolean =
        loadFailure == null && '\u0000' !in path && nativeScreenshotWindow(path, includeSubtitles)

    override fun property(name: String): String? =
        if (loadFailure != null || '\u0000' in name) null
        else nativeGetProperty(name)?.toString(Charsets.UTF_8)?.takeIf { it.isNotEmpty() }

    override fun attachSurface(surface: Surface): Boolean = loadFailure == null && nativeAttachSurface(surface)

    override fun resizeSurface(width: Int, height: Int): Boolean =
        loadFailure == null && nativeResizeSurface(width, height)

    override fun detachSurface() {
        if (loadFailure == null) nativeDetachSurface()
    }

    override fun destroy() {
        if (loadFailure == null) nativeDestroy()
    }

    private external fun nativeTracks(): ByteArray?
    private external fun nativeChapters(): ByteArray?
    private external fun nativeAddSubtitle(uri: String, select: Boolean): Boolean
    private external fun nativeSelectTrack(type: String, id: Long): Boolean
    private external fun nativeReloadSubtitle(id: Long): Boolean
    private external fun nativeSelectSecondarySubtitle(id: Long): Boolean
    private external fun nativeSetDebugLog(enabled: Boolean)
    private external fun nativeDebugLog(): ByteArray?
    private external fun nativeSetOption(name: String, value: String): Boolean
    private external fun nativeInitialize(): Boolean
    private external fun nativeConfigure(context: Context, watchLaterDirectory: String, configDirectory: String): Boolean
    private external fun nativeSaveWatchLater(): Boolean
    private external fun nativeDeleteWatchLater(): Boolean
    private external fun nativeStop(): Boolean
    private external fun nativeScreenshot(path: String): Boolean
    private external fun nativeScreenshotWindow(path: String, includeSubtitles: Boolean): Boolean
    private external fun nativeGetProperty(name: String): ByteArray?
    private external fun nativeLoad(uri: String): Boolean
    private external fun nativeSetPaused(paused: Boolean): Boolean
    private external fun nativeAttachSurface(surface: Surface): Boolean
    private external fun nativeResizeSurface(width: Int, height: Int): Boolean
    private external fun nativeDetachSurface()
    private external fun nativeDestroy()
    private external fun nativePlaybackStatus(): Int
    private external fun nativeTimeline(): DoubleArray?
    private external fun nativeSeekTo(seconds: Double): Boolean
}
