package app.dalbit.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dalbit.player.R
import app.dalbit.player.playback.PlaybackState
import app.dalbit.player.playback.PlaybackTimeline
import app.dalbit.player.ui.components.IinaOscCapsule
import app.dalbit.player.ui.gestures.PlayerGestureOverlay
import app.dalbit.player.ui.gestures.handleKeyEvent
import kotlinx.coroutines.delay
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity


@Composable
fun HomeScreen(
    state: PlaybackState,
    onOpenVideo: () -> Unit,
    modifier: Modifier = Modifier,
    onTogglePlayback: () -> Unit = {},
    timeline: PlaybackTimeline = PlaybackTimeline(),
    onSeekTo: (Double) -> Unit = {},
    onReplay: () -> Unit = {},
    controlError: String? = null,
    onSubtitlePositionChange: (Int) -> Unit = {},
    onOpenInspector: () -> Unit = {},
    onToggleFullscreen: () -> Unit = {},
    onToggleSubtitles: () -> Unit = {},
    onBrightnessChange: (Float) -> Unit = {},
    onVolumeChange: (Float) -> Unit = {},
    onVolumeRelative: (Float) -> Unit = {},
    currentShader: app.dalbit.player.playback.ShaderPreset = app.dalbit.player.playback.ShaderPreset.None,
    onSelectShader: (app.dalbit.player.playback.ShaderPreset) -> Unit = {},
    debandEnabled: Boolean = false,
    onToggleDeband: (Boolean) -> Unit = {},
    subTracks: List<app.dalbit.player.playback.MediaTrack> = emptyList(),
    onSelectSubTrack: (Long?) -> Unit = {},
    onOpenSubtitle: () -> Unit = {},
    subtitleFolderAccess: Boolean = true,
    onAllowSubtitleFolder: () -> Unit = {},
    subtitleControls: app.dalbit.player.playback.SubtitleControls = app.dalbit.player.playback.SubtitleControls(),
    onSubDelayChange: (Double) -> Unit = {},
    onSelectEncoding: (app.dalbit.player.playback.SubtitleEncoding) -> Unit = {},
) {
    val ready = state as? PlaybackState.Ready
    val ended = state as? PlaybackState.Ended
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

    var inspectorOpen by remember(mediaKey) { mutableStateOf(false) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var oscOuterHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val clearancePx = with(density) { 12.dp.roundToPx() }

    val capsuleActuallyVisible = mediaKey != null && (controlsVisible || ready?.isPlaying != true || accessible)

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

    Box(modifier.fillMaxSize().onSizeChanged { viewportHeightPx = it.height }.pointerInput(mediaKey) {
        awaitPointerEventScope {
            while (true) {
                if (awaitPointerEvent().type == PointerEventType.Move) {
                    controlsVisible = true
                    interaction++
                }
            }
        }
    }.onKeyEvent { event ->
        if (mediaKey == null || event.type != KeyEventType.KeyUp) false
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
            var screenBrightness by remember { mutableFloatStateOf(0.7f) }
            var screenVolume by remember { mutableFloatStateOf(1.0f) }

            PlayerGestureOverlay(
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
                onBrightnessChange = { b ->
                    screenBrightness = b
                    onBrightnessChange(b)
                },
                onVolumeChange = { v ->
                    screenVolume = v
                    onVolumeChange(v)
                },
                currentBrightness = screenBrightness,
                currentVolume = screenVolume,
                modifier = Modifier.fillMaxSize().semantics { contentDescription = if (controlsVisible) "재생 조작 숨기기" else "재생 조작 표시" }
            )
            if (capsuleActuallyVisible) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .onSizeChanged { oscOuterHeightPx = it.height }
                        .safeDrawingPadding()
                        .padding(horizontal = 24.dp, vertical = 24.dp)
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
                        onOpenInspector = { interact(); inspectorOpen = !inspectorOpen },
                    )
                }
            }

            app.dalbit.player.ui.components.QuickInspectorDrawer(
                isOpen = inspectorOpen,
                currentShader = currentShader,
                onSelectShader = onSelectShader,
                debandEnabled = debandEnabled,
                onToggleDeband = onToggleDeband,
                onClose = { inspectorOpen = false; interact() },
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
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                when (state) {
                    PlaybackState.Empty -> {
                        Text(stringResource(R.string.app_name), color = Color.White, style = MaterialTheme.typography.headlineMedium)
                        Button(onClick = onOpenVideo) { Text("영상 열기") }
                    }
                    PlaybackState.Loading -> {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
                        TextButton(onClick = onOpenVideo) { Text("다른 영상 열기", color = Color.LightGray) }
                    }
                    is PlaybackState.Failed -> {
                        Text(state.message, color = Color.White)
                        Button(onClick = onOpenVideo) { Text("다시 선택") }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun PlaybackPanel(
    title: String,
    playing: Boolean,
    ended: Boolean,
    timeline: PlaybackTimeline,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onSeek: (Double) -> Unit,
    onDragging: (Boolean) -> Unit,
    error: String?,
    modifier: Modifier,
) {
    var preview by remember(title) { mutableStateOf<Double?>(null) }
    val duration = timeline.durationSeconds ?: 0.0
    val position = preview ?: timeline.positionSeconds
    Surface(
        modifier = modifier.widthIn(max = 520.dp).fillMaxWidth()
            .pointerInput(Unit) { detectTapGestures(onTap = {}) },
        color = Color(0xE6222428),
        contentColor = Color.White,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 0.dp,
        shadowElevation = 12.dp,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge, color = Color(0xFFCED0D5))
                TextButton(onClick = onOpen) { Text("열기", color = Color.White) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onSeek((timeline.positionSeconds - 10).coerceAtLeast(0.0)) }, enabled = timeline.canSeek,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) { Text("−10초") }
                FilledTonalButton(onClick = onToggle, modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White, contentColor = Color.Black)) {
                    Text(if (ended) "다시 재생" else if (playing) "일시정지" else "재생")
                }
                TextButton(onClick = { onSeek(timeline.positionSeconds + 10) }, enabled = timeline.canSeek,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) { Text("+10초") }
            }
            Slider(
                value = if (duration > 0) (position / duration).toFloat().coerceIn(0f, 1f) else 0f,
                onValueChange = { preview = it * duration; onDragging(true) },
                onValueChangeFinished = { preview?.let(onSeek); preview = null; onDragging(false) },
                enabled = timeline.canSeek,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "재생 위치" },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(playbackTime(position), style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
                Text(if (ended) "재생 완료" else if (playing) "재생 중" else "일시정지됨",
                    style = MaterialTheme.typography.labelSmall, color = Color.LightGray)
                Text(timeline.durationSeconds?.let(::playbackTime) ?: "--:--",
                    style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
            }
            if (error != null) Text(error, color = Color(0xFFFFC8C8), style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun playbackTime(seconds: Double): String {
    val total = if (seconds.isFinite()) seconds.coerceAtLeast(0.0).toLong() else 0L
    val minutes = (total / 60) % 60
    val remainder = total % 60
    return if (total >= 3600) "%d:%02d:%02d".format(total / 3600, minutes, remainder)
    else "%02d:%02d".format(minutes, remainder)
}
