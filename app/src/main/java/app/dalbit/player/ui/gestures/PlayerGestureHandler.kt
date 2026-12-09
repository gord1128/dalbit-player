package app.dalbit.player.ui.gestures

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dalbit.player.R
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.TimecodeStyle
import kotlinx.coroutines.delay
import kotlin.math.abs

enum class GestureZone { LEFT, CENTER, RIGHT }

fun classifyGestureZone(x: Float, totalWidth: Float): GestureZone {
    if (totalWidth <= 0f) return GestureZone.CENTER
    val ratio = x / totalWidth
    return when {
        ratio < 0.30f -> GestureZone.LEFT
        ratio > 0.70f -> GestureZone.RIGHT
        else -> GestureZone.CENTER
    }
}

fun calculateBrightnessDelta(dragDeltaY: Float, totalHeight: Float, sensitivity: Float = 1.0f): Float {
    if (totalHeight <= 0f) return 0f
    return (-dragDeltaY / totalHeight) * sensitivity
}

fun calculateVolumeDelta(dragDeltaY: Float, totalHeight: Float, sensitivity: Float = 1.0f): Float {
    if (totalHeight <= 0f) return 0f
    return (-dragDeltaY / totalHeight) * sensitivity
}

fun calculateSeekDeltaSeconds(dragDeltaX: Float, totalWidth: Float, windowFactor: Double = 90.0): Double {
    if (totalWidth <= 0f) return 0.0
    return (dragDeltaX / totalWidth).toDouble() * windowFactor
}

fun handleKeyEvent(
    key: Key,
    onTogglePlayback: () -> Unit = {},
    onSeekRelative: (Double) -> Unit = {},
    onVolumeRelative: (Float) -> Unit = {},
    onToggleFullscreen: () -> Unit = {},
    onToggleInspector: () -> Unit = {},
    onToggleSubtitles: () -> Unit = {},
    onClosePanels: () -> Unit = {},
): Boolean {
    return when (key) {
        Key.Spacebar -> {
            onTogglePlayback()
            true
        }
        Key.DirectionLeft -> {
            onSeekRelative(-5.0)
            true
        }
        Key.DirectionRight -> {
            onSeekRelative(5.0)
            true
        }
        Key.J -> {
            onSeekRelative(-10.0)
            true
        }
        Key.L -> {
            onSeekRelative(10.0)
            true
        }
        Key.DirectionUp -> {
            onVolumeRelative(0.05f)
            true
        }
        Key.DirectionDown -> {
            onVolumeRelative(-0.05f)
            true
        }
        Key.F -> {
            onToggleFullscreen()
            true
        }
        Key.I -> {
            onToggleInspector()
            true
        }
        Key.C -> {
            onToggleSubtitles()
            true
        }
        Key.Escape -> {
            onClosePanels()
            true
        }
        else -> false
    }
}

enum class HudType { NONE, BRIGHTNESS, VOLUME, SEEK }

/** Which gesture a drag turned into once it passed the touch slop. */
private enum class DragAxis { NONE, VERTICAL, HORIZONTAL }

@Composable
fun PlayerGestureOverlay(
    onSingleTap: () -> Unit,
    onDoubleTapSeek: (Double) -> Unit,
    onSeekRelative: (Double) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    /** Read when a brightness drag starts, so the drag never jumps from a stale value. */
    currentBrightness: () -> Float,
    /** Read when a volume drag starts, so the drag never jumps from a stale value. */
    currentVolume: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {}
) {
    var activeHud by remember { mutableStateOf(HudType.NONE) }
    var seekDeltaText by remember { mutableStateOf("") }
    var hudDismissJob by remember { mutableIntStateOf(0) }
    // True while a drag drives the HUD; the dismiss countdown starts when the finger lifts.
    var hudHeld by remember { mutableStateOf(false) }
    // Brightness or volume shown on the HUD, updated in whole-percent steps.
    var hudLevel by remember { mutableFloatStateOf(0f) }

    // The pointer loops below outlive recompositions; they must call the latest callbacks
    // (e.g. seeks computed from the current position) and read the latest levels.
    val latestTap by rememberUpdatedState(onSingleTap)
    val latestDoubleTapSeek by rememberUpdatedState(onDoubleTapSeek)
    val latestSeekRelative by rememberUpdatedState(onSeekRelative)
    val latestBrightnessChange by rememberUpdatedState(onBrightnessChange)
    val latestVolumeChange by rememberUpdatedState(onVolumeChange)
    val latestBrightness by rememberUpdatedState(currentBrightness)
    val latestVolume by rememberUpdatedState(currentVolume)

    LaunchedEffect(activeHud, hudDismissJob, hudHeld) {
        if (activeHud != HudType.NONE && !hudHeld) {
            delay(1500)
            activeHud = HudType.NONE
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalWidth = constraints.maxWidth.toFloat()
        val totalHeight = constraints.maxHeight.toFloat()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(totalWidth, totalHeight) {
                    detectTapGestures(
                        onTap = { latestTap() },
                        onDoubleTap = { offset ->
                            val zone = classifyGestureZone(offset.x, totalWidth)
                            when (zone) {
                                GestureZone.LEFT -> {
                                    latestDoubleTapSeek(-10.0)
                                    seekDeltaText = "-10초"
                                    activeHud = HudType.SEEK
                                    hudDismissJob++
                                }
                                GestureZone.RIGHT -> {
                                    latestDoubleTapSeek(10.0)
                                    seekDeltaText = "+10초"
                                    activeHud = HudType.SEEK
                                    hudDismissJob++
                                }
                                GestureZone.CENTER -> {
                                    latestTap()
                                }
                            }
                        }
                    )
                }
                .pointerInput(totalWidth, totalHeight) {
                    val touchSlop = viewConfiguration.touchSlop

                    awaitPointerEventScope {
                        // The finger that started the gesture; a second finger never takes over.
                        var pointer: PointerId? = null
                        var startZone = GestureZone.CENTER
                        var axis: DragAxis? = null
                        var downPosition = Offset.Zero
                        var seekDelta = 0.0
                        var level = 0f
                        var reportedPercent = -1

                        // A restarted pointer loop (size change mid-drag) must not leave the HUD pinned.
                        try { while (true) {
                            val event = awaitPointerEvent()
                            val tracked = pointer
                            if (tracked == null) {
                                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                                pointer = down.id
                                startZone = classifyGestureZone(down.position.x, totalWidth)
                                downPosition = down.position
                                axis = null
                                seekDelta = 0.0
                                continue
                            }

                            val change = event.changes.firstOrNull { it.id == tracked }
                            if (change == null || !change.pressed) {
                                if (axis == DragAxis.HORIZONTAL && seekDelta != 0.0) latestSeekRelative(seekDelta)
                                hudHeld = false
                                pointer = null
                                axis = null
                                continue
                            }

                            // Keep taps and double taps alive until the drag passes the slop.
                            if (axis == null) {
                                val traveled = change.position - downPosition
                                if (traveled.getDistance() < touchSlop) continue
                                val picked = when (startZone) {
                                    GestureZone.CENTER ->
                                        if (abs(traveled.x) > abs(traveled.y)) DragAxis.HORIZONTAL else DragAxis.NONE
                                    else ->
                                        if (abs(traveled.y) > abs(traveled.x)) DragAxis.VERTICAL else DragAxis.NONE
                                }
                                axis = picked
                                if (picked == DragAxis.VERTICAL) {
                                    level = if (startZone == GestureZone.RIGHT) {
                                        latestVolume().coerceIn(0.0f, 1.0f)
                                    } else {
                                        latestBrightness().coerceIn(0.01f, 1.0f)
                                    }
                                    reportedPercent = (level * 100).toInt()
                                    hudLevel = level
                                    activeHud = if (startZone == GestureZone.RIGHT) HudType.VOLUME else HudType.BRIGHTNESS
                                    hudHeld = true
                                }
                                change.consume()
                                continue
                            }

                            val delta = change.position - change.previousPosition
                            when (axis) {
                                DragAxis.VERTICAL -> {
                                    val volume = startZone == GestureZone.RIGHT
                                    level = if (volume) {
                                        (level + calculateVolumeDelta(delta.y, totalHeight)).coerceIn(0.0f, 1.0f)
                                    } else {
                                        (level + calculateBrightnessDelta(delta.y, totalHeight)).coerceIn(0.01f, 1.0f)
                                    }
                                    // Window brightness and the stream volume only change per whole percent.
                                    val percent = (level * 100).toInt()
                                    if (percent != reportedPercent) {
                                        reportedPercent = percent
                                        hudLevel = level
                                        if (volume) latestVolumeChange(level) else latestBrightnessChange(level)
                                    }
                                }
                                DragAxis.HORIZONTAL -> {
                                    seekDelta += calculateSeekDeltaSeconds(delta.x, totalWidth)
                                    val sign = if (seekDelta >= 0) "+" else "-"
                                    val absVal = abs(seekDelta).toInt()
                                    seekDeltaText = "%s%02d:%02d".format(sign, absVal / 60, absVal % 60)
                                    activeHud = HudType.SEEK
                                    hudHeld = true
                                }
                                DragAxis.NONE, null -> Unit
                            }
                            change.consume()
                        } } finally { hudHeld = false }
                    }
                }
        ) {
            content()

            // Floating HUD, top center: same plate material as the player panel.
            AnimatedVisibility(
                visible = activeHud != HudType.NONE,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .padding(top = 32.dp)
            ) {
                Row(
                    modifier = Modifier
                        .width(260.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(DalbitTheme.colors.glassChip)
                        .border(1.dp, DalbitTheme.colors.glassBorder, RoundedCornerShape(22.dp))
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val valueStyle = TimecodeStyle.copy(fontSize = 12.sp)
                    when (activeHud) {
                        HudType.BRIGHTNESS -> {
                            HudIcon(R.drawable.ic_brightness, "밝기")
                            HudGauge(fraction = hudLevel)
                            Text(
                                text = "${(hudLevel * 100).toInt()}%",
                                color = DalbitTheme.colors.onGlassPrimary,
                                style = valueStyle,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.End,
                            )
                        }
                        HudType.VOLUME -> {
                            HudIcon(R.drawable.ic_volume_up, "볼륨")
                            HudGauge(fraction = hudLevel)
                            Text(
                                text = "${(hudLevel * 100).toInt()}%",
                                color = DalbitTheme.colors.onGlassPrimary,
                                style = valueStyle,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.End,
                            )
                        }
                        HudType.SEEK -> {
                            HudIcon(
                                if (seekDeltaText.startsWith("-")) R.drawable.ic_replay_10 else R.drawable.ic_forward_10,
                                "이동",
                            )
                            Text(
                                text = seekDeltaText,
                                color = DalbitTheme.colors.onGlassPrimary,
                                style = valueStyle,
                            )
                        }
                        HudType.NONE -> Unit
                    }
                }
            }
        }
    }
}

/** 20 dp glyph on the HUD plate; the icon never carries the accent color. */
@Composable
private fun HudIcon(@androidx.annotation.DrawableRes icon: Int, contentDescription: String) {
    Icon(
        painter = painterResource(icon),
        contentDescription = contentDescription,
        tint = DalbitTheme.colors.onGlassPrimary,
        modifier = Modifier.size(20.dp)
    )
}

/**
 * 150×4 dp gauge, plain 0–100 % white fill. Volume is the system stream volume, so it tops out at
 * 100 %; the 100–200 % boost lives in the playback settings audio tab.
 */
@Composable
private fun HudGauge(fraction: Float) {
    Box(
        modifier = Modifier
            .width(150.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(DalbitTheme.colors.scrubberTrack)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(DalbitTheme.colors.onGlassPrimary)
        )
    }
}
