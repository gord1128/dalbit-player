package app.vela.player.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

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
    }
}
