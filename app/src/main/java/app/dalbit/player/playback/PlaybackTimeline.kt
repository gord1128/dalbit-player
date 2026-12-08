package app.dalbit.player.playback

data class PlaybackTimeline(
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double? = null,
    val seekable: Boolean = false,
    /** Absolute media time the demuxer has cached up to, or null when unknown. */
    val bufferedSeconds: Double? = null,
    val buffering: Boolean = false,
    val seeking: Boolean = false,
) {
    val canSeek: Boolean get() = seekable && (durationSeconds ?: 0.0) > 0.0
}

data class MediaChapter(val title: String, val startSeconds: Double)
