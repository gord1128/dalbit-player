package app.dalbit.player.ui.gestures

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

            // Centered Glass HUD
            AnimatedVisibility(
                visible = activeHud != HudType.NONE,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Box(
                    modifier = Modifier
                        .background(Color(0xCC16161A), RoundedCornerShape(16.dp))
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                ) {
                    when (activeHud) {
                        HudType.BRIGHTNESS -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("☀", color = Color.White, fontSize = 20.sp)
                                Text(
                                    text = "${(localBrightness * 100).toInt()}%",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                        HudType.VOLUME -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("🔊", color = Color.White, fontSize = 20.sp)
                                Text(
                                    text = "${(localVolume * 100).toInt()}%",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                        HudType.SEEK -> {
                            Text(
                                text = seekDeltaText,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        HudType.NONE -> Unit
                    }
                }
            }
        }
    }
}
