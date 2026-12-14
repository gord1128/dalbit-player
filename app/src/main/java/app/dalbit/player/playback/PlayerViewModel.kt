package app.dalbit.player.playback

import android.net.Uri
import android.view.Surface
import androidx.lifecycle.viewModelScope
import app.dalbit.player.net.NETWORK_SCHEMES
import app.dalbit.player.net.SmbMissingFileException
import app.dalbit.player.net.SmbSetupException
import app.dalbit.player.net.SmbStreamResult
import app.dalbit.player.subtitles.SidecarFile
import app.dalbit.player.subtitles.SidecarResult
import java.nio.charset.Charset
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Neighbouring videos of the current one in its folder (natural order). */
data class EpisodeNav(val previous: Episode? = null, val next: Episode? = null)

/** Full folder episode list and current index for the in-player playlist drawer. */
data class EpisodePlaylist(val items: List<Episode> = emptyList(), val currentIndex: Int = -1)

class PlayerViewModel(
    private val controller: PlaybackController,
    /** Connects to the network folder and returns the local stream URL plus its normalized sidecars (charset per source). */
    private val prepareSmb: (suspend (Uri, (String) -> Charset?) -> SmbStreamResult)? = null,
    private val closeSmb: () -> Unit = {},
    private val applyShader: (ShaderPreset, Boolean) -> Boolean = { _, _ -> false },
    private val audioFocus: PlaybackAudioFocus = NoOpPlaybackAudioFocus,
    /** Finds same-named subtitles for a local video: (video, name, reset cache, isCurrent, charset per source). */
    private val prepareSidecars: (suspend (Uri, String, Boolean, () -> Boolean, (String) -> Charset?) -> SidecarResult)? = null,
    /** Normalizes a user-picked subtitle file (null charset = detect) into a playable cache file. */
    private val importSubtitle: (suspend (Uri, Charset?) -> SidecarFile?)? = null,
    /** Rewrites a cached subtitle from its source with another charset. */
    private val reencodeSubtitle: (suspend (SidecarFile, Charset?) -> Boolean)? = null,
    /** Videos in the same folder as (uri, display name), naturally sorted; SMB needs a prepared connection. */
    private val listEpisodes: (suspend (Uri, String) -> List<Episode>)? = null,
    /** Per-video memory and the recent list; null keeps nothing between openings. */
    private val library: PlaybackLibrary? = null,
    /** Last-frame thumbnails for the recent list; null disables capturing. */
    private val thumbnails: ThumbnailStore? = null,
    /** Upscale and deband choices kept across launches; null starts with both off. */
    private val preferences: PlayerPreferences? = null,
    /** Identifies the same file across URIs (MediaKeys); the default keeps the URI itself. */
    private val mediaKey: (Uri) -> String = { it.toString() },
    private val clock: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    /** Whether the current audio output takes AC-3/DTS bitstreams; speakers and Bluetooth do not. */
    private val passthroughSupported: () -> Boolean = { false },
) : ViewModel() {
    private companion object {
        /** Resume point and recent-list progress are saved this often while playing (crash safety). */
        const val PROGRESS_INTERVAL_MS = 10_000L
        const val REPLAY_GRACE_MS = 1_500L
        /** Anime4K falls back to FSR above this effective frame rate (video fps * playback speed). */
        const val ANIME4K_MAX_EFFECTIVE_FPS = 35.0
        /** Bitstream formats an AV receiver can decode; also disables mpv's volume gain. */
        const val AUDIO_SPDIF_CODECS = "ac3,eac3,dts,dts-hd,truehd"
    }

    private val subtitles = SubtitleSession(controller, library, { mutablePreferredSubtitleLanguage.value })

    // Only generation/visibility markers survive recreation; no Activity or Surface is retained.
    private var hostGeneration = 0L
    private var hostStarted = false
    private var pausePendingLoad = false
    /** Position captured by [captureBeforeHidden]; stopHost skips a second capture of the same frame. */
    private var hiddenCapturePosition: Double? = null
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
            endSpeedBoost()
            pausePendingLoad = true
            audioFocus.onUserPaused()
            val statusBeforePause = controller.playbackStatus()
            if (statusBeforePause == PlaybackStatus.Playing || statusBeforePause == PlaybackStatus.Paused) {
                // Covers leaving from PiP. After onPause took its frame the surface may already be gone,
                // so a later position is not worth a capture that can only fail.
                if (hiddenCapturePosition == null) captureThumbnail()
                persistProgress()
            }
            hiddenCapturePosition = null
            controller.setPaused(true)
            // The next poll only runs after onStart; the state must not claim playback until then
            // (PiP auto-enter, the media session and keep-screen-on read it).
            (mutableState.value as? PlaybackState.Ready)?.let { if (it.isPlaying) mutableState.value = it.copy(isPlaying = false) }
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

    /**
     * Activity onPause while leaving the app: the last frame must be taken now, because by onStop
     * mpv's video output is already gone on some devices (Galaxy Tab S8) and the screenshot fails.
     */
    fun captureBeforeHidden(token: Long) {
        if (token != hostGeneration) return
        val status = controller.playbackStatus()
        if (status == PlaybackStatus.Playing || status == PlaybackStatus.Paused) {
            captureThumbnail()
            hiddenCapturePosition = mutableTimeline.value.positionSeconds
        }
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
    private var episodeJob: Job? = null
    private val mutableEpisodes = MutableStateFlow(EpisodeNav())
    private val mutableEpisodePlaylist = MutableStateFlow(EpisodePlaylist())
    private val mutableChapters = MutableStateFlow<List<MediaChapter>>(emptyList())
    private val mutableTouchLocked = MutableStateFlow(false)
    /** Touch lock: the player ignores gestures and controls until unlocked. */
    val touchLocked: StateFlow<Boolean> = mutableTouchLocked.asStateFlow()
    private val mutableSkipPrompt = MutableStateFlow<SkipTarget?>(null)
    /** The opening the user can skip right now, or null. */
    val skipPrompt: StateFlow<SkipTarget?> = mutableSkipPrompt.asStateFlow()
    private var openingTarget: SkipTarget? = null
    private var skipDismissed = false
    /** Until then, an Ended poll right after replay is the old EOF flag, not a new ending. */
    private var replayUntil = 0L
    val episodes: StateFlow<EpisodeNav> = mutableEpisodes.asStateFlow()
    /** Full naturally sorted folder playlist for the in-player drawer. */
    val episodePlaylist: StateFlow<EpisodePlaylist> = mutableEpisodePlaylist.asStateFlow()
    /** Chapters reported by the loaded media container. */
    val chapters: StateFlow<List<MediaChapter>> = mutableChapters.asStateFlow()
    /** Library key of the media being opened or played. */
    private var currentKey: String? = null
    private var lastProgressSave = 0L
    /** Library position to seek to once, when the engine did not restore this file's own watch-later. */
    private var pendingResumeSeconds: Double? = null
    private val mutableOptions = MutableStateFlow(PlaybackOptions())
    private val mutableMediaInfo = MutableStateFlow<MediaInfo?>(null)
    private val mutableRecent = MutableStateFlow(library?.recent().orEmpty())
    val options: StateFlow<PlaybackOptions> = mutableOptions.asStateFlow()
    val mediaInfo: StateFlow<MediaInfo?> = mutableMediaInfo.asStateFlow()
    private val mutableVideoSize = MutableStateFlow<Pair<Int, Int>?>(null)
    /** Decoded video size for the PiP aspect ratio; null until the decoder reports it. */
    val videoSize: StateFlow<Pair<Int, Int>?> = mutableVideoSize.asStateFlow()
    /** Whether the current media's URI stays readable later (persisted grant, folder grant or network folder). */
    private var currentPersistent = false
    /** Recently opened videos, newest first. */
    val recent: StateFlow<List<RecentMedia>> = mutableRecent.asStateFlow()
    private val mutableThumbnailBytes = MutableStateFlow(0L)
    /** Size of the thumbnail cache, for the settings screen. */
    val thumbnailCacheBytes: StateFlow<Long> = mutableThumbnailBytes.asStateFlow()
    init {
        refreshThumbnailBytes()
    }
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
    /** Track id shown as the secondary subtitle above the primary, or null. */
    val secondarySubtitle: StateFlow<Long?> = subtitles.secondary
    /** mpv sub-scale for text subtitles, 0.5..2.0; ASS subtitles keep their own styling. */
    private val mutableSubtitleScale = MutableStateFlow(preferences?.subtitleScale ?: 1.0)
    val subtitleScale: StateFlow<Double> = mutableSubtitleScale.asStateFlow()
    /** False when no folder grant covers the local video, so sidecar subtitles cannot be found. */
    val subtitleFolderAccess: StateFlow<Boolean> = mutableSubtitleFolderAccess.asStateFlow()
    private val mutableShader = MutableStateFlow(preferences?.shader ?: ShaderPreset.None)
    private val mutableDeband = MutableStateFlow(preferences?.deband ?: false)
    private val mutableShaderFallbackNotice = MutableStateFlow<String?>(null)
    val shader: StateFlow<ShaderPreset> = mutableShader.asStateFlow()
    val deband: StateFlow<Boolean> = mutableDeband.asStateFlow()
    /** Non-null when an Anime4K selection is temporarily running FSR due to effective frame rate. */
    val shaderFallbackNotice: StateFlow<String?> = mutableShaderFallbackNotice.asStateFlow()
    private val mutableHardwareDecoding = MutableStateFlow(preferences?.hardwareDecoding ?: true)
    private val mutableAudioPassthrough = MutableStateFlow(preferences?.audioPassthrough ?: false)
    private val mutablePreferredAudioLanguage = MutableStateFlow(preferences?.preferredAudioLanguage ?: AudioLanguage.Auto)
    private val mutablePreferredSubtitleLanguage =
        MutableStateFlow(preferences?.preferredSubtitleLanguage ?: SubtitleLanguagePreference.Auto)
    private val mutableAutoPlayNext = MutableStateFlow(preferences?.autoPlayNext ?: false)
    private val mutableDebugLog = MutableStateFlow(preferences?.debugLog ?: false)
    private val mutableDefaultFit = MutableStateFlow(preferences?.defaultFit ?: VideoFit.Fit)
    private val mutableControlBarStyle = MutableStateFlow(preferences?.controlBarStyle ?: ControlBarStyle.Floating)
    private val mutableSidebarCollapsed = MutableStateFlow(preferences?.sidebarCollapsed ?: false)
    private val mutableFolderSort = MutableStateFlow(
        preferences?.folderSort ?: FolderSortSpec(FolderSort.Name, FolderSort.Name.defaultDirection),
    )
    private val mutableRecentSort = MutableStateFlow(
        preferences?.recentSort ?: RecentSortSpec(RecentOrder.Recent, RecentOrder.Recent.defaultDirection),
    )
    private val mutableThemeMode = MutableStateFlow(preferences?.themeMode ?: AppThemeMode.System)
    /** Session-only: a new file always starts without looping. */
    private val mutableLoopFile = MutableStateFlow(false)
    private val mutableSpeedBoostActive = MutableStateFlow(false)
    private var speedBeforeBoost: Double? = null
    private val mutablePassthroughAvailable = MutableStateFlow(false)
    /** False while the output (speaker, Bluetooth) cannot take bitstreams, so passthrough is held off. */
    val passthroughAvailable: StateFlow<Boolean> = mutablePassthroughAvailable.asStateFlow()
    /** audio-spdif value mpv has; null until set for the current engine/file. */
    private var appliedSpdif: String? = null
    val hardwareDecoding: StateFlow<Boolean> = mutableHardwareDecoding.asStateFlow()
    val audioPassthrough: StateFlow<Boolean> = mutableAudioPassthrough.asStateFlow()
    val preferredAudioLanguage: StateFlow<AudioLanguage> = mutablePreferredAudioLanguage.asStateFlow()
    val preferredSubtitleLanguage: StateFlow<SubtitleLanguagePreference> = mutablePreferredSubtitleLanguage.asStateFlow()
    val autoPlayNext: StateFlow<Boolean> = mutableAutoPlayNext.asStateFlow()
    val debugLog: StateFlow<Boolean> = mutableDebugLog.asStateFlow()
    val defaultFit: StateFlow<VideoFit> = mutableDefaultFit.asStateFlow()
    val controlBarStyle: StateFlow<ControlBarStyle> = mutableControlBarStyle.asStateFlow()
    val sidebarCollapsed: StateFlow<Boolean> = mutableSidebarCollapsed.asStateFlow()
    val folderSort: StateFlow<FolderSortSpec> = mutableFolderSort.asStateFlow()
    val recentSort: StateFlow<RecentSortSpec> = mutableRecentSort.asStateFlow()
    val themeMode: StateFlow<AppThemeMode> = mutableThemeMode.asStateFlow()
    val loopFile: StateFlow<Boolean> = mutableLoopFile.asStateFlow()
    /** True while a touch long-press temporarily boosts playback speed. */
    val speedBoostActive: StateFlow<Boolean> = mutableSpeedBoostActive.asStateFlow()
    init {
        // After the preference states above exist: push the restored choices to the engine.
        applyEnginePreferences()
    }
    /** What mpv runs; null until a restored non-default choice reaches mpv with the first playback. */
    private var appliedShader: ShaderPreset? =
        ShaderPreset.None.takeIf { mutableShader.value == ShaderPreset.None && !mutableDeband.value }
    private var videoFps: Double? = null

    fun selectShader(preset: ShaderPreset) {
        // The main settings pane changes this with no file open; the engine takes it at the next playback.
        if (!isPlayable()) {
            mutableShader.value = preset
            preferences?.shader = preset
            appliedShader = null
            return
        }
        if (videoFps == null) videoFps = readVideoFps()
        val target = effectiveShaderFor(preset)
        if (applyShader(target, mutableDeband.value)) {
            mutableShader.value = preset
            preferences?.shader = preset
            appliedShader = target
            mutableShaderFallbackNotice.value = fallbackNoticeFor(preset, target)
        } else {
            mutableControlError.value = "셰이더를 적용할 수 없습니다"
        }
    }

    fun setDeband(enabled: Boolean) {
        if (!isPlayable()) {
            mutableDeband.value = enabled
            preferences?.deband = enabled
            appliedShader = null
            return
        }
        val target = effectiveShaderFor(mutableShader.value)
        if (applyShader(target, enabled)) {
            mutableDeband.value = enabled
            preferences?.deband = enabled
            appliedShader = target
            mutableShaderFallbackNotice.value = fallbackNoticeFor(mutableShader.value, target)
        } else {
            mutableControlError.value = "밴딩 제거를 적용할 수 없습니다"
        }
    }

    fun setHardwareDecoding(enabled: Boolean) {
        mutableHardwareDecoding.value = enabled
        preferences?.hardwareDecoding = enabled
        // Without a file open there may be no engine yet; onBecamePlayable applies the stored choice.
        if (isPlayable() && !applyHardwareDecoding(enabled)) mutableControlError.value = "하드웨어 디코딩을 바꿀 수 없습니다"
    }

    fun setAudioPassthrough(enabled: Boolean) {
        mutableAudioPassthrough.value = enabled
        preferences?.audioPassthrough = enabled
        applyPassthrough()
    }

    /** An output was plugged or unplugged: passthrough follows what the new output can take. */
    fun onAudioOutputsChanged() = applyPassthrough()

    /**
     * Sends bitstreams only when the setting is on AND the output takes them: on a speaker the
     * audiotrack output never opens and playback stalls at 0:00.
     */
    private fun applyPassthrough() {
        val available = passthroughSupported()
        mutablePassthroughAvailable.value = available
        val spdif = if (mutableAudioPassthrough.value && available) AUDIO_SPDIF_CODECS else ""
        if (spdif == appliedSpdif && isPlayable()) return
        if (!controller.setOption("audio-spdif", spdif)) {
            if (isPlayable()) mutableControlError.value = "패스스루를 바꿀 수 없습니다"
            return
        }
        val changed = appliedSpdif != null && appliedSpdif != spdif
        appliedSpdif = spdif
        if (!changed || !isPlayable()) return
        // The output has to reopen for the new bitstream mode; reselecting the current track does that.
        val aid = tracks.value.firstOrNull { it.type == "audio" && it.selected }?.id ?: return
        if (!controller.selectTrack("audio", aid)) mutableControlError.value = "오디오 트랙을 다시 열 수 없습니다"
        else subtitles.refreshTracks()
    }

    /** Affects the next file load only; the current file keeps its track. */
    fun setPreferredAudioLanguage(language: AudioLanguage) {
        mutablePreferredAudioLanguage.value = language
        preferences?.preferredAudioLanguage = language
        controller.setOption("alang", language.mpvValue)
    }

    /** Affects the next file load only; the current file keeps its subtitle. */
    fun setPreferredSubtitleLanguage(language: SubtitleLanguagePreference) {
        mutablePreferredSubtitleLanguage.value = language
        preferences?.preferredSubtitleLanguage = language
        controller.setOption("slang", language.mpvValue)
    }

    fun setAutoPlayNext(enabled: Boolean) {
        mutableAutoPlayNext.value = enabled
        preferences?.autoPlayNext = enabled
    }

    fun setDebugLog(enabled: Boolean) {
        mutableDebugLog.value = enabled
        preferences?.debugLog = enabled
        controller.setDebugLog(enabled)
    }

    /** Drops the collected log while keeping the setting on. */
    fun clearDebugLog() {
        controller.setDebugLog(false)
        if (mutableDebugLog.value) controller.setDebugLog(true)
    }

    fun setDefaultFit(fit: VideoFit) {
        mutableDefaultFit.value = fit
        preferences?.defaultFit = fit
        // A file the user never chose a fit for follows the new default; an explicit choice stays.
        if (!isPlayable()) return
        val key = currentKey ?: return
        if (library?.find(key)?.settings?.fit != null) return
        if (applyFit(fit)) mutableOptions.value = mutableOptions.value.copy(fit = fit)
        else mutableControlError.value = "화면 비율을 바꿀 수 없습니다"
    }

    fun setLoopFile(enabled: Boolean) {
        mutableLoopFile.value = enabled
        if (!controller.setOption("loop-file", if (enabled) "inf" else "no")) {
            mutableControlError.value = "반복 재생을 바꿀 수 없습니다"
        }
    }

    fun setControlBarStyle(style: ControlBarStyle) {
        mutableControlBarStyle.value = style
        preferences?.controlBarStyle = style
    }

    fun setSidebarCollapsed(collapsed: Boolean) {
        mutableSidebarCollapsed.value = collapsed
        preferences?.sidebarCollapsed = collapsed
    }

    /** Same key flips the direction; another key starts at its default. */
    fun selectFolderSort(key: FolderSort) = setFolderSort(mutableFolderSort.value.select(key))

    /** The folder screen computes [spec] from what it shows, which can differ from the saved key. */
    fun setFolderSort(spec: FolderSortSpec) {
        mutableFolderSort.value = spec
        preferences?.folderSort = spec
    }

    /** Same key flips the direction; another key starts at its default. */
    fun selectRecentSort(key: RecentOrder) {
        val next = mutableRecentSort.value.select(key)
        mutableRecentSort.value = next
        preferences?.recentSort = next
    }

    fun setThemeMode(mode: AppThemeMode) {
        mutableThemeMode.value = mode
        preferences?.themeMode = mode
    }

    /** True while the output is a raw SPDIF bitstream, where the volume boost does nothing. */
    fun isSpdifOutput(): Boolean =
        controller.property("audio-out-params/format")?.startsWith("spdif") == true

    /** Device facts and the raw engine log with every URL's credentials and path masked. */
    fun debugLogText(): String {
        val facts = buildString {
            if (!isPlayable()) return@buildString
            controller.property("current-ao")?.takeIf { it.isNotBlank() }?.let { append("current-ao: $it\n") }
            controller.property("hwdec-current")?.takeIf { it.isNotBlank() }?.let { append("hwdec-current: $it\n") }
        }
        val log = redactLogUrls(controller.debugLog())
        return when {
            log.isBlank() -> facts
            facts.isBlank() -> log
            else -> facts + "\n" + log
        }
    }

    private fun applyHardwareDecoding(enabled: Boolean): Boolean =
        controller.setOption("hwdec", if (enabled) "mediacodec-copy" else "no")

    /**
     * Pushes the persisted engine options to mpv. Runs right before every load (alang and hwdec are
     * read when a file opens; the controller holds them until the engine exists) and again once playable.
     */
    private fun applyEnginePreferences() {
        applyHardwareDecoding(mutableHardwareDecoding.value)
        appliedSpdif = null
        applyPassthrough()
        controller.setOption("alang", mutablePreferredAudioLanguage.value.mpvValue)
        controller.setOption("slang", mutablePreferredSubtitleLanguage.value.mpvValue)
        controller.setDebugLog(mutableDebugLog.value)
    }

    /** Source frame rate from mpv (`container-fps`, falling back to `estimated-vf-fps`), or null before known. */
    private fun readVideoFps(): Double? =
        listOf("container-fps", "estimated-vf-fps").firstNotNullOfOrNull { name ->
            controller.property(name)?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
        }

    private fun effectiveShaderFor(preset: ShaderPreset): ShaderPreset {
        val fps = videoFps ?: return preset
        return if (preset == ShaderPreset.Anime4K && fps * mutableOptions.value.speed > ANIME4K_MAX_EFFECTIVE_FPS) {
            ShaderPreset.FSR
        } else {
            preset
        }
    }

    private fun fallbackNoticeFor(selected: ShaderPreset, effective: ShaderPreset?): String? {
        if (selected != ShaderPreset.Anime4K || effective != ShaderPreset.FSR) return null
        val fps = videoFps ?: return null
        val speed = mutableOptions.value.speed
        val effectiveFps = (fps * speed).roundToInt()
        return if (fps > ANIME4K_MAX_EFFECTIVE_FPS) {
            "${fps.roundToInt()}fps 영상이라 FSR로 재생 중"
        } else {
            "${formatSpeed(speed)}배속(${effectiveFps}fps) 재생이라 FSR로 재생 중"
        }
    }

    private fun formatSpeed(speed: Double): String =
        String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')

    private fun syncEffectiveShader() {
        val selected = mutableShader.value
        val target = effectiveShaderFor(selected)
        if (target != appliedShader) {
            if (!applyShader(target, mutableDeband.value)) {
                mutableShaderFallbackNotice.value = fallbackNoticeFor(selected, appliedShader)
                mutableControlError.value = "셰이더를 적용할 수 없습니다"
                return
            }
            appliedShader = target
        }
        mutableShaderFallbackNotice.value = fallbackNoticeFor(selected, appliedShader)
    }

    private var pendingMedia: Pair<Uri, String>? = null
    private var acceptedMedia: Pair<Uri, String>? = null

    val state: StateFlow<PlaybackState> = mutableState.asStateFlow()
    val timeline: StateFlow<PlaybackTimeline> = mutableTimeline.asStateFlow()
    val controlError: StateFlow<String?> = mutableControlError.asStateFlow()

    /** [knownKey] reuses a library key (recent list) when the URI can no longer be identified, e.g. after a lost grant. */
    fun openMedia(uri: Uri, displayName: String, persistentAccess: Boolean = false, knownKey: String? = null) {
        // mpv no longer saves on its own when another file replaces this one; the old file must also stop
        // now, not when the new one loads (SMB preparation or a failure could leave it playing unseen).
        if (controller.playbackStatus().let { it == PlaybackStatus.Playing || it == PlaybackStatus.Paused }) {
            captureThumbnail()
            persistProgress()
            controller.setPaused(true)
            // Requested again before the next load; a failed opening must not keep it.
            audioFocus.abandonFocus()
        }
        preparationJob?.cancel()
        sidecarJob?.cancel()
        rescanJob?.cancel()
        encodingJob?.cancel()
        val generation = ++mediaGeneration
        preparedUri = null
        localMedia = null
        // A lost grant makes the key fall back to the URI itself; the recent entry's key still names the file.
        val key = mediaKey(uri).let { if (knownKey != null && it == uri.toString()) knownKey else it }
        currentKey = key
        val record = library?.find(key)
        // A temporary grant must not replace a reopenable URI of the same file.
        val persistent = persistentAccess || uri.scheme in NETWORK_SCHEMES
        val keepOld = record != null && record.persistentAccess && !persistent
        currentPersistent = persistent
        val isNetwork = uri.scheme in NETWORK_SCHEMES
        // A network opening updates the record only after preparation found the file, so a failure
        // leaves the list's order and timestamp untouched.
        if (!isNetwork) {
            library?.update(key, uri.toString(), displayName) {
                it.copy(uri = if (keepOld) it.uri else uri.toString(), name = displayName, persistentAccess = persistent || keepOld)
            }
            publishRecent()
        }
        subtitles.reset(key, uri, displayName)
        // IO work only sees snapshots of this video's memory, never the live main-thread state.
        val charsets = subtitles.charsetSnapshot()
        val picks = subtitles.rememberedPicked
        mutableOptions.value = mutableOptions.value.copy(
            fit = record?.settings?.fit ?: preferences?.defaultFit ?: VideoFit.Fit,
        )
        mutableMediaInfo.value = null
        mutableSubtitleFolderAccess.value = true
        // Looping is a per-file choice; a newly opened file always starts unlooped.
        if (mutableLoopFile.value) {
            mutableLoopFile.value = false
            controller.setOption("loop-file", "no")
        }
        pausePendingLoad = false
        mutableTimeline.value = PlaybackTimeline()
        mutableControlError.value = null
        mutableState.value = PlaybackState.Loading
        acceptedMedia = null
        pendingMedia = null
        episodeJob?.cancel()
        mutableEpisodes.value = EpisodeNav()
        mutableEpisodePlaylist.value = EpisodePlaylist()
        resetPlayerControls()
        // watch-later only matches the same URI; a file reopened elsewhere resumes from the library instead.
        pendingResumeSeconds = record?.takeIf { !it.completed && it.positionSeconds > 1.0 }?.positionSeconds
        if (uri.scheme in NETWORK_SCHEMES) {
            val prepare = prepareSmb
            if (prepare == null) {
                mutableState.value = PlaybackState.Failed(uri, displayName, "네트워크 폴더에 연결할 수 없습니다")
                return
            }
            preparationJob = viewModelScope.launch {
                try {
                    val result = prepare(uri, charsets)
                    if (generation != mediaGeneration) return@launch
                    val picked = importPicks(picks, charsets)
                    if (generation != mediaGeneration) return@launch
                    var mediaUri = uri
                    var mediaName = displayName
                    var mediaRecordKey = key
                    // The file was renamed or moved: carry the history entry and its thumbnail to the new path.
                    val resolved = result.resolvedUri
                    if (resolved != null && resolved.toString() != uri.toString()) {
                        val newName = resolved.lastPathSegment ?: displayName
                        val newKey = mediaKey(resolved)
                        if (newKey != key) {
                            // Done without suspending so a newer opening can never skip the migration
                            // after the thumbnail already moved.
                            val oldThumbnail = library?.find(key)?.thumbnailPath
                            val existing = library?.find(newKey)
                            // migrateKey keeps a new-path entry that has progress, and its own thumbnail.
                            val keepsExisting = existing != null && (existing.positionSeconds > 0 || existing.completed)
                            val rekeyed = if (keepsExisting && existing?.thumbnailPath != null) {
                                thumbnails?.remove(oldThumbnail)
                                null
                            } else {
                                thumbnails?.rekey(oldThumbnail, newKey)
                            }
                            library?.migrateKey(key, newKey, resolved.toString(), newName, rekeyed)
                            mutableOptions.value = mutableOptions.value.copy(
                                fit = library?.find(newKey)?.settings?.fit ?: preferences?.defaultFit ?: VideoFit.Fit,
                            )
                            currentKey = newKey
                            subtitles.reset(newKey, resolved, newName)
                            pendingResumeSeconds = library?.find(newKey)
                                ?.takeIf { !it.completed && it.positionSeconds > 1.0 }
                                ?.positionSeconds
                            mediaRecordKey = newKey
                        }
                        mediaUri = resolved
                        mediaName = newName
                    }
                    library?.update(mediaRecordKey, mediaUri.toString(), mediaName) {
                        it.copy(uri = mediaUri.toString(), name = mediaName, persistentAccess = true)
                    }
                    publishRecent()
                    preparedUri = result.streamUri
                    subtitles.offerInitial(result.subtitles + picked)
                    pendingMedia = mediaUri to mediaName
                    startPendingMedia()
                    loadEpisodes(mediaUri, mediaName, generation)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (generation == mediaGeneration) {
                        val message = (e as? SmbSetupException)?.message ?: "네트워크 폴더 영상을 열 수 없습니다"
                        mutableState.value = if (e is SmbMissingFileException) {
                            PlaybackState.Failed(
                                uri,
                                displayName,
                                e.message.orEmpty(),
                                missingFile = true,
                                libraryKey = key.takeIf { library?.find(it) != null },
                                nearestFolder = e.nearestPath?.let { e.serverId to it },
                                ambiguous = e.ambiguous,
                            )
                        } else {
                            PlaybackState.Failed(uri, displayName, message)
                        }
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
            if (local) loadEpisodes(uri, displayName, generation)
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
            // A new folder grant may also reveal the neighbouring episodes.
            loadEpisodes(uri, displayName, generation)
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

    /** Shows [id] as the secondary subtitle (at the top of the screen), or hides it with null. */
    fun selectSecondarySubtitle(id: Long?) {
        if (!subtitles.selectSecondary(id)) mutableControlError.value = "보조 자막을 바꿀 수 없습니다"
    }

    /** 50%..200% in 10% steps, remembered for every video. */
    fun setSubtitleScale(scale: Double) {
        if (!scale.isFinite()) return
        val value = normalizeSubtitleScale(scale)
        // With no file open the stored value is applied by onBecamePlayable.
        if (isPlayable() && !applySubtitleScale(value)) {
            mutableControlError.value = "자막 크기를 바꿀 수 없습니다"
            return
        }
        mutableSubtitleScale.value = value
        preferences?.subtitleScale = value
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
        applyEnginePreferences()
        controller.load(preparedUri ?: uri).fold(
            onSuccess = {
                acceptedMedia = uri to displayName
                // pause is global in mpv: a paused or finished previous file must not leave this one paused.
                controller.setPaused(pausePendingLoad)
            },
            onFailure = {
                audioFocus.abandonFocus()
                if (uri.scheme in NETWORK_SCHEMES) closeSmb()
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
        val wasEnded = mutableState.value is PlaybackState.Ended
        mutableState.value = when (controller.playbackStatus()) {
            PlaybackStatus.Loading -> PlaybackState.Loading
            PlaybackStatus.Playing -> PlaybackState.Ready(uri, displayName, true)
            PlaybackStatus.Paused -> PlaybackState.Ready(uri, displayName, false)
            PlaybackStatus.Ended -> {
                // mpv seeks asynchronously: eof-reached can still be set for a poll or two after replay.
                if (clock() < replayUntil) mutableState.value
                else {
                    audioFocus.abandonFocus()
                    PlaybackState.Ended(uri, displayName)
                }
            }
            PlaybackStatus.Empty, PlaybackStatus.Failed -> {
                acceptedMedia = null
                audioFocus.abandonFocus()
                if (uri.scheme in NETWORK_SCHEMES) closeSmb()
                PlaybackState.Failed(uri, displayName, "이 영상을 열 수 없습니다")
            }
        }
        val state = mutableState.value
        val playable = state is PlaybackState.Ready || state is PlaybackState.Ended
        if (playable && !wasPlayable) onBecamePlayable()
        if (playable && !subtitles.onPlayable(becamePlayable = !wasPlayable)) {
            mutableControlError.value = "외부 자막을 불러올 수 없습니다"
        }
        val timeline = if (playable) controller.timeline() else PlaybackTimeline()
        mutableTimeline.value = timeline
        if (state !is PlaybackState.Ready) mutableTouchLocked.value = false
        mutableSkipPrompt.value = if (skipDismissed || state !is PlaybackState.Ready) null
            else ChapterSkip.activeAt(openingTarget, timeline.positionSeconds)
        when {
            state is PlaybackState.Ended && !wasEnded -> {
                markWatched()
                startAutoNextCountdown()
            }
            state is PlaybackState.Ready && state.isPlaying && clock() - lastProgressSave >= PROGRESS_INTERVAL_MS ->
                persistProgress()
        }
        // Replaying or opening another file ends the wait for the next episode.
        if (state !is PlaybackState.Ended) cancelAutoNext()
        // The size arrives with the first decoded frame, often a few polls after the file loaded.
        if (playable && mutableVideoSize.value == null) mutableVideoSize.value = readVideoSize()
        if (playable && videoFps == null) {
            readVideoFps()?.let { fps ->
                videoFps = fps
                syncEffectiveShader()
            }
        }
    }

    /** watch-later restored this file's options before playback began; show them, re-apply its fit, and resume from the library when it did not. */
    private fun onBecamePlayable() {
        lastProgressSave = clock()
        val current = mutableOptions.value
        mutableOptions.value = current.copy(
            speed = controller.property("speed")?.toDoubleOrNull() ?: current.speed,
            volume = controller.property("volume")?.toDoubleOrNull()?.roundToInt() ?: current.volume,
            audioDelay = controller.property("audio-delay")?.toDoubleOrNull() ?: current.audioDelay,
        )
        videoFps = readVideoFps()
        syncEffectiveShader()
        // panscan/keepaspect are global in mpv: the previous file's fit would leak otherwise.
        applyFit(current.fit)
        applySubtitleScale(mutableSubtitleScale.value)
        applyEnginePreferences()
        val timeline = controller.timeline()
        // mpv did not restore this URI's own watch-later: resume from the library position once, if it is still at the start.
        val resume = pendingResumeSeconds
        pendingResumeSeconds = null
        if (resume != null && timeline.canSeek && timeline.positionSeconds < 1.0) {
            val duration = timeline.durationSeconds
            if (duration == null || resume < duration - 1.0) controller.seekTo(resume)
        }
        val chapters = controller.chapters()
        mutableChapters.value = chapters
        openingTarget = ChapterSkip.findOpening(chapters, timeline.durationSeconds)
        skipDismissed = false
    }

    /** Saves the resume point (mpv watch-later) and the recent-list progress of the loaded media. */
    private fun persistProgress() {
        val (uri, name) = acceptedMedia ?: return
        val key = currentKey ?: return
        lastProgressSave = clock()
        controller.saveWatchLater()
        val timeline = controller.timeline()
        library?.update(key, uri.toString(), name) {
            it.copy(
                positionSeconds = timeline.positionSeconds,
                durationSeconds = timeline.durationSeconds ?: it.durationSeconds,
                completed = false,
            )
        }
    }

    /**
     * Saves the frame on screen as the current video's thumbnail. mpv writes the full frame
     * synchronously (uncompressed PNG, so it is quick) because the file is about to be unloaded;
     * shrinking and storing happen on the IO dispatcher.
     */
    private fun captureThumbnail() {
        val store = thumbnails ?: return
        val key = currentKey ?: return
        if (acceptedMedia == null) return
        val frame = store.newFrameFile()
        if (!controller.screenshotToFile(frame.path)) {
            frame.delete()
            return
        }
        val generation = thumbnailGeneration
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) { runCatching { store.finish(key, frame) }.getOrNull() } ?: return@launch
            // Cleared meanwhile, or the entry is gone: the new file must not outlive that.
            if (generation != thumbnailGeneration || library?.setThumbnail(key, path) != true) {
                withContext(Dispatchers.IO) { store.remove(path) }
                return@launch
            }
            publishRecent()
            refreshThumbnailBytes()
        }
    }

    /** Bumped by [clearThumbnails] so captures still in flight discard their result. */
    private var thumbnailGeneration = 0L

    private fun refreshThumbnailBytes() {
        val store = thumbnails ?: return
        viewModelScope.launch { mutableThumbnailBytes.value = withContext(Dispatchers.IO) { store.sizeBytes() } }
    }

    /** Deletes every thumbnail; the recent list falls back to plain rows until the next capture. */
    fun clearThumbnails() {
        val store = thumbnails ?: return
        thumbnailGeneration++
        library?.clearThumbnails()
        publishRecent()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.clear() }
            mutableThumbnailBytes.value = 0L
        }
    }

    /** Watched to the end: the next opening starts over, and the list shows it as finished. */
    private fun markWatched() {
        val (uri, name) = acceptedMedia ?: return
        val key = currentKey ?: return
        controller.deleteWatchLater()
        val duration = controller.timeline().durationSeconds
        library?.update(key, uri.toString(), name) {
            it.copy(
                positionSeconds = duration ?: it.positionSeconds,
                durationSeconds = duration ?: it.durationSeconds,
                completed = true,
            )
        }
    }

    private fun publishRecent() {
        mutableRecent.value = library?.recent().orEmpty()
    }

    fun openRecent(media: RecentMedia) {
        openMedia(Uri.parse(media.uri), media.name, media.persistentAccess, knownKey = media.key)
    }

    fun hideRecent(key: String) {
        library?.remove(key)
        publishRecent()
    }

    fun restoreRecent(key: String) {
        library?.restore(key)
        publishRecent()
    }

    fun removeRecent(key: String) {
        val thumbnail = library?.find(key)?.thumbnailPath
        library?.remove(key)
        publishRecent()
        val store = thumbnails ?: return
        if (thumbnail == null) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.remove(thumbnail) }
            refreshThumbnailBytes()
        }
    }

    /** The opened URI may differ from the folder listing's (picker vs tree URI), so a name match also counts. */
    private fun loadEpisodes(uri: Uri, displayName: String, generation: Long) {
        val list = listEpisodes ?: return
        episodeJob?.cancel()
        episodeJob = viewModelScope.launch {
            val all = try {
                list(uri, displayName)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            if (generation != mediaGeneration) return@launch
            val index = all.indexOfFirst { it.uri == uri }.takeIf { it >= 0 }
                ?: all.indexOfFirst { it.name == displayName }
            mutableEpisodes.value = if (index < 0) EpisodeNav() else EpisodeNav(all.getOrNull(index - 1), all.getOrNull(index + 1))
            mutableEpisodePlaylist.value = EpisodePlaylist(all, index)
        }
    }

    fun playPrevious() {
        mutableEpisodes.value.previous?.let(::openEpisode)
    }

    fun playNext() {
        mutableEpisodes.value.next?.let(::openEpisode)
    }

    // Listed episodes come from a folder grant or a network folder, so they can be reopened later.
    fun openEpisode(episode: Episode) = openMedia(episode.uri, episode.name, persistentAccess = true)

    /** Leaves the player for the home screen; the engine pauses and unloads the file so no stream stays open. */
    fun closeMedia() {
        val status = controller.playbackStatus()
        if (status == PlaybackStatus.Playing || status == PlaybackStatus.Paused) {
            captureThumbnail()
            persistProgress()
        }
        preparationJob?.cancel()
        sidecarJob?.cancel()
        rescanJob?.cancel()
        encodingJob?.cancel()
        episodeJob?.cancel()
        mutableEpisodes.value = EpisodeNav()
        mutableEpisodePlaylist.value = EpisodePlaylist()
        resetPlayerControls()
        ++mediaGeneration
        audioFocus.onUserPaused()
        controller.setPaused(true)
        controller.stop()
        audioFocus.abandonFocus()
        closeSmb()
        pendingMedia = null
        acceptedMedia = null
        preparedUri = null
        localMedia = null
        currentKey = null
        mutableTimeline.value = PlaybackTimeline()
        mutableControlError.value = null
        mutableMediaInfo.value = null
        mutableState.value = PlaybackState.Empty
        publishRecent()
    }

    fun setSpeed(speed: Double) {
        if (!speed.isFinite()) return
        speedBeforeBoost = null
        mutableSpeedBoostActive.value = false
        val value = speed.coerceIn(0.25, 4.0)
        if (controller.setOption("speed", decimal(value))) {
            mutableOptions.value = mutableOptions.value.copy(speed = value)
            syncEffectiveShader()
        } else {
            mutableControlError.value = "배속을 바꿀 수 없습니다"
        }
    }

    /** Temporarily boosts playback speed while holding on the player surface. */
    fun startSpeedBoost(boostSpeed: Double = 2.0) {
        if (mutableState.value !is PlaybackState.Ready || mutableSpeedBoostActive.value) return
        val clamped = boostSpeed.coerceIn(0.25, 4.0)
        speedBeforeBoost = mutableOptions.value.speed
        if (controller.setOption("speed", decimal(clamped))) {
            mutableSpeedBoostActive.value = true
            syncEffectiveShader()
        } else {
            speedBeforeBoost = null
        }
    }

    /** Restores the speed that was active before [startSpeedBoost]. */
    fun endSpeedBoost() {
        val restore = speedBeforeBoost
        speedBeforeBoost = null
        val wasActive = mutableSpeedBoostActive.value
        mutableSpeedBoostActive.value = false
        if (restore != null && wasActive && isPlayable()) {
            controller.setOption("speed", decimal(restore))
            syncEffectiveShader()
        }
    }

    fun setVolume(percent: Int) {
        val value = percent.coerceIn(0, 200)
        if (controller.setOption("volume", value.toString())) mutableOptions.value = mutableOptions.value.copy(volume = value)
        else mutableControlError.value = "볼륨을 바꿀 수 없습니다"
    }

    /** Rounded to 50 ms steps within ±1 s, so repeated ±50 ms taps never drift or produce exponent notation. */
    fun setAudioDelay(seconds: Double) {
        if (!seconds.isFinite()) return
        val value = ((seconds.coerceIn(-1.0, 1.0) * 20).roundToInt() / 20.0).let { if (it == 0.0) 0.0 else it }
        if (controller.setOption("audio-delay", decimal(value))) {
            mutableOptions.value = mutableOptions.value.copy(audioDelay = value)
        } else {
            mutableControlError.value = "오디오 싱크를 바꿀 수 없습니다"
        }
    }

    fun setFit(fit: VideoFit) {
        if (!applyFit(fit)) {
            mutableControlError.value = "화면 비율을 바꿀 수 없습니다"
            return
        }
        mutableOptions.value = mutableOptions.value.copy(fit = fit)
        // A new fit re-frames the video, so the old zoom/pan would point at the wrong edges.
        resetVideoTransform()
        val (uri, name) = acceptedMedia ?: return
        val key = currentKey ?: return
        library?.update(key, uri.toString(), name) { it.copy(settings = it.settings.copy(fit = fit)) }
    }

    fun cycleFit() {
        val fits = VideoFit.entries
        setFit(fits[(mutableOptions.value.fit.ordinal + 1) % fits.size])
    }

    private fun applyFit(fit: VideoFit): Boolean =
        controller.setOption("panscan", if (fit == VideoFit.Fill) "1" else "0") &&
            controller.setOption("keepaspect", if (fit == VideoFit.Stretch) "no" else "yes")

    fun selectAudioTrack(id: Long) {
        if (controller.selectTrack("audio", id)) subtitles.refreshTracks()
        else mutableControlError.value = "오디오 트랙을 바꿀 수 없습니다"
    }

    fun toggleSubtitles() {
        if (!isPlayable()) return
        encodingJob?.cancel()
        mutableControlError.value = when {
            tracks.value.none { it.type == "sub" } -> "자막이 없습니다"
            !subtitles.toggle() -> "자막을 바꿀 수 없습니다"
            else -> null
        }
    }

    /** Polled while the inspector's info tab is visible. */
    fun refreshMediaInfo() {
        val (uri, _) = acceptedMedia ?: run { mutableMediaInfo.value = null; return }
        if (!isPlayable()) return
        val decoder = controller.property("hwdec-current")
        // osd-dimensions is the whole OSD rect; the margins are the letterbox around the video.
        val osdWidth = controller.property("osd-dimensions/w")?.toIntOrNull()?.takeIf { it > 0 }
        val osdHeight = controller.property("osd-dimensions/h")?.toIntOrNull()?.takeIf { it > 0 }
        val marginLeft = controller.property("osd-dimensions/ml")?.toIntOrNull() ?: 0
        val marginRight = controller.property("osd-dimensions/mr")?.toIntOrNull() ?: 0
        val marginTop = controller.property("osd-dimensions/mt")?.toIntOrNull() ?: 0
        val marginBottom = controller.property("osd-dimensions/mb")?.toIntOrNull() ?: 0
        val effectiveShader = effectiveShaderFor(mutableShader.value)
        mutableMediaInfo.value = MediaInfo(
            decoder = decoder,
            // Unavailable (null) means the decoder is not up yet, not software decoding.
            softwareDecoding = decoder == "no",
            videoFormat = controller.property("video-format"),
            width = controller.property("width")?.toIntOrNull(),
            height = controller.property("height")?.toIntOrNull(),
            fps = readVideoFps(),
            pixelFormat = controller.property("video-params/pixelformat"),
            source = when (uri.scheme) {
                "smb" -> "네트워크 폴더 (SMB)"
                "dav", "davs" -> "네트워크 폴더 (WebDAV)"
                "content", "file" -> "로컬"
                else -> "네트워크"
            },
            cacheSeconds = controller.property("demuxer-cache-duration")?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 },
            shader = effectiveShader,
            shaderFallbackNotice = fallbackNoticeFor(mutableShader.value, effectiveShader),
            outputWidth = osdWidth?.let { width -> (width - marginLeft - marginRight).takeIf { it > 0 } },
            outputHeight = osdHeight?.let { height -> (height - marginTop - marginBottom).takeIf { it > 0 } },
            displayFps = controller.property("display-fps")?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 },
            decoderDropCount = controller.property("decoder-frame-drop-count")?.toIntOrNull(),
            frameDropCount = controller.property("frame-drop-count")?.toIntOrNull(),
            audioCodec = controller.property("audio-codec-name")?.takeIf { it.isNotBlank() },
            audioSampleRate = controller.property("audio-params/samplerate")?.toDoubleOrNull()
                ?.takeIf { it.isFinite() && it > 0.0 }?.roundToInt(),
            audioChannelCount = controller.property("audio-params/channel-count")?.toIntOrNull(),
            audioOutput = controller.property("current-ao")?.takeIf { it.isNotBlank() },
            audioOutFormat = controller.property("audio-out-params/format")?.takeIf { it.isNotBlank() },
            avSyncSeconds = controller.property("avsync")?.toDoubleOrNull()?.takeIf { it.isFinite() },
            videoBitrate = controller.property("video-bitrate")?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 },
            audioBitrate = controller.property("audio-bitrate")?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 },
            cacheSpeed = controller.property("cache-speed")?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 },
        )
    }

    fun dismissControlError() {
        mutableControlError.value = null
    }

    private fun decimal(value: Double) = String.format(Locale.US, "%.2f", value)

    private fun applySubtitleScale(scale: Double): Boolean =
        controller.setOption("sub-scale", String.format(Locale.US, "%.1f", scale))

    fun pauseForBecomingNoisy() {
        audioFocus.onUserPaused()
        if (controller.playbackStatus() != PlaybackStatus.Playing) return
        controller.setPaused(true)
    }

    /** Media keys and the PiP action: resumes only while the player is visible (no background playback). */
    fun play() {
        if (!hostStarted) return
        when (val state = mutableState.value) {
            is PlaybackState.Ended -> replay()
            is PlaybackState.Ready -> if (!state.isPlaying) resume()
            else -> Unit
        }
    }

    /** Idempotent, unlike a toggle: headset unplug can deliver a pause key and BECOMING_NOISY together. */
    fun pause() {
        if (mutableState.value !is PlaybackState.Ready) return
        audioFocus.onUserPaused()
        // No capture here: a 4K frame takes ~150–250 ms on the main thread. Closing, switching and
        // leaving the app (captureBeforeHidden, stopHost) capture instead.
        controller.setPaused(true)
    }

    fun togglePlayback() {
        val ready = mutableState.value as? PlaybackState.Ready ?: return
        mutableControlError.value = null
        if (ready.isPlaying) pause() else resume()
    }

    private fun resume() {
        if (audioFocus.requestFocus()) controller.setPaused(false)
        else mutableControlError.value = "오디오 포커스를 얻지 못했습니다"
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
        cancelAutoNext()
        if (!audioFocus.requestFocus()) {
            mutableControlError.value = "오디오 포커스를 얻지 못했습니다"
            return
        }
        if (controller.seekTo(0.0)) {
            mutableControlError.value = null
            replayUntil = clock() + REPLAY_GRACE_MS
            controller.setPaused(false)
        } else {
            openMedia(ended.uri, ended.displayName, persistentAccess = currentPersistent, knownKey = currentKey)
        }
    }

    fun setTouchLocked(locked: Boolean) {
        mutableTouchLocked.value = locked && mutableState.value is PlaybackState.Ready
    }

    /** Jumps to the end of the offered opening. */
    fun skipOpening() {
        val target = mutableSkipPrompt.value ?: return
        skipDismissed = true
        mutableSkipPrompt.value = null
        seekTo(target.endSeconds)
    }

    /** Decoded video size for the PiP aspect ratio, or null before the video is known. */
    private fun readVideoSize(): Pair<Int, Int>? {
        val width = controller.property("width")?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        val height = controller.property("height")?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        return width to height
    }

    // --- Pinch zoom / pan ---------------------------------------------------

    private val mutableVideoTransform = MutableStateFlow(VideoTransform())
    /** Session-only pinch zoom (1.0..4.0) and pan; mpv resets the same options on the next file. */
    val videoTransform: StateFlow<VideoTransform> = mutableVideoTransform.asStateFlow()

    /** Applies [scale] (1.0..4.0) and pan as fractions of the scaled video size; called at gesture rate. */
    fun setVideoTransform(scale: Float, panX: Float, panY: Float) {
        if (!isPlayable()) return
        if (!scale.isFinite() || !panX.isFinite() || !panY.isFinite()) return
        val clamped = scale.coerceIn(1f, 4f)
        // video-zoom is log2 of the on-screen scale.
        val zoom = kotlin.math.ln(clamped.toDouble()) / kotlin.math.ln(2.0)
        val applied = controller.setOption("video-zoom", String.format(Locale.US, "%.3f", zoom)) &&
            controller.setOption("video-pan-x", String.format(Locale.US, "%.4f", panX.toDouble())) &&
            controller.setOption("video-pan-y", String.format(Locale.US, "%.4f", panY.toDouble()))
        if (applied) mutableVideoTransform.value = VideoTransform(clamped, panX, panY)
    }

    fun resetVideoTransform() {
        mutableVideoTransform.value = VideoTransform()
        if (!isPlayable()) return
        controller.setOption("video-zoom", "0")
        controller.setOption("video-pan-x", "0")
        controller.setOption("video-pan-y", "0")
    }

    /** On-screen video rect (px) at zoom 1.0, from the OSD rect and its letterbox margins. */
    fun videoAreaSize(): Pair<Int, Int>? {
        if (!isPlayable()) return null
        val osdWidth = controller.property("osd-dimensions/w")?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        val osdHeight = controller.property("osd-dimensions/h")?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        val marginX = (controller.property("osd-dimensions/ml")?.toIntOrNull() ?: 0) +
            (controller.property("osd-dimensions/mr")?.toIntOrNull() ?: 0)
        val marginY = (controller.property("osd-dimensions/mt")?.toIntOrNull() ?: 0) +
            (controller.property("osd-dimensions/mb")?.toIntOrNull() ?: 0)
        val scale = mutableVideoTransform.value.scale
        val width = ((osdWidth - marginX) / scale).roundToInt()
        val height = ((osdHeight - marginY) / scale).roundToInt()
        return if (width > 0 && height > 0) width to height else null
    }

    // --- Stats overlay ------------------------------------------------------

    private val mutableStatsOverlay = MutableStateFlow(false)
    /** Session-only: the video statistics panel is hidden on every launch. */
    val statsOverlayVisible: StateFlow<Boolean> = mutableStatsOverlay.asStateFlow()

    fun setStatsOverlayVisible(visible: Boolean) {
        mutableStatsOverlay.value = visible
    }

    fun toggleStatsOverlay() {
        mutableStatsOverlay.value = !mutableStatsOverlay.value
    }

    // --- Auto play next -----------------------------------------------------

    private val mutableAutoNextCountdown = MutableStateFlow<Int?>(null)
    /** Seconds left before the next episode starts; null while no countdown runs. */
    val autoNextCountdown: StateFlow<Int?> = mutableAutoNextCountdown.asStateFlow()
    private var autoNextJob: Job? = null

    private fun startAutoNextCountdown() {
        cancelAutoNext()
        // Never queue a countdown in tests or without a next episode to open.
        if (preferences?.autoPlayNext != true) return
        if (mutableLoopFile.value) return
        if (mutableEpisodes.value.next == null) return
        autoNextJob = viewModelScope.launch {
            for (remaining in 5 downTo 1) {
                mutableAutoNextCountdown.value = remaining
                delay(1000)
            }
            mutableAutoNextCountdown.value = null
            autoNextJob = null
            playNext()
        }
    }

    fun cancelAutoNext() {
        autoNextJob?.cancel()
        autoNextJob = null
        mutableAutoNextCountdown.value = null
    }

    /** The countdown chip's body: skip the wait and open the next episode now. */
    fun playNextNow() {
        cancelAutoNext()
        playNext()
    }

    private fun resetPlayerControls() {
        endSpeedBoost()
        mutableTouchLocked.value = false
        mutableVideoTransform.value = VideoTransform()
        cancelAutoNext()
        mutableChapters.value = emptyList()
        mutableSkipPrompt.value = null
        openingTarget = null
        skipDismissed = false
        replayUntil = 0L
        pendingResumeSeconds = null
        mutableVideoSize.value = null
        videoFps = null
        mutableShaderFallbackNotice.value = null
    }

    fun setSubtitlePosition(position: Int) {
        controller.setSubtitlePosition(position)
    }
}

/** 0.5..2.0 in 10% steps, so repeated ±10% taps never drift into odd values. */
internal fun normalizeSubtitleScale(scale: Double): Double = (scale.coerceIn(0.5, 2.0) * 10).roundToInt() / 10.0
