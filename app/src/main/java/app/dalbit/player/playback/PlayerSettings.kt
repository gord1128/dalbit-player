package app.dalbit.player.playback

enum class VideoFit(val label: String) { Fit("맞춤"), Fill("채우기"), Stretch("늘이기") }
enum class SubtitleEncoding(val label: String, val mpvValue: String) {
    Auto("자동", "auto"), Utf8("UTF-8", "utf-8"), Korean("CP949 / EUC-KR", "cp949")
}

data class SubtitleStyle(
    val delay: Double = 0.0,
    val encoding: SubtitleEncoding = SubtitleEncoding.Auto,
)

data class ExternalSubtitle(val uri: String, val name: String)

data class MediaSettings(
    val fit: VideoFit = VideoFit.Fit,
    // auto, off, id:<native ID>, or uri:<external subtitle URI>.
    val subtitle: String = "auto",
    val externalSubtitles: List<ExternalSubtitle> = emptyList(),
    val subtitleStyles: Map<String, SubtitleStyle> = emptyMap(),
)

/** One video in the library. [key] identifies the file across URIs (MediaKeys); [uri] reopens it. */
data class RecentMedia(
    val key: String,
    val uri: String,
    val name: String,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double? = null,
    val completed: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val persistentAccess: Boolean = false,
    val settings: MediaSettings = MediaSettings(),
    /** Downscaled last frame shown in "이어서 보기"; absolute path in the app cache, null until captured. */
    val thumbnailPath: String? = null,
)

/** Engine-side playback options shown in the inspector. */
data class PlaybackOptions(
    val speed: Double = 1.0,
    val volume: Int = 100,
    val audioDelay: Double = 0.0,
    val fit: VideoFit = VideoFit.Fit,
)

/** Decoder and stream facts for the inspector's info tab. */
data class MediaInfo(
    val decoder: String?,
    val softwareDecoding: Boolean,
    val videoFormat: String?,
    val width: Int?,
    val height: Int?,
    val fps: Double?,
    val pixelFormat: String?,
    val source: String,
    val cacheSeconds: Double?,
)
