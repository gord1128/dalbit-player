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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerInputChange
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

    // The pointer loops below outlive recompositions; they must call the latest callbacks
    // (e.g. seeks computed from the current position) and read the latest levels.
    val latestTap by rememberUpdatedState(onSingleTap)
    val latestDoubleTapSeek by rememberUpdatedState(onDoubleTapSeek)
    val latestSeekRelative by rememberUpdatedState(onSeekRelative)
    val latestBrightnessChange by rememberUpdatedState(onBrightnessChange)
    val latestVolumeChange by rememberUpdatedState(onVolumeChange)
    val latestBrightness by rememberUpdatedState(currentBrightness)
    val latestVolume by rememberUpdatedState(currentVolume)

    var localBrightness by remember { mutableFloatStateOf(currentBrightness()) }
    var localVolume by remember { mutableFloatStateOf(currentVolume()) }
    var accumulatedSeekDelta by remember { mutableDoubleStateOf(0.0) }

    LaunchedEffect(activeHud, hudDismissJob) {
        if (activeHud != HudType.NONE) {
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
                    var startZone: GestureZone? = null
                    var axis: DragAxis? = null
                    var downPosition = Offset.Zero

                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: continue

                            if (startZone == null) {
                                if (!change.pressed) continue
                                startZone = classifyGestureZone(change.position.x, totalWidth)
                                downPosition = change.position
                                axis = null
                                accumulatedSeekDelta = 0.0
                                continue
                            }

                            if (!change.pressed) {
                                if (axis == DragAxis.HORIZONTAL && accumulatedSeekDelta != 0.0) {
                                    latestSeekRelative(accumulatedSeekDelta)
                                }
                                startZone = null
                                axis = null
                                continue
                            }

                            // Keep taps and double taps alive until the drag passes the slop.
                            if (axis == null) {
                                val traveled = change.position - downPosition
                                if (traveled.getDistance() < touchSlop) continue
                                axis = when (startZone) {
                                    GestureZone.CENTER ->
                                        if (abs(traveled.x) > abs(traveled.y)) DragAxis.HORIZONTAL else DragAxis.NONE
                                    else ->
                                        if (abs(traveled.y) > abs(traveled.x)) DragAxis.VERTICAL else DragAxis.NONE
                                }
                                if (axis == DragAxis.VERTICAL && startZone == GestureZone.RIGHT) {
                                    localVolume = latestVolume().coerceIn(0.0f, 1.0f)
                                }
                                if (axis == DragAxis.VERTICAL && startZone == GestureZone.LEFT) {
                                    localBrightness = latestBrightness().coerceIn(0.01f, 1.0f)
                                }
                                change.consume()
                                continue
                            }

                            val delta = change.position - change.previousPosition
                            when (axis) {
                                DragAxis.VERTICAL -> when (startZone) {
                                    GestureZone.LEFT -> {
                                        val deltaB = calculateBrightnessDelta(delta.y, totalHeight)
                                        localBrightness = (localBrightness + deltaB).coerceIn(0.01f, 1.0f)
                                        latestBrightnessChange(localBrightness)
                                        activeHud = HudType.BRIGHTNESS
                                        hudDismissJob++
                                    }
                                    GestureZone.RIGHT -> {
                                        val deltaV = calculateVolumeDelta(delta.y, totalHeight)
                                        localVolume = (localVolume + deltaV).coerceIn(0.0f, 1.0f)
                                        latestVolumeChange(localVolume)
                                        activeHud = HudType.VOLUME
                                        hudDismissJob++
                                    }
                                    else -> Unit
                                }
                                DragAxis.HORIZONTAL -> {
                                    val deltaS = calculateSeekDeltaSeconds(delta.x, totalWidth)
                                    accumulatedSeekDelta += deltaS
                                    val sign = if (accumulatedSeekDelta >= 0) "+" else "-"
                                    val absVal = abs(accumulatedSeekDelta).toInt()
                                    val min = absVal / 60
                                    val sec = absVal % 60
                                    seekDeltaText = "%s%02d:%02d".format(sign, min, sec)
                                    activeHud = HudType.SEEK
                                    hudDismissJob++
                                }
                                DragAxis.NONE, null -> Unit
                            }
                            change.consume()
                        }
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
                            HudGauge(fraction = localBrightness, volume = false)
                            Text(
                                text = "${(localBrightness * 100).toInt()}%",
                                color = DalbitTheme.colors.onGlassPrimary,
                                style = valueStyle,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.End,
                            )
                        }
                        HudType.VOLUME -> {
                            HudIcon(R.drawable.ic_volume_up, "볼륨")
                            HudGauge(fraction = localVolume, volume = true)
                            Text(
                                text = "${(localVolume * 100).toInt()}%",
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
 * 150×4 dp gauge. Volume shows a 0–150 % range so the 100 % tick stays visible; the part above
 * 100 % is the accent color. Brightness is a plain 0–100 % white fill.
 */
@Composable
private fun HudGauge(fraction: Float, volume: Boolean) {
    val scale = if (volume) 1.5f else 1f
    Box(
        modifier = Modifier.width(150.dp).height(10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(DalbitTheme.colors.scrubberTrack)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth((fraction.coerceIn(0f, 1f) / scale))
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(DalbitTheme.colors.onGlassPrimary)
        )
        if (volume && fraction > 1f) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(4.dp)) {
                val width = maxWidth
                Box(
                    modifier = Modifier
                        .offset(x = width / scale)
                        .width(width * ((fraction.coerceIn(1f, scale) - 1f) / scale))
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
        if (volume) {
            Box(
                modifier = Modifier
                    .offset(x = 150.dp / scale - 0.5.dp)
                    .width(1.dp)
                    .height(10.dp)
                    .background(DalbitTheme.colors.scrubberMarker)
            )
        }
    }
}
