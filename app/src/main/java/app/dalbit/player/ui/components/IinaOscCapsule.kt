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
import androidx.compose.ui.unit.TextUnit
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
    onSkipForward: () -> Unit = {},
    onLock: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val capsuleShape = RoundedCornerShape(28.dp)

    BoxWithConstraints(
        modifier = modifier
            .widthIn(max = 580.dp)
            .fillMaxWidth()
            .shadow(elevation = 16.dp, shape = capsuleShape)
            .clip(capsuleShape)
            .background(Color(0xCC16161A))
            .border(width = 1.dp, color = Color(0x24FFFFFF), shape = capsuleShape)
            // Keep taps on the capsule from reaching the gesture overlay behind it.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        // Four chips and five transport buttons overflow a 360 dp window, so the extra chips get their own row.
        val narrow = maxWidth < 420.dp
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Tier 1: main controls; compact enough for a 360 dp portrait window.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: aspect ratio, subtitles, the fixed opening jump and the touch lock.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OscChip(label = fitLabel, onClick = onCycleFit)
                    OscChip(
                        label = "CC",
                        onClick = onToggleSubtitles,
                        background = if (subtitlesEnabled) Color(0x4DFFFFFF) else Color(0x1AFFFFFF),
                        textColor = if (subtitlesEnabled) Color.White else Color.Gray,
                        bold = true,
                    )
                    if (!narrow) {
                        OscChip(label = "+85초", onClick = onSkipForward)
                        OscChip(label = "잠금", onClick = onLock)
                    }
                }

                // Center: previous episode, rewind 10s, 40dp white play button, forward 10s, next episode
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                ) {
                    EpisodeButton(label = "⏮", enabled = hasPrevious, onClick = onPrevious)

                    SeekStep(label = "◀ 10", onClick = { onSeekRelative(-10.0) })

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .shadow(4.dp, CircleShape)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable(onClick = onTogglePlay),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (playing) "❚❚" else "▶",
                            color = Color(0xFF16161A),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Black
                        )
                    }

                    SeekStep(label = "10 ▶", onClick = { onSeekRelative(10.0) })

                    EpisodeButton(label = "⏭", enabled = hasNext, onClick = onNext)
                }

                // Right: Inspector toggle button
                OscChip(label = "☰", onClick = onOpenInspector, fontSize = 12.sp)
            }

            if (narrow) {
                // Secondary row above the timeline: the chips that did not fit beside the transport controls.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                ) {
                    OscChip(label = "+85초", onClick = onSkipForward)
                    OscChip(label = "잠금", onClick = onLock)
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
                val bufferPercent = if (dur > 0.0) {
                    ((timeline.bufferedSeconds ?: 0.0) / dur).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }
                PrecisionScrubber(
                    positionSeconds = timeline.positionSeconds,
                    durationSeconds = dur,
                    bufferPercent = bufferPercent,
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
            .size(24.dp)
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

/** Small rounded capsule button, kept tiny so four of them fit beside the transport row. */
@Composable
private fun OscChip(
    label: String,
    onClick: () -> Unit,
    background: Color = Color(0x26FFFFFF),
    textColor: Color = Color.White,
    bold: Boolean = false,
    fontSize: TextUnit = 10.sp,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = fontSize,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
        )
    }
}

/** Circular ±10 s jump used on either side of the play button. */
@Composable
private fun SeekStep(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .widthIn(min = 34.dp)
            .height(28.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
    }
}
