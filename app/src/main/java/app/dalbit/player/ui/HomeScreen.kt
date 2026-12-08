package app.dalbit.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dalbit.player.R
import app.dalbit.player.data.SmbServer
import app.dalbit.player.playback.MediaInfo
import app.dalbit.player.playback.MediaTrack
import app.dalbit.player.playback.PlaybackOptions
import app.dalbit.player.playback.PlaybackState
import app.dalbit.player.playback.PlaybackTimeline
import app.dalbit.player.playback.RecentMedia
import app.dalbit.player.playback.SkipTarget
import app.dalbit.player.ui.components.IinaOscCapsule
import app.dalbit.player.ui.gestures.PlayerGestureOverlay
import app.dalbit.player.ui.gestures.handleKeyEvent
import kotlinx.coroutines.delay


@Composable
fun HomeScreen(
    state: PlaybackState,
    onOpenVideo: () -> Unit,
    modifier: Modifier = Modifier,
    onCloseMedia: () -> Unit = {},
    recent: List<RecentMedia> = emptyList(),
    onOpenRecent: (RecentMedia) -> Unit = {},
    onRemoveRecent: (String) -> Unit = {},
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
    touchLocked: Boolean = false,
    onSetTouchLocked: (Boolean) -> Unit = {},
    skipPrompt: SkipTarget? = null,
    onSkipOpening: () -> Unit = {},
    onDismissSkip: () -> Unit = {},
    onSkipForward: () -> Unit = {},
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
    hasPrevious: Boolean = false,
    hasNext: Boolean = false,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    nasServers: List<SmbServer> = emptyList(),
    nasBrowser: NasBrowserState? = null,
    onNasOpenServer: (String) -> Unit = {},
    onNasSaveServer: (SmbServer, CharArray?) -> Unit = { _, _ -> },
    onNasRemoveServer: (String) -> Unit = {},
    onNasOpenFolder: (String) -> Unit = {},
    onNasGoUp: () -> Unit = {},
    onNasClose: () -> Unit = {},
    onNasOpenVideo: (android.net.Uri, String) -> Unit = { _, _ -> },
) {
    val ready = state as? PlaybackState.Ready
    val ended = state as? PlaybackState.Ended
    val failed = state as? PlaybackState.Failed
    val mediaKey = ready?.uri ?: ended?.uri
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
    // Touch lock: gestures, controls and keys are ignored until the unlock chip is tapped.
    val locked = touchLocked
    var unlockHintVisible by remember { mutableStateOf(false) }
    var unlockHintToken by remember { mutableIntStateOf(0) }
    var showBuffering by remember(mediaKey) { mutableStateOf(false) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var oscOuterHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val clearancePx = with(density) { 12.dp.roundToPx() }

    LaunchedEffect(locked) {
        if (locked) {
            controlsVisible = false
            inspectorOpen = false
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
    BackHandler(enabled = mediaKey != null || state != PlaybackState.Empty || openBrowser != null) {
        when {
            mediaKey != null -> if (inspectorOpen) inspectorOpen = false else onCloseMedia()
            state != PlaybackState.Empty -> onCloseMedia()
            openBrowser != null && !openBrowser.loading && openBrowser.error == null && openBrowser.path.isNotEmpty() -> onNasGoUp()
            else -> onNasClose()
        }
    }
    // Registered after the handler above, so it wins while the screen is locked; back does nothing then.
    BackHandler(enabled = locked) { }

    val capsuleActuallyVisible = !inPip && !locked && mediaKey != null && (controlsVisible || ready?.isPlaying != true || accessible)

    LaunchedEffect(capsuleActuallyVisible) {
        if (!capsuleActuallyVisible) {
            oscOuterHeightPx = 0
            // The scrubber leaves the composition mid-drag without an end callback.
            dragging = false
        }
    }

    LaunchedEffect(capsuleActuallyVisible, oscOuterHeightPx, viewportHeightPx, clearancePx) {
        onSubtitlePositionChange(
            IinaOscCapsule.calculateSubtitlePosition(
                visible = capsuleActuallyVisible,
                controlsOuterHeightPx = oscOuterHeightPx,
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
        if (locked || mediaKey == null || event.type != KeyEventType.KeyUp) false
        else handleKeyEvent(
            key = event.key,
            onTogglePlayback = { interact(); if (ended != null) onReplay() else onTogglePlayback() },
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
                inspectorOpen = !inspectorOpen
            },
            onToggleSubtitles = {
                interact()
                onToggleSubtitles()
            },
            onClosePanels = {
                interact()
                if (inspectorOpen) inspectorOpen = false
            }
        )
    }.focusRequester(focusRequester).focusable()) {
        if (mediaKey != null) {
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
                modifier = Modifier.fillMaxSize().semantics { contentDescription = if (controlsVisible) "재생 조작 숨기기" else "재생 조작 표시" }
            )
            if (capsuleActuallyVisible) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .onSizeChanged { oscOuterHeightPx = it.height }
                        .safeDrawingPadding()
                        .padding(horizontal = 12.dp, vertical = 24.dp)
                ) {
                    IinaOscCapsule(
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
                        subtitlesEnabled = subTracks.any { it.selected },
                        onToggleSubtitles = { interact(); onToggleSubtitles() },
                        onOpenInspector = { interact(); inspectorOpen = !inspectorOpen },
                        hasPrevious = hasPrevious,
                        hasNext = hasNext,
                        onPrevious = { interact(); onPrevious() },
                        onNext = { interact(); onNext() },
                        onSkipForward = { interact(); onSkipForward() },
                        onLock = { interact(); onSetTouchLocked(true) },
                    )
                }
            }

            val skip = skipPrompt
            if (skip != null && !inPip && !locked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        // Measured above safeDrawingPadding, the capsule height already includes the bottom inset.
                        .then(
                            if (oscOuterHeightPx > 0) {
                                Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                            } else {
                                Modifier.safeDrawingPadding()
                            }
                        )
                        .padding(
                            end = 12.dp,
                            bottom = with(density) { oscOuterHeightPx.toDp() } +
                                if (oscOuterHeightPx > 0) 8.dp else 24.dp,
                        )
                ) {
                    SkipChip(target = skip, onSkip = onSkipOpening, onDismiss = onDismissSkip)
                }
            }

            if (!inPip && !locked) app.dalbit.player.ui.components.QuickInspectorDrawer(
                isOpen = inspectorOpen,
                currentShader = currentShader,
                onSelectShader = onSelectShader,
                debandEnabled = debandEnabled,
                onToggleDeband = onToggleDeband,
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
                displayName = ready?.displayName ?: ended?.displayName,
                mediaUri = ready?.uri?.toString() ?: ended?.uri?.toString(),
                mediaInfo = mediaInfo,
                onRefreshMediaInfo = onRefreshMediaInfo,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        } else if (state == PlaybackState.Empty && nasBrowser != null) {
            val browser = nasBrowser
            NasBrowserScreen(
                browser = browser,
                onGoUp = onNasGoUp,
                onClose = onNasClose,
                onOpenFolder = onNasOpenFolder,
                onOpenVideo = onNasOpenVideo,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            when (state) {
                PlaybackState.Empty -> EmptyHome(
                    onOpenVideo = onOpenVideo,
                    recent = recent,
                    onOpenRecent = onOpenRecent,
                    onRemoveRecent = onRemoveRecent,
                    nasServers = nasServers,
                    onNasOpenServer = onNasOpenServer,
                    onNasSaveServer = onNasSaveServer,
                    onNasRemoveServer = onNasRemoveServer,
                )
                PlaybackState.Loading -> Column(
                    modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
                    TextButton(onClick = onOpenVideo) { Text("다른 영상 열기", color = Color.LightGray) }
                }
                is PlaybackState.Failed -> Column(
                    modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    Text(state.message, color = Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = onOpenVideo) { Text("다시 선택") }
                        TextButton(onClick = onCloseMedia) { Text("처음으로", color = Color.LightGray) }
                    }
                }
                else -> Unit
            }
        }

        if (showBuffering && mediaKey != null && !inPip) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center).size(28.dp),
                color = Color.White,
                strokeWidth = 2.dp,
            )
        }

        if (locked && unlockHintVisible && !inPip) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xE616161A))
                    .clickable {
                        unlockHintVisible = false
                        onSetTouchLocked(false)
                        // Unlocking should reveal the controls again, then they auto-hide as usual.
                        controlsVisible = true
                        interaction++
                    }
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text("잠금 해제", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (controlError != null && !inPip) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 16.dp)
                    .widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xE616161A))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(controlError, color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** "오프닝 건너뛰기" offer above the controls, with a small dismiss button. */
@Composable
private fun SkipChip(target: SkipTarget, onSkip: () -> Unit, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xE616161A))
            .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = target.label,
            color = Color.White,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.clickable(onClick = onSkip).padding(vertical = 4.dp),
        )
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onDismiss)
                .semantics { contentDescription = "건너뛰기 닫기" },
            contentAlignment = Alignment.Center,
        ) {
            Text("✕", color = Color.LightGray, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun EmptyHome(
    onOpenVideo: () -> Unit,
    recent: List<RecentMedia>,
    onOpenRecent: (RecentMedia) -> Unit,
    onRemoveRecent: (String) -> Unit,
    nasServers: List<SmbServer>,
    onNasOpenServer: (String) -> Unit,
    onNasSaveServer: (SmbServer, CharArray?) -> Unit,
    onNasRemoveServer: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        contentPadding = PaddingValues(vertical = 24.dp),
    ) {
        item {
            Text(stringResource(R.string.app_name), color = Color.White, style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Button(onClick = onOpenVideo) { Text("영상 열기") }
        }
        item {
            NasServerSection(
                servers = nasServers,
                onOpenServer = onNasOpenServer,
                onSaveServer = onNasSaveServer,
                onRemoveServer = onNasRemoveServer,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            )
        }
        items(recent, key = { it.key }) { media ->
            RecentRow(
                media = media,
                onOpen = { onOpenRecent(media) },
                onRemove = { onRemoveRecent(media.key) },
            )
        }
    }
}

@Composable
private fun RecentRow(
    media: RecentMedia,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x14FFFFFF))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = media.name,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
            val watched = android.text.format.DateUtils.getRelativeTimeSpanString(
                media.updatedAt, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS,
            )
            val duration = media.durationSeconds
            if (!media.completed && duration != null && duration > 0.0) {
                LinearProgressIndicator(
                    progress = { (media.positionSeconds / duration).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.2f),
                )
            }
            val progress = when {
                media.completed -> "다 봄"
                duration != null && duration > 0.0 ->
                    "${IinaOscCapsule.formatTime(media.positionSeconds)} / ${IinaOscCapsule.formatTime(duration)}"
                else -> null
            }
            Text(
                text = listOfNotNull(progress, watched.toString()).joinToString(" · "),
                color = Color.LightGray,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onRemove)
                .semantics { contentDescription = "목록에서 빼기" },
            contentAlignment = Alignment.Center,
        ) {
            Text("✕", color = Color.LightGray, style = MaterialTheme.typography.labelMedium)
        }
    }
}
