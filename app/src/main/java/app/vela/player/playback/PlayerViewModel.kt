package app.vela.player.playback

import android.net.Uri
import android.view.Surface
import androidx.lifecycle.viewModelScope
import app.vela.player.net.SmbStreamResult
import app.vela.player.subtitles.SidecarResult
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PlayerViewModel(
    private val controller: PlaybackController,
    private val prepareSmb: (suspend (Uri) -> SmbStreamResult)? = null,
    private val closeSmb: () -> Unit = {},
    private val applyShader: (ShaderPreset, Boolean) -> Boolean = { _, _ -> false },
    private val audioFocus: PlaybackAudioFocus = NoOpPlaybackAudioFocus,
    /** Finds same-named subtitles for a local video; isCurrent guards against a newer openMedia. */
    private val prepareSidecars: (suspend (Uri, String, () -> Boolean) -> SidecarResult)? = null,
    /** Normalizes a user-picked subtitle file into a playable path. */
    private val importSubtitle: (suspend (Uri) -> File?)? = null,
) : ViewModel() {
    private data class PendingSubtitle(val path: String, val select: Boolean)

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
            audioFocus.onUserPaused()
            val statusBeforePause = controller.playbackStatus()
            controller.setPaused(true)
            if (acceptedMedia != null &&
                (statusBeforePause == PlaybackStatus.Playing || statusBeforePause == PlaybackStatus.Paused)
            ) {
                controller.saveWatchLater()
            }
            audioFocus.abandonFocus()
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
        preparationJob?.cancel()
        closeSmb()
        audioFocus.abandonFocus()
        surfaceController?.destroy()
        super.onCleared()
    }

    private val mutableState = MutableStateFlow<PlaybackState>(PlaybackState.Empty)
    private val mutableTimeline = MutableStateFlow(PlaybackTimeline())
    private val mutableControlError = MutableStateFlow<String?>(null)
    private var preparationJob: Job? = null
    private var sidecarJob: Job? = null
    @Volatile private var mediaGeneration = 0L
    private var preparedUri: Uri? = null
    private var pendingSubtitles = emptyList<PendingSubtitle>()
    private var localMedia: Pair<Uri, String>? = null
    private val mutableTracks = MutableStateFlow<List<MediaTrack>>(emptyList())
    private val mutableSubtitleFolderAccess = MutableStateFlow(true)
    /** Audio and subtitle tracks of the current media, refreshed when they can change. */
    val tracks: StateFlow<List<MediaTrack>> = mutableTracks.asStateFlow()
    /** False when no folder grant covers the local video, so sidecar subtitles cannot be found. */
    val subtitleFolderAccess: StateFlow<Boolean> = mutableSubtitleFolderAccess.asStateFlow()
    private val mutableShader = MutableStateFlow(ShaderPreset.None)
    private val mutableDeband = MutableStateFlow(false)
    val shader: StateFlow<ShaderPreset> = mutableShader.asStateFlow()
    val deband: StateFlow<Boolean> = mutableDeband.asStateFlow()

    fun selectShader(preset: ShaderPreset) {
        if (applyShader(preset, mutableDeband.value)) mutableShader.value = preset
        else mutableControlError.value = "셰이더를 적용할 수 없습니다"
    }

    fun setDeband(enabled: Boolean) {
        if (applyShader(mutableShader.value, enabled)) mutableDeband.value = enabled
        else mutableControlError.value = "Deband를 적용할 수 없습니다"
    }

    private var pendingMedia: Pair<Uri, String>? = null
    private var acceptedMedia: Pair<Uri, String>? = null

    val state: StateFlow<PlaybackState> = mutableState.asStateFlow()
    val timeline: StateFlow<PlaybackTimeline> = mutableTimeline.asStateFlow()
    val controlError: StateFlow<String?> = mutableControlError.asStateFlow()

    fun openMedia(uri: Uri, displayName: String) {
        preparationJob?.cancel()
        sidecarJob?.cancel()
        val generation = ++mediaGeneration
        preparedUri = null
        pendingSubtitles = emptyList()
        localMedia = null
        mutableTracks.value = emptyList()
        mutableSubtitleFolderAccess.value = true
        pausePendingLoad = false
        mutableTimeline.value = PlaybackTimeline()
        mutableControlError.value = null
        mutableState.value = PlaybackState.Loading
        acceptedMedia = null
        pendingMedia = null
        if (uri.scheme == "smb") {
            val prepare = prepareSmb
            if (prepare == null) {
                mutableState.value = PlaybackState.Failed(uri, displayName, "SMB 연결을 준비할 수 없습니다")
                return
            }
            preparationJob = viewModelScope.launch {
                try {
                    val result = prepare(uri)
                    if (generation != mediaGeneration) return@launch
                    preparedUri = result.streamUri
                    pendingSubtitles = result.subtitleFiles.mapIndexed { index, file -> PendingSubtitle(file.absolutePath, index == 0) }
                    pendingMedia = uri to displayName
                    startPendingMedia()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (generation == mediaGeneration) {
                        mutableState.value = PlaybackState.Failed(uri, displayName, "SMB 영상을 열 수 없습니다")
                    }
                }
            }
        } else {
            closeSmb()
            pendingMedia = uri to displayName
            startPendingMedia()
            if (uri.scheme == "content" || uri.scheme == "file") {
                localMedia = uri to displayName
                findSidecars(generation)
            }
        }
    }

    /** Re-runs the sidecar search, e.g. after the user granted a folder. */
    fun rescanSidecars() {
        if (localMedia != null) findSidecars(mediaGeneration)
    }

    private fun findSidecars(generation: Long) {
        val prepare = prepareSidecars ?: return
        val (uri, displayName) = localMedia ?: return
        sidecarJob?.cancel()
        sidecarJob = viewModelScope.launch {
            val result = try {
                prepare(uri, displayName) { generation == mediaGeneration }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            if (generation != mediaGeneration) return@launch
            mutableSubtitleFolderAccess.value = result.folderAccessible
            // The best match is shown by default, ahead of embedded tracks; the rest stay selectable.
            pendingSubtitles = pendingSubtitles +
                result.subtitles.mapIndexed { index, file -> PendingSubtitle(file.absolutePath, index == 0) }
            refreshPlaybackState()
        }
    }

    /** Adds a user-picked subtitle file to the current media and shows it. */
    fun loadSubtitleFile(uri: Uri) {
        val import = importSubtitle ?: return
        if (acceptedMedia == null && pendingMedia == null) return
        val generation = mediaGeneration
        viewModelScope.launch {
            val file = try {
                import(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (generation != mediaGeneration) return@launch
            if (file == null) {
                mutableControlError.value = "자막 파일을 열 수 없습니다"
                return@launch
            }
            pendingSubtitles = pendingSubtitles + PendingSubtitle(file.absolutePath, select = true)
            refreshPlaybackState()
        }
    }

    fun selectSubtitleTrack(id: Long?) {
        if (!controller.selectTrack("sub", id)) mutableControlError.value = "자막을 바꿀 수 없습니다"
        mutableTracks.value = controller.tracks()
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
        if (!audioFocus.requestFocus()) {
            pendingMedia = null
            mutableState.value = PlaybackState.Failed(uri, displayName, "오디오 포커스를 얻지 못했습니다")
            return
        }
        pendingMedia = null
        controller.load(preparedUri ?: uri).fold(
            onSuccess = {
                acceptedMedia = uri to displayName
                if (pausePendingLoad) {
                    controller.setPaused(true)
                }
            },
            onFailure = {
                audioFocus.abandonFocus()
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
        val wasPlayable = mutableState.value is PlaybackState.Ready || mutableState.value is PlaybackState.Ended
        mutableState.value = when (controller.playbackStatus()) {
            PlaybackStatus.Loading -> PlaybackState.Loading
            PlaybackStatus.Playing -> PlaybackState.Ready(uri, displayName, true)
            PlaybackStatus.Paused -> PlaybackState.Ready(uri, displayName, false)
            PlaybackStatus.Ended -> {
                audioFocus.abandonFocus()
                PlaybackState.Ended(uri, displayName)
            }
            PlaybackStatus.Empty, PlaybackStatus.Failed -> {
                acceptedMedia = null
                audioFocus.abandonFocus()
                PlaybackState.Failed(uri, displayName, "이 영상을 열 수 없습니다")
            }
        }
        val playable = mutableState.value is PlaybackState.Ready || mutableState.value is PlaybackState.Ended
        if (playable && pendingSubtitles.isNotEmpty()) {
            pendingSubtitles.forEach { subtitle ->
                if (!controller.addSubtitle(subtitle.path, subtitle.select)) mutableControlError.value = "외부 자막을 불러올 수 없습니다"
            }
            pendingSubtitles = emptyList()
            mutableTracks.value = controller.tracks()
        } else if (playable && !wasPlayable) {
            mutableTracks.value = controller.tracks()
        }
        mutableTimeline.value = if (playable) controller.timeline() else PlaybackTimeline()
    }

    fun pauseForBecomingNoisy() {
        audioFocus.onUserPaused()
        if (controller.playbackStatus() != PlaybackStatus.Playing) return
        controller.setPaused(true)
    }

    fun togglePlayback() {
        val ready = mutableState.value as? PlaybackState.Ready ?: return
        mutableControlError.value = null
        if (ready.isPlaying) {
            audioFocus.onUserPaused()
            controller.setPaused(true)
        } else if (audioFocus.requestFocus()) {
            controller.setPaused(false)
        } else {
            mutableControlError.value = "오디오 포커스를 얻지 못했습니다"
        }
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
        if (!audioFocus.requestFocus()) {
            mutableControlError.value = "오디오 포커스를 얻지 못했습니다"
            return
        }
        if (controller.seekTo(0.0)) {
            mutableControlError.value = null
            controller.setPaused(false)
        } else {
            openMedia(ended.uri, ended.displayName)
        }
    }

    fun setSubtitlePosition(position: Int) {
        controller.setSubtitlePosition(position)
    }
}
