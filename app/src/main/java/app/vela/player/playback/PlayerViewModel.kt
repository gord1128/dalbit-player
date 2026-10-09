package app.vela.player.playback

import android.net.Uri
import android.view.Surface
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PlayerViewModel(
    private val controller: PlaybackController,
) : ViewModel() {
    // Only generation/visibility markers survive recreation; no Activity or Surface is retained.
    private var hostGeneration = 0L
    private var hostStarted = false
    private var pausePendingLoad = false
    private val surfaceController: SurfacePlaybackController?
        get() = controller as? SurfacePlaybackController

    fun bindHost(): Long {
        surfaceController?.detachSurface()
        hostStarted = false
        return ++hostGeneration
    }

    fun startHost(token: Long) {
        if (token == hostGeneration) hostStarted = true
    }

    fun stopHost(token: Long, changingConfigurations: Boolean) {
        if (token != hostGeneration) return
        hostStarted = false
        // This must run even if surfaceDestroyed already detached the old window:
        // native setPaused updates the saved resume intent while detached.
        if (!changingConfigurations) {
            pausePendingLoad = true
            controller.setPaused(true)
        }
        surfaceController?.detachSurface()
    }

    fun retireHost(token: Long) {
        if (token != hostGeneration) return
        hostStarted = false
        surfaceController?.detachSurface()
        ++hostGeneration
    }

    fun attachSurface(token: Long, surface: Surface) {
        if (token != hostGeneration || !hostStarted) return
        surfaceController?.attachSurface(surface)
        refreshPlaybackState()
    }

    fun resizeSurface(token: Long, width: Int, height: Int) {
        if (token != hostGeneration || !hostStarted) return
        surfaceController?.resizeSurface(width, height)
        refreshPlaybackState()
    }

    fun detachSurface(token: Long) {
        if (token != hostGeneration) return
        surfaceController?.detachSurface()
    }

    override fun onCleared() {
        hostStarted = false
        ++hostGeneration
        surfaceController?.destroy()
        super.onCleared()
    }

    private val mutableState = MutableStateFlow<PlaybackState>(PlaybackState.Empty)
    private val mutableTimeline = MutableStateFlow(PlaybackTimeline())
    private val mutableControlError = MutableStateFlow<String?>(null)
    private var pendingMedia: Pair<Uri, String>? = null
    private var acceptedMedia: Pair<Uri, String>? = null

    val state: StateFlow<PlaybackState> = mutableState.asStateFlow()
    val timeline: StateFlow<PlaybackTimeline> = mutableTimeline.asStateFlow()
    val controlError: StateFlow<String?> = mutableControlError.asStateFlow()

    fun openMedia(uri: Uri, displayName: String) {
        pausePendingLoad = false
        mutableTimeline.value = PlaybackTimeline()
        mutableControlError.value = null
        mutableState.value = PlaybackState.Loading
        acceptedMedia = null
        pendingMedia = uri to displayName
        startPendingMedia()
    }

    private fun startPendingMedia() {
        val (uri, displayName) = pendingMedia ?: return
        when (controller.surfaceStatus) {
            SurfaceStatus.Waiting -> return
            SurfaceStatus.Failed -> {
                pendingMedia = null
                mutableState.value = PlaybackState.Failed(uri, displayName, "이 영상을 열 수 없습니다")
                return
            }
            SurfaceStatus.Ready -> Unit
        }
        pendingMedia = null
        controller.load(uri).fold(
            onSuccess = {
                acceptedMedia = uri to displayName
                if (pausePendingLoad) {
                    controller.setPaused(true)
                }
            },
            onFailure = {
                mutableState.value = PlaybackState.Failed(uri, displayName, "이 영상을 열 수 없습니다")
            },
        )
    }

    fun refreshPlaybackState() {
        if (pendingMedia != null) {
            startPendingMedia()
            return
        }
        val (uri, displayName) = acceptedMedia ?: return
        mutableState.value = when (controller.playbackStatus()) {
            PlaybackStatus.Loading -> PlaybackState.Loading
            PlaybackStatus.Playing -> PlaybackState.Ready(uri, displayName, true)
            PlaybackStatus.Paused -> PlaybackState.Ready(uri, displayName, false)
            PlaybackStatus.Ended -> PlaybackState.Ended(uri, displayName)
            PlaybackStatus.Empty, PlaybackStatus.Failed -> {
                acceptedMedia = null
                PlaybackState.Failed(uri, displayName, "이 영상을 열 수 없습니다")
            }
        }
        mutableTimeline.value = if (mutableState.value is PlaybackState.Ready || mutableState.value is PlaybackState.Ended)
            controller.timeline() else PlaybackTimeline()
    }

    fun togglePlayback() {
        val ready = mutableState.value as? PlaybackState.Ready ?: return
        mutableControlError.value = null
        controller.setPaused(ready.isPlaying)
    }

    fun seekTo(seconds: Double) {
        if (!seconds.isFinite() || !mutableTimeline.value.canSeek) return
        if (mutableState.value !is PlaybackState.Ready && mutableState.value !is PlaybackState.Ended) return
        val duration = mutableTimeline.value.durationSeconds ?: return
        mutableControlError.value = if (controller.seekTo(seconds.coerceIn(0.0, duration))) null
            else "이 위치로 이동할 수 없습니다"
        // Command acceptance is not seek completion; the next poll publishes the actual position.
    }

    fun replay() {
        val ended = mutableState.value as? PlaybackState.Ended ?: return
        if (controller.seekTo(0.0)) {
            mutableControlError.value = null
            controller.setPaused(false)
        } else {
            openMedia(ended.uri, ended.displayName)
        }
    }

    fun setSubtitleMarginY(margin: Int) {
        controller.setSubtitleMarginY(margin)
    }
}
