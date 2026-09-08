package app.vela.player.playback

import android.net.Uri

interface PlaybackController {
    fun load(uri: Uri): Result<Unit>

    fun setPaused(paused: Boolean)
}
