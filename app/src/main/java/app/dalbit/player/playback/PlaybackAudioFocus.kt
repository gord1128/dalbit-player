package app.dalbit.player.playback

interface PlaybackAudioFocus {
    fun requestFocus(): Boolean

    fun abandonFocus()

    fun onUserPaused()
}

object NoOpPlaybackAudioFocus : PlaybackAudioFocus {
    override fun requestFocus(): Boolean = true
    override fun abandonFocus() = Unit
    override fun onUserPaused() = Unit
}
