package app.dalbit.player.playback

data class PlaybackTimeline(
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double? = null,
    val seekable: Boolean = false,
) {
    val canSeek: Boolean get() = seekable && (durationSeconds ?: 0.0) > 0.0
}
