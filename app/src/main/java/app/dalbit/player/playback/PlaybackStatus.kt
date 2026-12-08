package app.dalbit.player.playback

/** Stable values shared with the JNI status boundary; never use enum ordinal. */
enum class PlaybackStatus(val nativeCode: Int) {
    Empty(0), Loading(1), Playing(2), Paused(3), Ended(4), Failed(5);

    companion object {
        fun fromNative(code: Int): PlaybackStatus = entries.firstOrNull { it.nativeCode == code } ?: Failed
    }
}
