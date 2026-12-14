package app.dalbit.player.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dalbit.player.playback.MediaChapter
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.LocalReduceMotion
import app.dalbit.player.ui.theme.TimecodeStyle

/** Returns the trimmed non-blank title of the chapter active at [positionSeconds], or null. */
internal fun chapterTitleAt(chapters: List<MediaChapter>, positionSeconds: Double): String? {
    if (chapters.isEmpty() || !positionSeconds.isFinite()) return null
    val active = chapters.lastOrNull { it.startSeconds <= positionSeconds + 0.05 } ?: return null
    return active.title.trim().takeIf { it.isNotEmpty() }
}

/**
 * Timeline scrubber for the player panel: a 4 dp track, a white played span, a chapter tick per
 * boundary in [chapters] (or [chapterStarts]), and a 2×14 dp playhead (widened while dragging).
 */
@Composable
fun PrecisionScrubber(
    positionSeconds: Double,
    durationSeconds: Double,
    bufferPercent: Float = 0f,
    chapterStarts: List<Double> = emptyList(),
    onSeek: (Double) -> Unit,
    onDragging: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    chapters: List<MediaChapter> = emptyList(),
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }
    var hoverProgress by remember { mutableStateOf<Float?>(null) }
    var dragSessionId by remember { mutableIntStateOf(0) }
    // Bubble width for edge clamping; the initial guess only covers the first frame.
    var previewWidth by remember { mutableStateOf(56.dp) }

    val safePosition = if (positionSeconds.isFinite()) positionSeconds else 0.0
    val safeDuration = if (durationSeconds.isFinite() && durationSeconds > 0.0) durationSeconds else 0.0
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnDragging by rememberUpdatedState(onDragging)
    val currentSafeDuration by rememberUpdatedState(safeDuration)

    fun endDrag(session: Int): Boolean {
        if (isDragging && dragSessionId == session) {
            isDragging = false
            currentOnDragging(false)
            return true
        }
        return false
    }

    DisposableEffect(safeDuration) {
        onDispose {
            if (isDragging) {
                isDragging = false
                currentOnDragging(false)
            }
        }
    }

    val reduceMotion = LocalReduceMotion.current
    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 6.dp else 4.dp,
        animationSpec = if (reduceMotion) snap() else tween(120),
        label = "trackHeight"
    )
    val thumbSize by animateDpAsState(
        targetValue = if (isDragging) 14.dp else 10.dp,
        animationSpec = if (reduceMotion) snap() else tween(120),
        label = "thumbSize"
    )

    val currentProgress = if (isDragging) {
        dragProgress
    } else if (safeDuration > 0.0) {
        (safePosition / safeDuration).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val clampedPosition = if (safeDuration > 0.0) {
        (currentProgress * safeDuration).coerceIn(0.0, safeDuration)
    } else {
        0.0
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "재생 위치"
                stateDescription = if (safeDuration > 0.0) {
                    "${ControlCapsule.formatTime(clampedPosition)} / ${ControlCapsule.formatTime(safeDuration)}"
                } else {
                    ControlCapsule.formatTime(clampedPosition)
                }
                progressBarRangeInfo = if (safeDuration > 0.0) {
                    ProgressBarRangeInfo(
                        current = clampedPosition.toFloat(),
                        range = 0f..safeDuration.toFloat(),
                    )
                } else {
                    ProgressBarRangeInfo(current = 0f, range = 0f..0f)
                }
                setProgress { targetValue ->
                    if (currentSafeDuration <= 0.0 || !targetValue.isFinite()) {
                        false
                    } else {
                        val clamped = targetValue.toDouble().coerceIn(0.0, currentSafeDuration)
                        currentOnSeek(clamped)
                        true
                    }
                }
            }
            .pointerInput(Unit) {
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
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (size.width > 0 && currentSafeDuration > 0.0) {
                        val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                        currentOnSeek(fraction * currentSafeDuration)
                    }
                }
            }
            .pointerInput(safeDuration) {
                var activeSession = 0
                try {
                    detectDragGestures(
                        onDragStart = { offset ->
                            if (currentSafeDuration <= 0.0 || size.width <= 0) return@detectDragGestures
                            val session = ++dragSessionId
                            activeSession = session
                            isDragging = true
                            currentOnDragging(true)
                            dragProgress = (offset.x / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            val session = activeSession
                            activeSession = 0
                            if (session != 0 && endDrag(session) && currentSafeDuration > 0.0) {
                                currentOnSeek(dragProgress * currentSafeDuration)
                            }
                        },
                        onDragCancel = {
                            val session = activeSession
                            activeSession = 0
                            if (session != 0) {
                                endDrag(session)
                            }
                        },
                        onDrag = { change, _ ->
                            if (activeSession != 0 && size.width > 0) {
                                dragProgress = (change.position.x / size.width).coerceIn(0f, 1f)
                            }
                        }
                    )
                } finally {
                    if (activeSession != 0) {
                        val session = activeSession
                        activeSession = 0
                        endDrag(session)
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val width = maxWidth

        // Background track, fully rounded at both ends.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                .background(DalbitTheme.colors.scrubberTrack)
        )

        // Buffer cache gauge
        if (bufferPercent > 0f) {
            Box(
                modifier = Modifier
                    .width(width * bufferPercent.coerceIn(0f, 1f))
                    .height(trackHeight)
                    .clip(CircleShape)
                    .background(DalbitTheme.colors.scrubberBuffer)
            )
        }

        // Played span in moonlight ivory, matching the library progress bars.
        Box(
            modifier = Modifier
                .width(width * currentProgress)
                .height(trackHeight)
                .clip(CircleShape)
                .background(DalbitTheme.colors.videoProgressActive)
        )

        // A chapter boundary is a 2×10 dp tick above the track.
        val tickPositions = remember(chapters, chapterStarts) {
            if (chapters.isNotEmpty()) chapters.map { it.startSeconds } else chapterStarts
        }
        if (safeDuration > 0.0) {
            tickPositions.forEach { start ->
                val fraction = (start / safeDuration).toFloat()
                if (fraction > 0f && fraction < 1f) {
                    Box(
                        modifier = Modifier
                            .offset(x = width * fraction - 1.dp)
                            .width(2.dp)
                            .height(10.dp)
                            .background(DalbitTheme.colors.scrubberMarker)
                    )
                }
            }
        }

        // Playhead: a 10 dp round white thumb that grows to 14 dp while dragging.
        Box(
            modifier = Modifier
                .offset(x = width * currentProgress - thumbSize / 2)
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.White)
        )

        // Hover or Drag preview tooltip bubble
        val previewFraction = if (isDragging) dragProgress else hoverProgress
        if (previewFraction != null && safeDuration > 0.0) {
            val previewSecs = previewFraction * safeDuration
            val chapterTitle = chapterTitleAt(chapters, previewSecs)
            val bubbleText = if (chapterTitle != null) {
                "${ControlCapsule.formatTime(previewSecs)} · $chapterTitle"
            } else {
                ControlCapsule.formatTime(previewSecs)
            }
            val density = LocalDensity.current
            Box(
                modifier = Modifier
                    .onSizeChanged { previewWidth = with(density) { it.width.toDp() } }
                    .offset(
                        x = ((width * previewFraction) - previewWidth / 2)
                            .coerceIn(0.dp, (width - previewWidth).coerceAtLeast(0.dp)),
                        y = (-28).dp,
                    )
                    .widthIn(max = 260.dp)
                    .background(DalbitTheme.colors.glassCapsule, MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = bubbleText,
                    color = DalbitTheme.colors.onGlassPrimary,
                    style = TimecodeStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
