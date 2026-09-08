package app.vela.player.playback

import android.net.Uri
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PlayerViewModel(
    private val controller: PlaybackController,
) : ViewModel() {
    private val mutableState = MutableStateFlow<PlaybackState>(PlaybackState.Empty)

    val state: StateFlow<PlaybackState> = mutableState.asStateFlow()

    fun openMedia(uri: Uri, displayName: String) {
        mutableState.value = PlaybackState.Loading
        controller.load(uri).fold(
            onSuccess = {
                mutableState.value = PlaybackState.Ready(uri, displayName, isPlaying = false)
            },
            onFailure = {
                mutableState.value = PlaybackState.Failed(uri, displayName, "이 영상을 열 수 없습니다")
            },
        )
    }

    fun togglePlayback() {
        val ready = mutableState.value as? PlaybackState.Ready ?: return
        controller.setPaused(ready.isPlaying)
        mutableState.value = ready.copy(isPlaying = !ready.isPlaying)
    }
}
