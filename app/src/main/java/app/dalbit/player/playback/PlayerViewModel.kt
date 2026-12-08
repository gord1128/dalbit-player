package app.dalbit.player.playback

import android.net.Uri
import android.view.Surface
import androidx.lifecycle.viewModelScope
import app.dalbit.player.net.SmbStreamResult
import app.dalbit.player.subtitles.SidecarFile
import app.dalbit.player.subtitles.SidecarResult
import java.nio.charset.Charset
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
    /** Finds same-named subtitles for a local video: (video, name, reset cache, isCurrent, charset per source). */
    private val prepareSidecars: (suspend (Uri, String, Boolean, () -> Boolean, (String) -> Charset?) -> SidecarResult)? = null,
    /** Normalizes a user-picked subtitle file (null charset = detect) into a playable cache file. */
    private val importSubtitle: (suspend (Uri, Charset?) -> SidecarFile?)? = null,
    /** Rewrites a cached subtitle from its source with another charset. */
    private val reencodeSubtitle: (suspend (SidecarFile, Charset?) -> Boolean)? = null,
    /** Per-video subtitle memory; null keeps nothing between openings. */
    library: PlaybackLibrary? = null,
) : ViewModel() {
    private val subtitles = SubtitleSession(controller, library)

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
    private var rescanJob: Job? = null
    private var encodingJob: Job? = null
    @Volatile private var mediaGeneration = 0L
    private var preparedUri: Uri? = null
    private var localMedia: Pair<Uri, String>? = null
    private val mutableSubtitleFolderAccess = MutableStateFlow(true)
    /** Audio and subtitle tracks of the current media, refreshed when they can change. */
    val tracks: StateFlow<List<MediaTrack>> = subtitles.tracks
    /** Delay and encoding of the selected subtitle. */
    val subtitleControls: StateFlow<SubtitleControls> = subtitles.controls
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
        rescanJob?.cancel()
        encodingJob?.cancel()
        val generation = ++mediaGeneration
        preparedUri = null
        localMedia = null
        subtitles.reset(uri, displayName)
        // IO work only sees snapshots of this video's memory, never the live main-thread state.
        val charsets = subtitles.charsetSnapshot()
        val picks = subtitles.rememberedPicked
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
                    val picked = importPicks(picks, charsets)
                    if (generation != mediaGeneration) return@launch
                    preparedUri = result.streamUri
                    // SMB sidecars cannot be re-read for another encoding; the key is the sibling smb:// path.
                    val base = uri.toString().substringBeforeLast('/')
                    subtitles.offerInitial(result.subtitleFiles.map { SidecarFile(it, "$base/${Uri.encode(it.name)}", null) } + picked)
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
            val prepare = prepareSidecars
            val local = uri.scheme == "content" || uri.scheme == "file"
            if (local) localMedia = uri to displayName
            sidecarJob = viewModelScope.launch {
                var found = emptyList<SidecarFile>()
                if (local && prepare != null) {
                    try {
                        val result = prepare(uri, displayName, true, { generation == mediaGeneration }, charsets)
                        if (generation != mediaGeneration) return@launch
                        mutableSubtitleFolderAccess.value = result.folderAccessible
                        found = result.subtitles
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Picked files, the remembered selection and the delay must still be applied.
                    }
                }
                if (generation != mediaGeneration) return@launch
                val picked = importPicks(picks, charsets)
                if (generation != mediaGeneration) return@launch
                subtitles.offerInitial(found + picked)
                refreshPlaybackState()
            }
        }
    }

    private suspend fun importPicks(picks: List<ExternalSubtitle>, charsets: (String) -> Charset?): List<SidecarFile> {
        val import = importSubtitle ?: return emptyList()
        // A picked file that was deleted or lost its permission is skipped; its remembered key falls back.
        return picks.mapNotNull { picked ->
            try {
                import(Uri.parse(picked.uri), charsets(picked.uri))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    /** Re-runs the sidecar search, e.g. after the user granted a folder. */
    fun rescanSidecars() {
        val prepare = prepareSidecars ?: return
        val (uri, displayName) = localMedia ?: return
        val generation = mediaGeneration
        val initial = sidecarJob
        rescanJob?.cancel()
        rescanJob = viewModelScope.launch {
            // Never race the first batch: it carries the remembered picks and selection.
            initial?.join()
            if (generation != mediaGeneration) return@launch
            val result = try {
                prepare(uri, displayName, false, { generation == mediaGeneration }, subtitles.charsetSnapshot())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            if (generation != mediaGeneration) return@launch
            mutableSubtitleFolderAccess.value = result.folderAccessible
            subtitles.offerRescan(result.subtitles)
            refreshPlaybackState()
        }
    }

    /** Adds a user-picked subtitle file to the current media, shows it and remembers it. */
    fun loadSubtitleFile(uri: Uri) {
        val import = importSubtitle ?: return
        if (acceptedMedia == null && pendingMedia == null) return
        val generation = mediaGeneration
        encodingJob?.cancel()
        viewModelScope.launch {
            val file = try {
                import(uri, subtitles.charsetFor(uri.toString()))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (generation != mediaGeneration) return@launch
            if (file == null || !subtitles.offerPicked(file, isPlayable())) {
                mutableControlError.value = "자막 파일을 열 수 없습니다"
                return@launch
            }
            refreshPlaybackState()
        }
    }

    fun selectSubtitleTrack(id: Long?) {
        encodingJob?.cancel()
        if (!subtitles.select(id)) mutableControlError.value = "자막을 바꿀 수 없습니다"
    }

    fun setSubtitleDelay(seconds: Double) {
        if (!subtitles.controls.value.delayEnabled) return
        if (!subtitles.setDelay(seconds)) mutableControlError.value = "자막 싱크를 바꿀 수 없습니다"
    }

    /** Re-decodes the selected external subtitle with [encoding] and remembers it for this video. */
    fun setSubtitleEncoding(encoding: SubtitleEncoding) {
        val reencode = reencodeSubtitle ?: return
        val target = subtitles.reencodeTarget() ?: return
        val generation = mediaGeneration
        encodingJob?.cancel()
        encodingJob = viewModelScope.launch {
            val rewritten = try {
                reencode(target, encoding.charset())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (generation != mediaGeneration) return@launch
            if (!rewritten || !subtitles.onReencoded(target, encoding)) {
                mutableControlError.value = "자막 인코딩을 바꿀 수 없습니다"
            }
        }
    }

    private fun isPlayable() = mutableState.value is PlaybackState.Ready || mutableState.value is PlaybackState.Ended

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
        if (playable && !subtitles.onPlayable(becamePlayable = !wasPlayable)) {
            mutableControlError.value = "외부 자막을 불러올 수 없습니다"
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
