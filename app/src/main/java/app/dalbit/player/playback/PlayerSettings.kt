package app.dalbit.player.playback

enum class VideoFit(val label: String) { Fit("맞춤"), Fill("채우기"), Stretch("늘이기") }
enum class SubtitleEncoding(val label: String, val mpvValue: String) {
    Auto("자동", "auto"), Utf8("UTF-8", "utf-8"), Korean("CP949 / EUC-KR", "cp949")
}

data class SubtitleStyle(
    val scale: Float = 1f,
    val position: Int = 100,
    val delay: Double = 0.0,
    val encoding: SubtitleEncoding = SubtitleEncoding.Auto,
)

data class ExternalSubtitle(val uri: String, val name: String)

data class MediaSettings(
    val fit: VideoFit = VideoFit.Fit,
    val audioId: Long? = null,
    // auto, off, id:<native ID>, or uri:<external subtitle URI>.
    val subtitle: String = "auto",
    val externalSubtitles: List<ExternalSubtitle> = emptyList(),
    val subtitleStyles: Map<String, SubtitleStyle> = emptyMap(),
)

data class AppSettings(
    val subtitleScale: Float = 1f,
    val subtitlePosition: Int = 100,
    val doubleTapSeek: Boolean = true,
    val swipeSeek: Boolean = true,
    val swipeBrightness: Boolean = true,
    val swipeVolume: Boolean = true,
)

data class PlayerOptions(
    val speed: Float = 1f,
    val volume: Float = 100f,
    val brightness: Float = -1f,
    val fit: VideoFit = VideoFit.Fit,
    val repeat: Boolean = false,
    val locked: Boolean = false,
    val subtitleStyle: SubtitleStyle = SubtitleStyle(),
)

data class RecentMedia(
    val uri: String,
    val name: String,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double? = null,
    val completed: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val fingerprint: String? = null,
    val persistentAccess: Boolean = false,
    val settings: MediaSettings = MediaSettings(),
)
