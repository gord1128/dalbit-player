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
        /** The network file itself is gone; [libraryKey] and [nearestFolder] tell the UI what to offer. */
        val missingFile: Boolean = false,
        val libraryKey: String? = null,
        /** (server id, relative path) of the deepest folder that still lists. */
        val nearestFolder: Pair<String, String>? = null,
        /** Several matching files exist; the nearest folder is the one to pick from. */
        val ambiguous: Boolean = false,
    ) : PlaybackState

    data class Ended(val uri: Uri, val displayName: String) : PlaybackState
}
