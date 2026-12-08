package app.dalbit.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dalbit.player.playback.PlaybackTimeline
import app.dalbit.player.playback.VideoFit

object IinaOscCapsule {
    /**
     * mpv sub-pos (100 = unchanged) that lifts bottom subtitles above the visible controls.
     * Unlike sub-margin-y, sub-pos also moves styled ASS subtitles.
     */
    fun calculateSubtitlePosition(
        visible: Boolean,
        controlsOuterHeightPx: Int = 0,
        viewportHeightPx: Int = 0,
        clearancePx: Int = 0
    ): Int {
        if (!visible) return 100
        if (controlsOuterHeightPx <= 0 || viewportHeightPx <= 0) return 89
        val liftPercent = kotlin.math.ceil(100.0 * (controlsOuterHeightPx + clearancePx) / viewportHeightPx).toInt()
        return (100 - liftPercent).coerceIn(0, 100)
    }

    fun formatTime(seconds: Double): String {
        if (!seconds.isFinite() || seconds < 0) return "00:00"
        val totalSecs = seconds.toLong()
        val hours = totalSecs / 3600
        val mins = (totalSecs % 3600) / 60
        val secs = totalSecs % 60
        return if (hours > 0) {
            String.format("%02d:%02d:%02d", hours, mins, secs)
        } else {
            String.format("%02d:%02d", mins, secs)
        }
    }
}

@Composable
fun IinaOscCapsule(
    playing: Boolean,
    timeline: PlaybackTimeline,
    onTogglePlay: () -> Unit,
    onSeekTo: (Double) -> Unit,
    onSeekRelative: (Double) -> Unit,
    onDragging: (Boolean) -> Unit,
    fitLabel: String = VideoFit.Fit.label,
    onCycleFit: () -> Unit = {},
    subtitlesEnabled: Boolean = true,
    onToggleSubtitles: () -> Unit = {},
    onOpenInspector: () -> Unit = {},
    hasPrevious: Boolean = false,
    hasNext: Boolean = false,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val capsuleShape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .widthIn(max = 580.dp)
            .fillMaxWidth()
            .shadow(elevation = 16.dp, shape = capsuleShape)
            .clip(capsuleShape)
            .background(Color(0xCC16161A))
            .border(width = 1.dp, color = Color(0x24FFFFFF), shape = capsuleShape)
            // Keep taps on the capsule from reaching the gesture overlay behind it.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Tier 1: Main Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left: Aspect ratio & Subtitles
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0x26FFFFFF))
                            .clickable(onClick = onCycleFit)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = fitLabel,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (subtitlesEnabled) Color(0x4DFFFFFF) else Color(0x1AFFFFFF))
                            .clickable(onClick = onToggleSubtitles)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "CC",
                            color = if (subtitlesEnabled) Color.White else Color.Gray,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Center: Previous episode, rewind 10s, 44dp White Play button, forward 10s, next episode
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EpisodeButton(label = "⏮", enabled = hasPrevious, onClick = onPrevious)

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { onSeekRelative(-10.0) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("◀ 10", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    // 44dp High-Contrast White Play/Pause Circle
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(4.dp, CircleShape)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable(onClick = onTogglePlay),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (playing) "❚❚" else "▶",
                            color = Color(0xFF16161A),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { onSeekRelative(10.0) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("10 ▶", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    EpisodeButton(label = "⏭", enabled = hasNext, onClick = onNext)
                }

                // Right: Inspector toggle button
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x26FFFFFF))
                        .clickable(onClick = onOpenInspector)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "☰",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Tier 2: Timeline, Scrubber & Remaining time
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = IinaOscCapsule.formatTime(timeline.positionSeconds),
                    color = Color(0xCCFFFFFF),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.widthIn(min = 40.dp)
                )

                val dur = timeline.durationSeconds ?: 0.0
                PrecisionScrubber(
                    positionSeconds = timeline.positionSeconds,
                    durationSeconds = dur,
                    bufferPercent = 0f,
                    onSeek = onSeekTo,
                    onDragging = onDragging,
                    modifier = Modifier.weight(1f)
                )

                val remaining = if (dur > 0.0) -(dur - timeline.positionSeconds).coerceAtLeast(0.0) else 0.0
                val remainingStr = if (dur > 0.0) "-${IinaOscCapsule.formatTime(-remaining)}" else "--:--"
                Text(
                    text = remainingStr,
                    color = Color(0x99FFFFFF),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.widthIn(min = 45.dp)
                )
            }
        }
    }
}

/** Previous/next episode; dimmed and inert when there is no neighbour. */
@Composable
private fun EpisodeButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (enabled) Color.White else Color(0x3DFFFFFF),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
