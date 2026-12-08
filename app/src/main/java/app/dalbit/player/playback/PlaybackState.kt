package app.dalbit.player.playback

import android.net.Uri

sealed interface PlaybackState {
    data object Empty : PlaybackState

    data object Loading : PlaybackState

    data class Ready(
        val uri: Uri,
        val displayName: String,
        val isPlaying: Boolean,
    ) : PlaybackState

    data class Failed(
        val uri: Uri,
        val displayName: String,
        val message: String,
    ) : PlaybackState

    data class Ended(val uri: Uri, val displayName: String) : PlaybackState
}
