package app.dalbit.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import app.dalbit.player.R
import app.dalbit.player.data.FolderPin
import app.dalbit.player.data.SmbServer
import app.dalbit.player.net.NETWORK_SCHEMES
import app.dalbit.player.playback.ControlBarStyle
import app.dalbit.player.playback.Episode
import app.dalbit.player.playback.EpisodePlaylist
import app.dalbit.player.playback.FolderSort
import app.dalbit.player.playback.FolderSortSpec
import app.dalbit.player.playback.MediaChapter
import app.dalbit.player.playback.MediaInfo
import app.dalbit.player.playback.MediaTrack
import app.dalbit.player.playback.PlaybackOptions
import app.dalbit.player.playback.PlaybackState
import app.dalbit.player.playback.PlaybackTimeline
import app.dalbit.player.playback.RecentMedia
import app.dalbit.player.playback.RecentOrder
import app.dalbit.player.playback.RecentSortSpec
import app.dalbit.player.playback.SkipTarget
import app.dalbit.player.ui.components.ControlCapsule
import app.dalbit.player.ui.components.DalbitIconButton
import app.dalbit.player.ui.components.InspectorTab
import app.dalbit.player.ui.components.OverlayPillButton
import app.dalbit.player.ui.components.PlaybackStatsOverlay
import app.dalbit.player.ui.components.PlaylistChaptersDrawer
import app.dalbit.player.ui.components.PrimaryPillButton
import app.dalbit.player.ui.components.SecondaryPillButton
import app.dalbit.player.ui.components.SkipButton
import app.dalbit.player.ui.components.dalbitFocusRing
import app.dalbit.player.ui.library.displayMediaTitle
import app.dalbit.player.ui.library.locationLabel
import app.dalbit.player.ui.library.parseMediaDisplay
import app.dalbit.player.ui.gestures.PlayerGestureOverlay
import app.dalbit.player.ui.gestures.handleKeyEvent
import app.dalbit.player.ui.gestures.isStatsChord
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.LocalReduceMotion
import app.dalbit.player.ui.theme.TimecodeStyle
import app.dalbit.player.ui.library.LibraryDestination
import app.dalbit.player.ui.library.LibraryScreen
import app.dalbit.player.ui.library.PlayerSettingsState
import app.dalbit.player.playback.ShaderPreset
import app.dalbit.player.playback.VideoFit
import app.dalbit.player.playback.VideoTransform
import androidx.compose.runtime.saveable.rememberSaveable
import kotlin.math.abs
import kotlinx.coroutines.delay

/** Which network-folder dialog is open: adding a new folder or editing [Edit.server]. */
private sealed interface FolderEditor {
    data object Add : FolderEditor
    data class Edit(val server: SmbServer) : FolderEditor
}


@Composable
fun HomeScreen(
    state: PlaybackState,
    onOpenVideo: () -> Unit,
    modifier: Modifier = Modifier,
    onCloseMedia: () -> Unit = {},
    recent: List<RecentMedia> = emptyList(),
    onOpenRecent: (RecentMedia) -> Unit = {},
    onRemoveRecent: (String) -> Unit = {},
    onHideRecent: (String) -> Unit = onRemoveRecent,
    onRestoreRecent: (String) -> Unit = {},
    options: PlaybackOptions = PlaybackOptions(),
    mediaInfo: MediaInfo? = null,
    onRefreshMediaInfo: () -> Unit = {},
    onTogglePlayback: () -> Unit = {},
    timeline: PlaybackTimeline = PlaybackTimeline(),
    onSeekTo: (Double) -> Unit = {},
    onReplay: () -> Unit = {},
    controlError: String? = null,
    onDismissError: () -> Unit = {},
    onSubtitlePositionChange: (Int) -> Unit = {},
    onOpenInspector: () -> Unit = {},
    onToggleFullscreen: () -> Unit = {},
    onToggleSubtitles: () -> Unit = {},
    onCycleFit: () -> Unit = {},
    onBrightnessChange: (Float) -> Unit = {},
    onVolumeChange: (Float) -> Unit = {},
    currentVolume: () -> Float = { 1.0f },
    currentBrightness: () -> Float = { 0.7f },
    onVolumeRelative: (Float) -> Unit = {},
    inPip: Boolean = false,
    onEnterPip: (() -> Unit)? = null,
    touchLocked: Boolean = false,
    onSetTouchLocked: (Boolean) -> Unit = {},
    skipPrompt: SkipTarget? = null,
    onSkipOpening: () -> Unit = {},
    currentShader: app.dalbit.player.playback.ShaderPreset = app.dalbit.player.playback.ShaderPreset.None,
    onSelectShader: (app.dalbit.player.playback.ShaderPreset) -> Unit = {},
    debandEnabled: Boolean = false,
    onToggleDeband: (Boolean) -> Unit = {},
    onSelectSpeed: (Double) -> Unit = {},
    onAudioDelayChange: (Double) -> Unit = {},
    onVolumePercentChange: (Int) -> Unit = {},
    audioTracks: List<MediaTrack> = emptyList(),
    onSelectAudioTrack: (Long) -> Unit = {},
    subTracks: List<MediaTrack> = emptyList(),
    onSelectSubTrack: (Long?) -> Unit = {},
    onOpenSubtitle: () -> Unit = {},
    subtitleFolderAccess: Boolean = true,
    onAllowSubtitleFolder: () -> Unit = {},
    subtitleControls: app.dalbit.player.playback.SubtitleControls = app.dalbit.player.playback.SubtitleControls(),
    onSubDelayChange: (Double) -> Unit = {},
    onSelectEncoding: (app.dalbit.player.playback.SubtitleEncoding) -> Unit = {},
    onSelectSecondarySubTrack: (Long?) -> Unit = {},
    subtitleScale: Double = 1.0,
    onSubtitleScaleChange: (Double) -> Unit = {},
    hasPrevious: Boolean = false,
    hasNext: Boolean = false,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    episodePlaylist: EpisodePlaylist = EpisodePlaylist(),
    chapters: List<MediaChapter> = emptyList(),
    onSelectEpisode: (Episode) -> Unit = {},
    controlBarStyle: ControlBarStyle = ControlBarStyle.Floating,
    sidebarCollapsed: Boolean = false,
    onToggleSidebarCollapsed: () -> Unit = {},
    folderSort: FolderSortSpec = FolderSortSpec(FolderSort.Name, FolderSort.Name.defaultDirection),
    onSelectFolderSort: (FolderSortSpec) -> Unit = {},
    recentSort: RecentSortSpec = RecentSortSpec(RecentOrder.Recent, RecentOrder.Recent.defaultDirection),
    onSelectRecentSort: (RecentOrder) -> Unit = {},
    speedBoostActive: Boolean = false,
    onSpeedBoostChange: (Boolean) -> Unit = {},
    nasServers: List<SmbServer> = emptyList(),
    nasBrowser: NasBrowserState? = null,
    onNasOpenServer: (String) -> Unit = {},
    onNasSaveServer: (SmbServer, CharArray?) -> Unit = { _, _ -> },
    onNasRemoveServer: (String) -> Unit = {},
    onNasOpenFolder: (String) -> Unit = {},
    onNasGoUp: () -> Unit = {},
    onNasOpenPath: (String) -> Unit = {},
    onNasTogglePin: () -> Unit = {},
    onNasOpenPin: (String, String) -> Unit = { _, _ -> },
    onNasRemovePin: (String, String) -> Unit = { _, _ -> },
    onNasRestorePin: (String, String) -> Unit = { _, _ -> },
    nasPins: List<FolderPin> = emptyList(),
    onNasClose: () -> Unit = {},
    onNasOpenVideo: (android.net.Uri, String) -> Unit = { _, _ -> },
    nasSaving: Boolean = false,
    nasSaveVersion: Long = 0,
    nasTrustPrompt: TrustPrompt? = null,
    nasSaveError: String? = null,
    onNasTrustCertificate: () -> Unit = {},
    onNasDismissTrust: () -> Unit = {},
    onNasDismissSaveError: () -> Unit = {},
    onNasRetry: () -> Unit = {},
    thumbnailCacheBytes: Long = 0L,
    onClearThumbnails: () -> Unit = {},
    onSelectFit: (VideoFit) -> Unit = {},
    shaderFallbackNotice: String? = null,
    updateState: app.dalbit.player.update.UpdateState = app.dalbit.player.update.UpdateState.Idle,
    onCheckUpdate: () -> Unit = {},
    onDownloadUpdate: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
    onOpenInstallPermission: () -> Unit = {},
    onCancelUpdateInstall: () -> Unit = {},
    playerSettings: PlayerSettingsState = PlayerSettingsState(),
    spdifOutput: () -> Boolean = { false },
    /** Pinch zoom and pan of the video; session-only. */
    videoTransform: VideoTransform = VideoTransform(),
    /** On-screen video rect (px) at zoom 1.0, for pinch anchoring and pan limits. */
    videoArea: () -> Pair<Int, Int>? = { null },
    onVideoTransform: (scale: Float, panX: Float, panY: Float) -> Unit = { _, _, _ -> },
    onResetVideoTransform: () -> Unit = {},
    statsOverlayVisible: Boolean = false,
    onToggleStatsOverlay: (Boolean) -> Unit = {},
    /** Seconds until the next episode starts automatically; null while no countdown runs. */
    autoNextCountdown: Int? = null,
    onPlayNextNow: () -> Unit = {},
    onCancelAutoNext: () -> Unit = {},
) {
    val ready = state as? PlaybackState.Ready
    val ended = state as? PlaybackState.Ended
    val failed = state as? PlaybackState.Failed
    val mediaKey = ready?.uri ?: ended?.uri
    var licensesOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var folderEditor by remember { mutableStateOf<FolderEditor?>(null) }
    var deletingServer by remember { mutableStateOf<SmbServer?>(null) }
    // A media intent (e.g. ACTION_VIEW) starts playback; leave the licenses screen then.
    LaunchedEffect(state) {
        if (state != PlaybackState.Empty) licensesOpen = false
    }
    // The open network browser is the folder destination; settings is the only other non-default one.
    val libraryDestination = when {
        nasBrowser != null -> LibraryDestination.Folder(nasBrowser.server.id)
        settingsOpen -> LibraryDestination.Settings
        else -> LibraryDestination.ContinueWatching
    }
    folderEditor?.let { editor ->
        NetworkFolderDialog(
            initial = (editor as? FolderEditor.Edit)?.server,
            saving = nasSaving,
            saveVersion = nasSaveVersion,
            saveError = nasSaveError,
            onSave = onNasSaveServer,
            onDismiss = { folderEditor = null },
            onDismissSaveError = onNasDismissSaveError,
        )
    }
    nasTrustPrompt?.let { prompt ->
        TrustCertificateDialog(prompt = prompt, saving = nasSaving, onTrust = onNasTrustCertificate, onDismiss = onNasDismissTrust)
    }
    deletingServer?.let { server ->
        DeleteFolderDialog(
            server = server,
            onConfirm = {
                deletingServer = null
                onNasRemoveServer(server.id)
            },
            onDismiss = { deletingServer = null },
        )
    }
    var controlsVisible by remember(mediaKey) { mutableStateOf(true) }
    var dragging by remember(mediaKey) { mutableStateOf(false) }
    var interaction by remember(mediaKey) { mutableIntStateOf(0) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val accessible = (context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)?.isTouchExplorationEnabled == true
    val focusRequester = remember { FocusRequester() }
    fun interact() { controlsVisible = true; interaction++ }

    LaunchedEffect(mediaKey) {
        if (mediaKey != null) focusRequester.requestFocus()
    }

    LaunchedEffect(ready?.isPlaying, controlsVisible, dragging, interaction, accessible, controlError) {
        if (ready?.isPlaying == true && controlsVisible && !dragging && !accessible && controlError == null) {
            delay(3000)
            controlsVisible = false
        }
    }

    LaunchedEffect(controlError) {
        if (controlError != null) {
            delay(3000)
            onDismissError()
        }
    }

    var inspectorOpen by remember(mediaKey) { mutableStateOf(false) }
    var inspectorTab by remember(mediaKey) { mutableStateOf(InspectorTab.Video) }
    var playlistOpen by remember(mediaKey) { mutableStateOf(false) }
    val hasPlaylistDrawer = episodePlaylist.items.size > 1 || chapters.isNotEmpty()
    LaunchedEffect(hasPlaylistDrawer) {
        if (!hasPlaylistDrawer) playlistOpen = false
    }
    // A short confirmation after the fit button cycles, so the new label is visible without the drawer.
    var shownFit by remember(mediaKey) { mutableStateOf(options.fit) }
    var fitHud by remember(mediaKey) { mutableStateOf<VideoFit?>(null) }
    LaunchedEffect(options.fit) {
        if (options.fit == shownFit) return@LaunchedEffect
        shownFit = options.fit
        fitHud = options.fit
        delay(1500)
        if (fitHud == options.fit) fitHud = null
    }
    // Touch lock: gestures, controls and keys are ignored until the unlock chip is tapped.
    val locked = touchLocked
    var unlockHintVisible by remember { mutableStateOf(false) }
    var unlockHintToken by remember { mutableIntStateOf(0) }
    var showBuffering by remember(mediaKey) { mutableStateOf(false) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var statsChordKey by remember { mutableStateOf<Key?>(null) }
    var oscOuterHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val clearancePx = with(density) { 12.dp.roundToPx() }
    val reduceMotion = LocalReduceMotion.current

    LaunchedEffect(locked) {
        if (locked) {
            controlsVisible = false
            inspectorOpen = false
            playlistOpen = false
        } else {
            unlockHintVisible = false
        }
    }

    LaunchedEffect(unlockHintToken) {
        if (unlockHintVisible) {
            delay(3000)
            unlockHintVisible = false
        }
    }

    // Buffering shows at once; a short seek only counts when it outlives the 300 ms grace.
    LaunchedEffect(timeline.buffering, timeline.seeking) {
        when {
            timeline.buffering -> showBuffering = true
            timeline.seeking -> {
                delay(300)
                showBuffering = true
            }
            else -> showBuffering = false
        }
    }

    val openBrowser = nasBrowser
    BackHandler(enabled = mediaKey != null || state != PlaybackState.Empty || openBrowser != null || licensesOpen || settingsOpen) {
        when {
            mediaKey != null -> when {
                inspectorOpen -> inspectorOpen = false
                playlistOpen -> playlistOpen = false
                else -> onCloseMedia()
            }
            state != PlaybackState.Empty -> onCloseMedia()
            licensesOpen -> licensesOpen = false
            openBrowser != null && !openBrowser.loading && openBrowser.path.isNotEmpty() -> onNasGoUp()
            openBrowser != null -> onNasClose()
            else -> settingsOpen = false
        }
    }
    // Registered after the handler above, so it wins while the screen is locked; back does nothing then.
    BackHandler(enabled = locked) { }

    val capsuleActuallyVisible =
        !inPip && !locked && !inspectorOpen && !playlistOpen && mediaKey != null &&
            (controlsVisible || ready?.isPlaying != true || accessible)

    LaunchedEffect(capsuleActuallyVisible) {
        if (!capsuleActuallyVisible) {
            oscOuterHeightPx = 0
            // The scrubber leaves the composition mid-drag without an end callback.
            dragging = false
        }
    }

    // The unlock button sits where the capsule was, so subtitles lift above it the same way.
    val unlockVisible = locked && unlockHintVisible && !inPip
    var unlockOuterHeightPx by remember { mutableIntStateOf(0) }
    LaunchedEffect(unlockVisible) {
        if (!unlockVisible) unlockOuterHeightPx = 0
    }

    LaunchedEffect(capsuleActuallyVisible, unlockVisible, oscOuterHeightPx, unlockOuterHeightPx, viewportHeightPx, clearancePx) {
        onSubtitlePositionChange(
            ControlCapsule.calculateSubtitlePosition(
                visible = capsuleActuallyVisible || unlockVisible,
                controlsOuterHeightPx = if (capsuleActuallyVisible) oscOuterHeightPx else unlockOuterHeightPx,
                viewportHeightPx = viewportHeightPx,
                clearancePx = clearancePx
            )
        )
    }

    Box(modifier.fillMaxSize().onSizeChanged { viewportHeightPx = it.height }.pointerInput(mediaKey, locked) {
        awaitPointerEventScope {
            while (true) {
                // Touch already interacts through the gesture overlay; only a mouse wakes the controls.
                val event = awaitPointerEvent()
                if (!locked && event.type == PointerEventType.Move && event.changes.any { it.type == PointerType.Mouse }) {
                    controlsVisible = true
                    interaction++
                }
            }
        }
    }.onKeyEvent { event ->
        // Modifiers may be released before the letter, so the stats chord acts on key down and swallows its key up.
        if (locked || mediaKey == null) false
        else if (event.type == KeyEventType.KeyDown &&
            isStatsChord(event.key, event.isCtrlPressed, event.isAltPressed, event.isShiftPressed)
        ) {
            statsChordKey = event.key
            interact()
            onToggleStatsOverlay(!statsOverlayVisible)
            true
        } else if (event.type == KeyEventType.KeyUp && event.key == statsChordKey) {
            statsChordKey = null
            true
        } else if (event.type != KeyEventType.KeyUp) false
        else handleKeyEvent(
            key = event.key,
            onTogglePlayback = { interact(); if (ended != null) onReplay() else onTogglePlayback() },
            onToggleStats = { interact(); onToggleStatsOverlay(!statsOverlayVisible) },
            ctrlPressed = event.isCtrlPressed,
            altPressed = event.isAltPressed,
            shiftPressed = event.isShiftPressed,
            onSeekRelative = { delta ->
                if (timeline.canSeek) {
                    interact()
                    val dur = timeline.durationSeconds ?: Double.MAX_VALUE
                    val target = (timeline.positionSeconds + delta).coerceIn(0.0, dur)
                    onSeekTo(target)
                }
            },
            onVolumeRelative = { delta ->
                interact()
                onVolumeRelative(delta)
            },
            onToggleFullscreen = {
                interact()
                onToggleFullscreen()
            },
            onToggleInspector = {
                interact()
                playlistOpen = false
                inspectorOpen = !inspectorOpen
            },
            onTogglePlaylist = {
                if (hasPlaylistDrawer) {
                    interact()
                    inspectorOpen = false
                    playlistOpen = !playlistOpen
                }
            },
            onToggleSubtitles = {
                interact()
                onToggleSubtitles()
            },
            onClosePanels = {
                interact()
                inspectorOpen = false
                playlistOpen = false
            },
        )
    }.focusRequester(focusRequester).focusable()) {
        if (mediaKey != null) {
            val displayName = ready?.displayName ?: ended?.displayName
            val mediaUri = ready?.uri ?: ended?.uri
            val titleLines = remember(displayName, mediaUri, nasServers) {
                playerTitleLines(
                    rawName = displayName.orEmpty(),
                    location = locationLabel(mediaUri?.toString().orEmpty(), nasServers),
                )
            }
            val skip = skipPrompt
            // The offer fades out after eight seconds; showing the controls during the opening brings
            // it back. Re-entering the opening (seeking back into it) starts a fresh offer.
            var skipOfferExpired by remember(mediaKey) { mutableStateOf(false) }
            LaunchedEffect(skip) {
                skipOfferExpired = false
                if (skip != null) {
                    delay(8000)
                    skipOfferExpired = true
                }
            }

            if (locked) {
                // The lock lets a tap through only to offer the unlock chip; every other gesture is ignored.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures {
                                unlockHintVisible = true
                                unlockHintToken++
                            }
                        }
                )
            }

            if (!inPip && !locked) PlayerGestureOverlay(
                onSingleTap = {
                    controlsVisible = !controlsVisible
                    interaction++
                },
                onDoubleTapSeek = { delta ->
                    if (timeline.canSeek) {
                        interact()
                        val dur = timeline.durationSeconds ?: Double.MAX_VALUE
                        val target = (timeline.positionSeconds + delta).coerceIn(0.0, dur)
                        onSeekTo(target)
                    }
                },
                onSeekRelative = { delta ->
                    if (timeline.canSeek) {
                        interact()
                        val dur = timeline.durationSeconds ?: Double.MAX_VALUE
                        val target = (timeline.positionSeconds + delta).coerceIn(0.0, dur)
                        onSeekTo(target)
                    }
                },
                onBrightnessChange = onBrightnessChange,
                onVolumeChange = onVolumeChange,
                currentBrightness = currentBrightness,
                currentVolume = currentVolume,
                controlsVisible = controlsVisible,
                videoTransform = videoTransform,
                videoArea = videoArea,
                onVideoTransform = onVideoTransform,
                onResetVideoTransform = onResetVideoTransform,
                onThreeFingerTap = { onToggleStatsOverlay(!statsOverlayVisible) },
                speedBoostActive = speedBoostActive,
                onSpeedBoostChange = onSpeedBoostChange,
                modifier = Modifier.fillMaxSize().semantics { contentDescription = if (controlsVisible) "재생 조작 숨기기" else "재생 조작 표시" }
            )

            if (!inPip && !locked) PlaybackStatsOverlay(
                displayName = displayName,
                mediaInfo = mediaInfo,
                visible = statsOverlayVisible,
                onRefresh = onRefreshMediaInfo,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start)
                    )
                    .padding(start = 16.dp, top = 72.dp),
            )

            // Fit confirmation after the capsule's fit button cycles; the drawer may be closed.
            AnimatedVisibility(
                visible = fitHud != null && !inPip,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .padding(top = 84.dp),
            ) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(DalbitTheme.colors.glassChip)
                        .border(1.dp, DalbitTheme.colors.glassBorder, RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "화면 ${fitHud?.label.orEmpty()}",
                        color = DalbitTheme.colors.onGlassPrimary,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
            // Top scrim, back and file identity: fades with the control capsule.
            AnimatedVisibility(
                visible = capsuleActuallyVisible,
                enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(180)),
                exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(200)),
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
            ) {
                Box(Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.6f),
                                    1f to Color.Transparent
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                            .padding(start = 12.dp, end = 12.dp, top = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DalbitIconButton(
                            icon = R.drawable.ic_arrow_back,
                            contentDescription = "뒤로",
                            onClick = onCloseMedia,
                            tint = DalbitTheme.colors.onGlassPrimary,
                        )
                        Spacer(Modifier.width(4.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = titleLines.title,
                                color = DalbitTheme.colors.onGlassPrimary,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = titleLines.subtitle,
                                color = DalbitTheme.colors.onGlassSecondary,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val speedLabel = if (abs(options.speed - 1.0) > 0.01) {
                            "${String.format(java.util.Locale.US, "%.2f", options.speed).trimEnd('0').trimEnd('.')}×"
                        } else {
                            null
                        }
                        val shaderLabel = when (currentShader) {
                            ShaderPreset.None -> null
                            ShaderPreset.FSR -> "FSR"
                            ShaderPreset.Anime4K -> "Anime4K"
                        }
                        if (speedLabel != null || shaderLabel != null) {
                            val statusText = listOfNotNull(speedLabel, shaderLabel).joinToString(" · ")
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .dalbitFocusRing(RoundedCornerShape(15.dp))
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "재생 설정 열기",
                                    ) {
                                        interact()
                                        playlistOpen = false
                                        inspectorTab = InspectorTab.Video
                                        inspectorOpen = true
                                    }
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 30.dp)
                                        .clip(RoundedCornerShape(15.dp))
                                        .background(Color(0x4D0C0C0E))
                                        .border(1.dp, DalbitTheme.colors.glassBorder, RoundedCornerShape(15.dp))
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = statusText,
                                        color = DalbitTheme.colors.onGlassSecondary,
                                        style = TimecodeStyle,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        if (hasPlaylistDrawer) {
                            DalbitIconButton(
                                icon = R.drawable.ic_playlist,
                                contentDescription = "회차 및 챕터 목록",
                                onClick = {
                                    interact()
                                    inspectorOpen = false
                                    playlistOpen = !playlistOpen
                                },
                                tint = DalbitTheme.colors.onGlassPrimary,
                            )
                        }
                        if (onEnterPip != null) {
                            DalbitIconButton(
                                icon = R.drawable.ic_pip,
                                contentDescription = "화면 속 화면",
                                onClick = {
                                    interact()
                                    onEnterPip()
                                },
                                tint = DalbitTheme.colors.onGlassPrimary,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = capsuleActuallyVisible,
                enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(180)),
                exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(200)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Box(
                    modifier = Modifier
                        .onSizeChanged { oscOuterHeightPx = it.height }
                        .then(
                            if (controlBarStyle == ControlBarStyle.Floating) {
                                Modifier.safeDrawingPadding().padding(horizontal = 16.dp, vertical = 24.dp)
                            } else {
                                Modifier.fillMaxWidth()
                            }
                        )
                ) {
                    ControlCapsule(
                        playing = ready?.isPlaying == true,
                        timeline = timeline,
                        onTogglePlay = { interact(); if (ended != null) onReplay() else onTogglePlayback() },
                        onSeekTo = { interact(); onSeekTo(it) },
                        onSeekRelative = { delta ->
                            interact()
                            val dur = timeline.durationSeconds ?: Double.MAX_VALUE
                            val target = (timeline.positionSeconds + delta).coerceIn(0.0, dur)
                            onSeekTo(target)
                        },
                        onDragging = { dragging = it; interact() },
                        fitLabel = options.fit.label,
                        onCycleFit = { interact(); onCycleFit() },
                        // A secondary subtitle is on screen even though no primary track is selected.
                        subtitlesEnabled = subTracks.any { it.selected || it.secondary },
                        onToggleSubtitles = { interact(); onToggleSubtitles() },
                        onOpenInspector = { interact(); playlistOpen = false; inspectorOpen = !inspectorOpen },
                        hasPrevious = hasPrevious,
                        hasNext = hasNext,
                        onPrevious = { interact(); onPrevious() },
                        onNext = { interact(); onNext() },
                        onLock = { interact(); onSetTouchLocked(true) },
                        chapterStarts = skip?.let { listOf(it.startSeconds, it.endSeconds) } ?: emptyList(),
                        style = controlBarStyle,
                        chapters = chapters,
                        onOpenSubtitlesTab = {
                            interact()
                            playlistOpen = false
                            inspectorTab = InspectorTab.Subtitles
                            inspectorOpen = true
                        },
                        onOpenVideoTab = {
                            interact()
                            playlistOpen = false
                            inspectorTab = InspectorTab.Video
                            inspectorOpen = true
                        },
                    )
                }
            }

            AnimatedVisibility(
                visible = ended != null && !inPip && !locked && !inspectorOpen && !playlistOpen && autoNextCountdown == null,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(150)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .safeDrawingPadding()
                    .padding(horizontal = 24.dp),
            ) {
                val nextEpisode = episodePlaylist.items.getOrNull(episodePlaylist.currentIndex + 1)
                EndedPlaybackCard(
                    currentTitle = displayMediaTitle(ended?.displayName.orEmpty()),
                    nextTitle = nextEpisode?.let { displayMediaTitle(it.name) },
                    hasNext = hasNext,
                    onNext = { interact(); onNext() },
                    onReplay = { interact(); onReplay() },
                    onCloseMedia = onCloseMedia,
                )
            }

            val skipVisible = skip != null && !inPip && !locked && !inspectorOpen && !playlistOpen &&
                (!skipOfferExpired || capsuleActuallyVisible)
            // Kept through the fade-out, after the prompt itself is already null.
            var shownSkip by remember(mediaKey) { mutableStateOf<SkipTarget?>(null) }
            if (skip != null) shownSkip = skip
            // The screen's lower right corner, as in streaming players: 40 dp above the safe area,
            // rising to 16 dp above the panel while it is shown (its measured height already includes
            // the bottom inset). The button glides between the two heights.
            val bottomInset = with(density) { WindowInsets.safeDrawing.getBottom(density).toDp() }
            val skipBottom by animateDpAsState(
                if (oscOuterHeightPx > 0) with(density) { oscOuterHeightPx.toDp() } - 8.dp else bottomInset + 40.dp,
                label = "skipBottom",
            )
            AnimatedVisibility(
                visible = skipVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                    .padding(end = 40.dp, bottom = skipBottom),
            ) {
                SkipButton(text = shownSkip?.label.orEmpty(), onClick = onSkipOpening)
            }

            // Auto-next countdown in the same corner: the body plays now, "취소" stops the wait.
            var shownCountdown by remember(mediaKey) { mutableIntStateOf(0) }
            autoNextCountdown?.let { shownCountdown = it }
            AnimatedVisibility(
                visible = autoNextCountdown != null && !inPip && !locked && !inspectorOpen && !playlistOpen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                    .padding(end = 40.dp, bottom = skipBottom),
            ) {
                AutoNextChip(
                    seconds = shownCountdown,
                    onPlayNow = { interact(); onPlayNextNow() },
                    onCancel = { interact(); onCancelAutoNext() },
                )
            }

            if (!inPip && !locked) PlaylistChaptersDrawer(
                isOpen = playlistOpen,
                onClose = { playlistOpen = false; interact() },
                playlist = episodePlaylist,
                chapters = chapters,
                positionSeconds = timeline.positionSeconds,
                recent = recent,
                onSelectEpisode = { episode ->
                    interact()
                    onSelectEpisode(episode)
                },
                onSeekTo = { start ->
                    interact()
                    onSeekTo(start)
                },
                modifier = Modifier.align(Alignment.CenterEnd),
            )

            if (!inPip && !locked) app.dalbit.player.ui.components.QuickInspectorDrawer(
                serverNameFor = { host -> nasServers.firstOrNull { it.host.equals(host, ignoreCase = true) }?.name },
                currentFit = options.fit,
                onSelectFit = onSelectFit,
                isOpen = inspectorOpen,
                currentShader = currentShader,
                onSelectShader = onSelectShader,
                shaderFallbackNotice = shaderFallbackNotice,
                debandEnabled = debandEnabled,
                onToggleDeband = onToggleDeband,
                hardwareDecoding = playerSettings.hardwareDecoding,
                onToggleHardwareDecoding = playerSettings.onToggleHardwareDecoding,
                audioPassthrough = playerSettings.audioPassthrough,
                passthroughAvailable = playerSettings.passthroughAvailable,
                onToggleAudioPassthrough = playerSettings.onToggleAudioPassthrough,
                loopFile = playerSettings.loopFile,
                onToggleLoopFile = playerSettings.onToggleLoopFile,
                spdifOutput = spdifOutput,
                statsOverlayVisible = statsOverlayVisible,
                onToggleStatsOverlay = onToggleStatsOverlay,
                selectedTab = inspectorTab,
                onSelectTab = { inspectorTab = it },
                onClose = { inspectorOpen = false; interact() },
                currentSpeed = options.speed,
                onSelectSpeed = onSelectSpeed,
                audioTracks = audioTracks,
                selectedAudioTrackId = audioTracks.firstOrNull { it.selected }?.id,
                onSelectAudioTrack = onSelectAudioTrack,
                audioDelaySeconds = options.audioDelay,
                onAudioDelayChange = onAudioDelayChange,
                volumePercent = options.volume.coerceIn(100, 200),
                onVolumePercentChange = onVolumePercentChange,
                subTracks = subTracks,
                selectedSubTrackId = subTracks.firstOrNull { it.selected }?.id,
                onSelectSubTrack = onSelectSubTrack,
                onOpenSubtitle = onOpenSubtitle,
                subtitleFolderAccess = subtitleFolderAccess,
                onAllowSubtitleFolder = onAllowSubtitleFolder,
                subtitleControls = subtitleControls,
                onSubDelayChange = onSubDelayChange,
                onSelectEncoding = onSelectEncoding,
                secondarySubTrackId = subTracks.firstOrNull { it.secondary }?.id,
                onSelectSecondarySubTrack = onSelectSecondarySubTrack,
                subtitleScale = subtitleScale,
                onSubtitleScaleChange = onSubtitleScaleChange,
                displayName = ready?.displayName ?: ended?.displayName,
                mediaUri = ready?.uri?.toString() ?: ended?.uri?.toString(),
                mediaInfo = mediaInfo,
                onRefreshMediaInfo = onRefreshMediaInfo,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        } else if (state == PlaybackState.Empty && licensesOpen) {
            LicensesScreen(
                onClose = { licensesOpen = false },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            when (state) {
                PlaybackState.Empty -> LibraryScreen(
                    destination = libraryDestination,
                    onNavigate = { target ->
                        when (target) {
                            is LibraryDestination.Folder -> {
                                settingsOpen = false
                                if (nasBrowser?.server?.id != target.serverId) onNasOpenServer(target.serverId)
                            }
                            LibraryDestination.ContinueWatching -> {
                                settingsOpen = false
                                onNasClose()
                            }
                            LibraryDestination.Settings -> {
                                onNasClose()
                                settingsOpen = true
                            }
                        }
                    },
                    recent = recent,
                    recentSort = recentSort,
                    onSelectRecentSort = onSelectRecentSort,
                    onOpenRecent = onOpenRecent,
                    onRemoveRecent = onRemoveRecent,
                    onHideRecent = onHideRecent,
                    onRestoreRecent = onRestoreRecent,
                    onOpenDevice = onOpenVideo,
                    servers = nasServers,
                    onAddServer = { folderEditor = FolderEditor.Add },
                    onEditServer = { folderEditor = FolderEditor.Edit(it) },
                    onRemoveServer = { deletingServer = it },
                    serverLabel = { it.locationLabel() },
                    pins = nasPins,
                    currentFolderPath = nasBrowser?.path,
                    onOpenPin = { pin ->
                        settingsOpen = false
                        onNasOpenPin(pin.serverId, pin.path)
                    },
                    onRemovePin = { pin -> onNasRemovePin(pin.serverId, pin.path) },
                    onRestorePin = { pin -> onNasRestorePin(pin.serverId, pin.path) },
                    folderContent = { contentModifier ->
                        val browser = nasBrowser
                        if (browser != null) {
                            NasBrowserPane(
                                browser = browser,
                                pinned = nasPins.any { it.serverId == browser.server.id && it.path == browser.path },
                                folderSort = folderSort,
                                onSelectFolderSort = onSelectFolderSort,
                                onGoUp = onNasGoUp,
                                onTogglePin = onNasTogglePin,
                                onOpenPath = onNasOpenPath,
                                onOpenFolder = onNasOpenFolder,
                                onOpenVideo = onNasOpenVideo,
                                onRetry = onNasRetry,
                                // The saved list holds the edited values; the browser keeps the ones it opened with.
                                onEditServer = { folderEditor = FolderEditor.Edit(nasServers.firstOrNull { it.id == browser.server.id } ?: browser.server) },
                                progressFor = { uri -> recent.firstOrNull { it.uri == uri.toString() } },
                                modifier = contentModifier,
                            )
                        }
                    },
                    thumbnailCacheBytes = thumbnailCacheBytes,
                    onClearThumbnails = onClearThumbnails,
                    onOpenLicenses = { licensesOpen = true },
                    updateState = updateState,
                    onCheckUpdate = onCheckUpdate,
                    onDownloadUpdate = onDownloadUpdate,
                    onInstallUpdate = onInstallUpdate,
                    onOpenInstallPermission = onOpenInstallPermission,
                    onCancelUpdateInstall = onCancelUpdateInstall,
                    settings = playerSettings,
                    sidebarCollapsed = sidebarCollapsed,
                    onToggleSidebarCollapsed = onToggleSidebarCollapsed,
                )
                PlaybackState.Loading -> Column(
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onSurfaceVariant, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    TextButton(onClick = onOpenVideo) { Text("다른 영상 열기", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                is PlaybackState.Failed -> Column(
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    if (state.missingFile) {
                        Text("파일을 찾을 수 없습니다", color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            if (state.ambiguous) {
                                "비슷한 파일이 여러 개 있어 폴더에서 골라 주세요"
                            } else {
                                "이름이 바뀌었거나 지워진 것 같습니다"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            state.nearestFolder?.let { (serverId, path) ->
                                PrimaryPillButton(
                                    text = "가까운 폴더 열기",
                                    onClick = {
                                        onNasOpenPin(serverId, path)
                                        onCloseMedia()
                                    },
                                )
                            }
                            state.libraryKey?.let { libraryKey ->
                                SecondaryPillButton(
                                    text = "목록에서 빼기",
                                    onClick = {
                                        onRemoveRecent(libraryKey)
                                        onCloseMedia()
                                    },
                                )
                            }
                        }
                        TextButton(onClick = onCloseMedia) { Text("처음으로", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    } else {
                        Text(state.message, color = MaterialTheme.colorScheme.onSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (state.uri.scheme in NETWORK_SCHEMES) {
                                PrimaryPillButton(
                                    text = "다시 시도",
                                    onClick = { onNasOpenVideo(state.uri, state.displayName) },
                                )
                            } else {
                                PrimaryPillButton(text = "다시 선택", onClick = onOpenVideo)
                            }
                            TextButton(onClick = onCloseMedia) { Text("처음으로", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                else -> Unit
            }
        }

        if (showBuffering && mediaKey != null && !inPip) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center).size(28.dp),
                color = DalbitTheme.colors.onGlassPrimary,
                strokeWidth = 2.dp,
            )
        }

        if (unlockVisible) {
            Text(
                text = "화면 잠금 중 · 버튼을 눌러 해제",
                color = DalbitTheme.colors.onGlassSecondary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .padding(top = 32.dp),
            )
            OverlayPillButton(
                text = "잠금 해제",
                onClick = {
                    unlockHintVisible = false
                    onSetTouchLocked(false)
                    // Unlocking should reveal the controls again, then they auto-hide as usual.
                    controlsVisible = true
                    interaction++
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { unlockOuterHeightPx = it.height }
                    .safeDrawingPadding()
                    .padding(bottom = 40.dp),
                leadingIcon = R.drawable.ic_lock_open,
            )
        }

        if (controlError != null && !inPip) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 72.dp)
                    .widthIn(max = 420.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(DalbitTheme.colors.glassChip)
                    .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f), MaterialTheme.shapes.medium)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(controlError, color = DalbitTheme.colors.onGlassPrimary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Two top-bar lines: the series or movie title, then episode context or the media location. */
internal data class PlayerTitle(val title: String, val subtitle: String)

private val EpisodeCodePattern = Regex(
    "^(S\\d{1,2}E\\d{1,3}|E\\d{1,3}|EP\\s*\\d{1,3}|\\d{1,3}화|\\d{1,3})$",
    RegexOption.IGNORE_CASE,
)

/**
 * Puts the episode code first, as the top bar reads it: "Season 01 (2025) · S01E02" becomes
 * "S01E02 · Season 01 (2025)". A label without an episode code is returned unchanged.
 */
internal fun episodeFirstLabel(label: String): String {
    val parts = label.split(" · ").map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.size < 2) return parts.joinToString(" · ")
    val episodeIndex = parts.indexOfFirst { EpisodeCodePattern.matches(it) }
    if (episodeIndex <= 0) return parts.joinToString(" · ")
    val rest = parts.filterIndexed { index, _ -> index != episodeIndex }
    return (listOf(parts[episodeIndex]) + rest).joinToString(" · ")
}

/**
 * Title lines for the player top bar, parsed the same way as library cards: the series/movie title
 * first, then the episode (code before season) or the media location. Raw file names and folder
 * paths stay in the info tab.
 */
internal fun playerTitleLines(rawName: String, location: String): PlayerTitle {
    val parsed = parseMediaDisplay(rawName, location)
    val episode = parsed.episodeLabel?.let(::episodeFirstLabel)
    return PlayerTitle(parsed.primaryTitle, episode ?: location)
}

@Composable
private fun EndedPlaybackCard(
    currentTitle: String,
    nextTitle: String?,
    hasNext: Boolean,
    onNext: () -> Unit,
    onReplay: () -> Unit,
    onCloseMedia: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(DalbitTheme.colors.glassCapsule)
            .border(1.dp, DalbitTheme.colors.glassBorder, shape)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "재생 완료",
            color = DalbitTheme.colors.textTertiary,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            text = currentTitle,
            color = DalbitTheme.colors.onGlassPrimary,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (hasNext && !nextTitle.isNullOrBlank()) {
            Text(
                text = "다음 화 · $nextTitle",
                color = DalbitTheme.colors.onGlassSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (hasNext) {
                PrimaryPillButton(
                    text = "다음 화 재생",
                    onClick = onNext,
                    leadingIcon = R.drawable.ic_skip_next,
                    modifier = Modifier.weight(1f),
                )
                SecondaryPillButton(
                    text = "다시 보기",
                    onClick = onReplay,
                    leadingIcon = R.drawable.ic_restart,
                )
            } else {
                PrimaryPillButton(
                    text = "다시 보기",
                    onClick = onReplay,
                    leadingIcon = R.drawable.ic_restart,
                    modifier = Modifier.weight(1f),
                )
                SecondaryPillButton(
                    text = "목록으로",
                    onClick = onCloseMedia,
                    leadingIcon = R.drawable.ic_arrow_back,
                )
            }
        }
    }
}

/**
 * Auto-next countdown in the opening-skip chip's corner: the body starts the next episode now,
 * "취소" stops the wait.
 */
@Composable
private fun AutoNextChip(seconds: Int, onPlayNow: () -> Unit, onCancel: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(DalbitTheme.colors.glassChip)
            .border(1.dp, DalbitTheme.colors.onGlassSecondary, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onPlayNow)
                .padding(start = 22.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${seconds}초 후 다음 화",
                color = DalbitTheme.colors.onGlassPrimary,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
        }
        Text(
            text = "·",
            color = DalbitTheme.colors.onGlassSecondary,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
        )
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onCancel)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "취소",
                color = DalbitTheme.colors.onGlassPrimary,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                maxLines = 1,
            )
        }
    }
}
