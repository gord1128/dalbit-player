package app.dalbit.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.dalbit.player.R
import app.dalbit.player.playback.PlaybackTimeline
import app.dalbit.player.playback.VideoFit
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.TimecodeStyle

object ControlCapsule {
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

private val CapsuleShape = RoundedCornerShape(16.dp)

/**
 * The floating playback panel: one row of transport plus the auxiliary buttons, and a timeline
 * row. Below 480 dp the auxiliary buttons drop to their own row so the five transport targets fit.
 */
@Composable
fun ControlCapsule(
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
    onLock: () -> Unit = {},
    /** Chapter boundaries for the scrubber ticks; empty when the engine reports no chapters. */
    chapterStarts: List<Double> = emptyList(),
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .shadow(elevation = 12.dp, shape = CapsuleShape)
            .clip(CapsuleShape)
            .background(DalbitTheme.colors.glassCapsule)
            .border(width = 1.dp, color = DalbitTheme.colors.glassBorder, shape = CapsuleShape)
            // Keep taps on the capsule from reaching the gesture overlay behind it.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        // 492 dp is the width at which two 48 dp auxiliary buttons still fit beside the 276 dp
        // transport group; anything narrower drops them to their own row.
        val narrow = maxWidth < 492.dp
        Column(modifier = Modifier.fillMaxWidth()) {
            // Row 1: auxiliary · transport · auxiliary.
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!narrow) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start
                    ) {
                        SubtitlesButton(enabled = subtitlesEnabled, onClick = onToggleSubtitles)
                        FitButton(fitLabel = fitLabel, onClick = onCycleFit)
                    }
                }

                Row(
                    modifier = if (narrow) Modifier.fillMaxWidth() else Modifier,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    EpisodeButton(
                        icon = painterResource(R.drawable.ic_skip_previous),
                        contentDescription = "이전 화",
                        enabled = hasPrevious,
                        onClick = onPrevious,
                    )
                    Spacer(Modifier.width(14.dp))
                    SeekStep(
                        icon = painterResource(R.drawable.ic_replay_10),
                        contentDescription = "10초 뒤로",
                        onClick = { onSeekRelative(-10.0) },
                    )
                    PlayButton(playing = playing, onClick = onTogglePlay)
                    SeekStep(
                        icon = painterResource(R.drawable.ic_forward_10),
                        contentDescription = "10초 앞으로",
                        onClick = { onSeekRelative(10.0) },
                    )
                    Spacer(Modifier.width(14.dp))
                    EpisodeButton(
                        icon = painterResource(R.drawable.ic_skip_next),
                        contentDescription = "다음 화",
                        enabled = hasNext,
                        onClick = onNext,
                    )
                }

                if (!narrow) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconAction(
                            icon = painterResource(R.drawable.ic_lock),
                            contentDescription = "화면 잠금",
                            onClick = onLock,
                        )
                        IconAction(
                            icon = painterResource(R.drawable.ic_tune),
                            contentDescription = "재생 설정",
                            onClick = onOpenInspector,
                        )
                    }
                }
            }

            if (narrow) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SubtitlesButton(enabled = subtitlesEnabled, onClick = onToggleSubtitles)
                    FitButton(fitLabel = fitLabel, onClick = onCycleFit)
                    Spacer(Modifier.weight(1f))
                    IconAction(
                        icon = painterResource(R.drawable.ic_lock),
                        contentDescription = "화면 잠금",
                        onClick = onLock,
                    )
                    IconAction(
                        icon = painterResource(R.drawable.ic_tune),
                        contentDescription = "재생 설정",
                        onClick = onOpenInspector,
                    )
                }
            }

            // Row 2: elapsed — track — remaining. 48 dp so the scrubber keeps its full touch height.
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = ControlCapsule.formatTime(timeline.positionSeconds),
                    color = DalbitTheme.colors.onGlassSecondary,
                    style = TimecodeStyle,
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
                    chapterStarts = chapterStarts,
                    onSeek = onSeekTo,
                    onDragging = onDragging,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = if (dur > 0.0) "-${ControlCapsule.formatTime(dur - timeline.positionSeconds)}" else "--:--",
                    color = DalbitTheme.colors.onGlassSecondary,
                    style = TimecodeStyle,
                    modifier = Modifier.widthIn(min = 45.dp)
                )
            }
        }
    }
}

/** 56 dp touch target around the filled 40 dp pause/play glyph. */
@Composable
private fun PlayButton(playing: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
            contentDescription = if (playing) "일시정지" else "재생",
            tint = DalbitTheme.colors.onGlassPrimary,
            modifier = Modifier.size(40.dp),
        )
    }
}

/** Previous/next episode; dimmed and inert when there is no neighbour. */
@Composable
private fun EpisodeButton(
    icon: Painter,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = icon,
            contentDescription = contentDescription,
            tint = if (enabled) DalbitTheme.colors.onGlassPrimary else DalbitTheme.colors.onGlassDisabled,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** 48 dp touch target for the ±10 s vector icons on either side of the play button. */
@Composable
private fun SeekStep(icon: Painter, contentDescription: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = icon,
            contentDescription = contentDescription,
            tint = DalbitTheme.colors.onGlassPrimary,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Subtitles toggle; a 4 dp dot under the icon marks the enabled state. */
@Composable
private fun SubtitlesButton(enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_closed_caption),
                contentDescription = if (enabled) "자막 끄기" else "자막 켜기",
                tint = DalbitTheme.colors.onGlassPrimary,
                modifier = Modifier.size(24.dp),
            )
            // The dot marks "subtitles on"; the empty slot keeps the icon from shifting when off.
            if (enabled) {
                Box(Modifier.size(4.dp).clip(CircleShape).background(DalbitTheme.colors.onGlassPrimary))
            } else {
                Spacer(Modifier.size(4.dp))
            }
        }
    }
}

/** Cycles the screen-fit mode; the icon carries no text label. */
@Composable
private fun FitButton(fitLabel: String, onClick: () -> Unit) {
    IconAction(
        icon = painterResource(R.drawable.ic_fit_screen),
        contentDescription = "화면 맞춤 · $fitLabel",
        onClick = onClick,
    )
}

/** 48 dp touch target for a single glass icon action (lock, fit, inspector). */
@Composable
private fun IconAction(icon: Painter, contentDescription: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = icon,
            contentDescription = contentDescription,
            tint = DalbitTheme.colors.onGlassPrimary,
            modifier = Modifier.size(24.dp),
        )
    }
}
