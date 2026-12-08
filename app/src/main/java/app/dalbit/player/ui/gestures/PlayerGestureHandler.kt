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

@Composable
fun PlayerGestureOverlay(
    onSingleTap: () -> Unit,
    onDoubleTapSeek: (Double) -> Unit,
    onSeekRelative: (Double) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    currentBrightness: Float,
    currentVolume: Float,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {}
) {
    var activeHud by remember { mutableStateOf(HudType.NONE) }
    var seekDeltaText by remember { mutableStateOf("") }
    var hudDismissJob by remember { mutableIntStateOf(0) }

    var localBrightness by remember(currentBrightness) { mutableFloatStateOf(currentBrightness) }
    var localVolume by remember(currentVolume) { mutableFloatStateOf(currentVolume) }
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
                        onTap = { onSingleTap() },
                        onDoubleTap = { offset ->
                            val zone = classifyGestureZone(offset.x, totalWidth)
                            when (zone) {
                                GestureZone.LEFT -> {
                                    onDoubleTapSeek(-10.0)
                                    seekDeltaText = "-10초"
                                    activeHud = HudType.SEEK
                                    hudDismissJob++
                                }
                                GestureZone.RIGHT -> {
                                    onDoubleTapSeek(10.0)
                                    seekDeltaText = "+10초"
                                    activeHud = HudType.SEEK
                                    hudDismissJob++
                                }
                                GestureZone.CENTER -> {
                                    onSingleTap()
                                }
                            }
                        }
                    )
                }
                .pointerInput(totalWidth, totalHeight) {
                    var startZone: GestureZone? = null
                    var isDragging = false

                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: continue

                            if (change.pressed && !isDragging) {
                                startZone = classifyGestureZone(change.position.x, totalWidth)
                                isDragging = true
                                accumulatedSeekDelta = 0.0
                            } else if (change.pressed && isDragging) {
                                val delta = change.position - change.previousPosition
                                when (startZone) {
                                    GestureZone.LEFT -> {
                                        val deltaB = calculateBrightnessDelta(delta.y, totalHeight)
                                        localBrightness = (localBrightness + deltaB).coerceIn(0.01f, 1.0f)
                                        onBrightnessChange(localBrightness)
                                        activeHud = HudType.BRIGHTNESS
                                        hudDismissJob++
                                        change.consume()
                                    }
                                    GestureZone.RIGHT -> {
                                        val deltaV = calculateVolumeDelta(delta.y, totalHeight)
                                        localVolume = (localVolume + deltaV).coerceIn(0.0f, 1.0f)
                                        onVolumeChange(localVolume)
                                        activeHud = HudType.VOLUME
                                        hudDismissJob++
                                        change.consume()
                                    }
                                    GestureZone.CENTER -> {
                                        if (abs(delta.x) > abs(delta.y)) {
                                            val deltaS = calculateSeekDeltaSeconds(delta.x, totalWidth)
                                            accumulatedSeekDelta += deltaS
                                            val sign = if (accumulatedSeekDelta >= 0) "+" else "-"
                                            val absVal = abs(accumulatedSeekDelta).toInt()
                                            val min = absVal / 60
                                            val sec = absVal % 60
                                            seekDeltaText = "%s%02d:%02d".format(sign, min, sec)
                                            activeHud = HudType.SEEK
                                            hudDismissJob++
                                            change.consume()
                                        }
                                    }
                                    null -> Unit
                                }
                            } else if (!change.pressed && isDragging) {
                                if (startZone == GestureZone.CENTER && accumulatedSeekDelta != 0.0) {
                                    onSeekRelative(accumulatedSeekDelta)
                                }
                                isDragging = false
                                startZone = null
                            }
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
