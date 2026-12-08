package app.dalbit.player.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun PrecisionScrubber(
    positionSeconds: Double,
    durationSeconds: Double,
    bufferPercent: Float = 0f,
    onSeek: (Double) -> Unit,
    onDragging: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }
    var hoverProgress by remember { mutableStateOf<Float?>(null) }
    // Bubble width for edge clamping; the initial guess only covers the first frame.
    var previewWidth by remember { mutableStateOf(56.dp) }

    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 6.dp else 3.dp,
        label = "trackHeight"
    )

    val validDuration = if (durationSeconds > 0.0) durationSeconds else 1.0
    val currentProgress = if (isDragging) dragProgress else (positionSeconds / validDuration).toFloat().coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .pointerInput(validDuration) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Move -> {
                                val pos = event.changes
                                    .firstOrNull { it.type == PointerType.Mouse }
                                    ?.position?.x
                                if (pos != null && size.width > 0) {
                                    hoverProgress = (pos / size.width).coerceIn(0f, 1f)
                                }
                            }
                            PointerEventType.Exit -> {
                                hoverProgress = null
                            }
                        }
                    }
                }
            }
            .pointerInput(validDuration) {
                detectTapGestures { offset ->
                    val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                    onSeek(fraction * validDuration)
                }
            }
            .pointerInput(validDuration) {
                detectDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        onDragging(true)
                        dragProgress = (offset.x / size.width).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        isDragging = false
                        onDragging(false)
                        onSeek(dragProgress * validDuration)
                    },
                    onDragCancel = {
                        isDragging = false
                        onDragging(false)
                    },
                    onDrag = { change, _ ->
                        dragProgress = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val width = maxWidth

        // Background track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0x33FFFFFF))
        )

        // Buffer cache gauge
        if (bufferPercent > 0f) {
            Box(
                modifier = Modifier
                    .width(width * bufferPercent.coerceIn(0f, 1f))
                    .height(trackHeight)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0x4DFFFFFF))
            )
        }

        // Active playback progress
        Box(
            modifier = Modifier
                .width(width * currentProgress)
                .height(trackHeight)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White)
        )

        // Scrubber thumb on drag
        if (isDragging) {
            Box(
                modifier = Modifier
                    .offset(x = (width * currentProgress) - 6.dp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }

        // Hover or Drag preview tooltip bubble
        val previewFraction = if (isDragging) dragProgress else hoverProgress
        if (previewFraction != null) {
            val previewSecs = previewFraction * validDuration
            val density = LocalDensity.current
            Box(
                modifier = Modifier
                    .onSizeChanged { previewWidth = with(density) { it.width.toDp() } }
                    .offset(
                        x = ((width * previewFraction) - previewWidth / 2)
                            .coerceIn(0.dp, (width - previewWidth).coerceAtLeast(0.dp)),
                        y = (-26).dp,
                    )
                    .background(Color(0xCC16161A), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = IinaOscCapsule.formatTime(previewSecs),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
