package app.dalbit.player.ui.gestures

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dalbit.player.R
import app.dalbit.player.playback.VideoTransform
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.TimecodeStyle
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

/** Zoom that keeps the fingers' span ratio; below 1.05× it snaps back to no zoom. */
fun calculatePinchScale(startScale: Float, startSpan: Float, span: Float, min: Float = 1f, max: Float = 4f): Float {
    if (startSpan <= 0f || span <= 0f || !startScale.isFinite()) return startScale
    val raw = startScale * (span / startSpan)
    return if (raw < 1.05f) min else raw.coerceIn(min, max)
}

/**
 * Pan that keeps the video point under the fingers in place while the scale goes from
 * [startScale] to [scale]. [anchor] is the pinch centroid in px from the screen center; pan and
 * [baseSize] are fractions of, and pixels at zoom 1.0 in, that axis of the video.
 */
fun anchoredPan(startPan: Float, anchor: Float, startScale: Float, scale: Float, baseSize: Float): Float {
    if (baseSize <= 0f || startScale <= 0f || scale <= 0f) return startPan
    return startPan + anchor * (1f / (scale * baseSize) - 1f / (startScale * baseSize))
}

/** Largest pan that still keeps the scaled video covering the screen along one axis. */
fun maxPan(videoSize: Float, screenSize: Float): Float =
    if (videoSize <= screenSize || videoSize <= 0f) 0f else (videoSize - screenSize) / (2f * videoSize)

fun clampPan(pan: Float, videoSize: Float, screenSize: Float): Float {
    val limit = maxPan(videoSize, screenSize)
    return pan.coerceIn(-limit, limit)
}

/** HUD chip text, e.g. `1.6×`. */
fun formatZoomLabel(scale: Float): String = String.format(Locale.US, "%.1f×", scale)

/** Netflix's Ctrl+Alt+Shift+D, or Shift+I as a one-hand alternative; plain I still opens the inspector. */
fun isStatsChord(key: Key, ctrlPressed: Boolean, altPressed: Boolean, shiftPressed: Boolean): Boolean =
    key == Key.D && ctrlPressed && altPressed && shiftPressed ||
        key == Key.I && shiftPressed && !ctrlPressed && !altPressed

fun handleKeyEvent(
    key: Key,
    onTogglePlayback: () -> Unit = {},
    onSeekRelative: (Double) -> Unit = {},
    onVolumeRelative: (Float) -> Unit = {},
    onToggleFullscreen: () -> Unit = {},
    onToggleInspector: () -> Unit = {},
    onToggleSubtitles: () -> Unit = {},
    onTogglePlaylist: () -> Unit = {},
    onClosePanels: () -> Unit = {},
    /** Shows or hides the video statistics overlay. */
    onToggleStats: () -> Unit = {},
    ctrlPressed: Boolean = false,
    altPressed: Boolean = false,
    shiftPressed: Boolean = false,
): Boolean {
    if (isStatsChord(key, ctrlPressed, altPressed, shiftPressed)) {
        onToggleStats()
        return true
    }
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
        Key.P -> {
            onTogglePlaylist()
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
private enum class DragAxis { NONE, VERTICAL, HORIZONTAL, PAN }

/** Gesture rate limit for mpv option writes; the last value of every gesture is always sent. */
private const val TRANSFORM_PUSH_INTERVAL_MS = 33L
internal const val THREE_FINGER_TAP_MS = 300L
private const val TAP_SUPPRESS_MS = 400L
private const val LONG_PRESS_SPEED_MS = 420L

/** Travel allowed for a three-finger tap, in touch slops. */
internal const val THREE_FINGER_TAP_TRAVEL_SLOP_FACTOR = 2f

/**
 * Whether a finished multi-touch gesture was a three-finger tap: it must have seen three fingers
 * down, last no longer than [THREE_FINGER_TAP_MS], and stay within
 * [THREE_FINGER_TAP_TRAVEL_SLOP_FACTOR]×[touchSlopPx] of travel.
 */
fun isThreeFingerTap(
    threeFingers: Boolean,
    elapsedMs: Long,
    travelPx: Float,
    touchSlopPx: Float,
): Boolean = threeFingers &&
    elapsedMs in 0..THREE_FINGER_TAP_MS &&
    travelPx <= touchSlopPx * THREE_FINGER_TAP_TRAVEL_SLOP_FACTOR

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
    /** Whether the player controls are on screen; the reset chip only shows while they are. */
    controlsVisible: Boolean = true,
    /** Pinch zoom and pan already applied to the video (1.0 = no zoom). */
    videoTransform: VideoTransform = VideoTransform(),
    /** On-screen video rect (px) at zoom 1.0; null keeps the pinch centered and the pan pinned. */
    videoArea: () -> Pair<Int, Int>? = { null },
    onVideoTransform: (scale: Float, panX: Float, panY: Float) -> Unit = { _, _, _ -> },
    onResetVideoTransform: () -> Unit = {},
    onThreeFingerTap: () -> Unit = {},
    speedBoostActive: Boolean = false,
    onSpeedBoostChange: (Boolean) -> Unit = {},
    content: @Composable BoxScope.() -> Unit = {}
) {
    val gestureScope = rememberCoroutineScope()
    var activeHud by remember { mutableStateOf(HudType.NONE) }
    var seekDeltaText by remember { mutableStateOf("") }
    var hudDismissJob by remember { mutableIntStateOf(0) }
    // True while a drag drives the HUD; the dismiss countdown starts when the finger lifts.
    var hudHeld by remember { mutableStateOf(false) }
    // Brightness or volume shown on the HUD, updated in whole-percent steps.
    var hudLevel by remember { mutableFloatStateOf(0f) }
    // Live pinch scale for the HUD chip; null when no pinch is in progress.
    var pinchHudScale by remember { mutableStateOf<Float?>(null) }
    // A three-finger tap must not also toggle the controls through the tap detector.
    var tapSuppressedUntil by remember { mutableLongStateOf(0L) }

    // The pointer loops below outlive recompositions; they must call the latest callbacks
    // (e.g. seeks computed from the current position) and read the latest levels.
    val latestTap by rememberUpdatedState(onSingleTap)
    val latestDoubleTapSeek by rememberUpdatedState(onDoubleTapSeek)
    val latestSeekRelative by rememberUpdatedState(onSeekRelative)
    val latestBrightnessChange by rememberUpdatedState(onBrightnessChange)
    val latestVolumeChange by rememberUpdatedState(onVolumeChange)
    val latestBrightness by rememberUpdatedState(currentBrightness)
    val latestVolume by rememberUpdatedState(currentVolume)
    val latestTransform by rememberUpdatedState(videoTransform)
    val latestVideoArea by rememberUpdatedState(videoArea)
    val latestTransformChange by rememberUpdatedState(onVideoTransform)
    val latestResetTransform by rememberUpdatedState(onResetVideoTransform)
    val latestThreeFingerTap by rememberUpdatedState(onThreeFingerTap)
    val latestSpeedBoostChange by rememberUpdatedState(onSpeedBoostChange)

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
                        onTap = {
                            if (System.nanoTime() / 1_000_000L >= tapSuppressedUntil) latestTap()
                        },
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
                        var single: PointerId? = null
                        var singleZone = GestureZone.CENTER
                        var axis: DragAxis? = null
                        var downPosition = Offset.Zero
                        var seekDelta = 0.0
                        var level = 0f
                        var startLevel = 0f
                        var reportedPercent = -1
                        var longPressJob: Job? = null
                        var speedBoosting = false

                        // Pan state while one finger drags the zoomed video (kept locally so the
                        // throttle never drops accumulated movement).
                        var panScale = 1f
                        var panNow = Offset.Zero
                        var panBaseWidth = 0f
                        var panBaseHeight = 0f

                        // One multi-touch gesture: from the first extra finger down to all fingers up.
                        var multiStartPositions: MutableMap<PointerId, Offset>? = null
                        var multiStartedAt = 0L
                        var multiTravel = 0f
                        var threeFingers = false

                        var pinching = false
                        var pinchStartSpan = 0f
                        var pinchStartScale = 1f
                        var pinchStartPan = Offset.Zero
                        var pinchBaseWidth = 0f
                        var pinchBaseHeight = 0f
                        var pinchScaleNow = 1f
                        var pinchPanNow = Offset.Zero
                        // True once this pinch has written at least one transform through.
                        var pinchApplied = false
                        var lastPushAt = 0L

                        fun now() = System.nanoTime() / 1_000_000L

                        fun endPinch() {
                            if (!pinching) return
                            pinching = false
                            pinchApplied = false
                            latestTransformChange(pinchScaleNow, pinchPanNow.x, pinchPanNow.y)
                            pinchHudScale = null
                        }

                        /**
                         * A third finger makes the gesture a three-finger gesture: drop the pinch and
                         * put back the transform it started from, so a tap never leaves zoom applied.
                         */
                        fun abortPinch() {
                            if (!pinching) return
                            pinching = false
                            pinchHudScale = null
                            if (pinchApplied) latestTransformChange(pinchStartScale, pinchStartPan.x, pinchStartPan.y)
                            pinchApplied = false
                        }

                        fun pushPinch(scale: Float, pan: Offset, force: Boolean) {
                            pinchScaleNow = scale
                            pinchPanNow = pan
                            val stamp = now()
                            if (!force && stamp - lastPushAt < TRANSFORM_PUSH_INTERVAL_MS) return
                            lastPushAt = stamp
                            // The HUD follows the same 30 Hz rhythm, so the chip does not thrash composition.
                            pinchHudScale = scale
                            pinchApplied = true
                            latestTransformChange(scale, pan.x, pan.y)
                        }

                        fun stopSpeedBoost(suppressTap: Boolean) {
                            longPressJob?.cancel()
                            longPressJob = null
                            if (speedBoosting) {
                                speedBoosting = false
                                if (suppressTap) tapSuppressedUntil = now() + TAP_SUPPRESS_MS
                                latestSpeedBoostChange(false)
                            }
                        }

                        /** A second finger cancels the one-finger drag without keeping its change. */
                        fun cancelSingle() {
                            stopSpeedBoost(suppressTap = true)
                            if (axis == DragAxis.VERTICAL) {
                                if (singleZone == GestureZone.RIGHT) latestVolumeChange(startLevel)
                                else latestBrightnessChange(startLevel)
                            }
                            single = null
                            axis = null
                            seekDelta = 0.0
                            hudHeld = false
                            activeHud = HudType.NONE
                        }

                        fun startMulti(pressed: List<PointerInputChange>) {
                            // A pan already applied must not jump back when the pinch takes over.
                            val panning = axis == DragAxis.PAN
                            if (panning) latestTransformChange(panScale, panNow.x, panNow.y)
                            cancelSingle()
                            multiStartPositions = pressed.associate { it.id to it.position }.toMutableMap()
                            multiStartedAt = now()
                            multiTravel = 0f
                            threeFingers = pressed.size >= 3
                            if (threeFingers) tapSuppressedUntil = multiStartedAt + TAP_SUPPRESS_MS
                            if (pressed.size == 2) {
                                val transform = latestTransform
                                val area = latestVideoArea()
                                pinchStartScale = if (panning) panScale else transform.scale
                                pinchStartPan = if (panning) panNow else Offset(transform.panX, transform.panY)
                                pinchStartSpan = (pressed[1].position - pressed[0].position).getDistance()
                                pinchBaseWidth = (area?.first ?: 0).toFloat()
                                pinchBaseHeight = (area?.second ?: 0).toFloat()
                                pinching = pinchStartSpan > 0f
                                pinchApplied = false
                                lastPushAt = 0L
                                pinchScaleNow = pinchStartScale
                                pinchPanNow = pinchStartPan
                            }
                        }

                        fun updatePinch(pressed: List<PointerInputChange>) {
                            val span = (pressed[1].position - pressed[0].position).getDistance()
                            val anchor = (pressed[0].position + pressed[1].position) / 2f -
                                Offset(totalWidth / 2f, totalHeight / 2f)
                            val scale = calculatePinchScale(pinchStartScale, pinchStartSpan, span)
                            val pan = if (scale <= 1f || pinchBaseWidth <= 0f || pinchBaseHeight <= 0f) {
                                Offset.Zero
                            } else {
                                Offset(
                                    clampPan(
                                        anchoredPan(pinchStartPan.x, anchor.x, pinchStartScale, scale, pinchBaseWidth),
                                        scale * pinchBaseWidth,
                                        totalWidth,
                                    ),
                                    clampPan(
                                        anchoredPan(pinchStartPan.y, anchor.y, pinchStartScale, scale, pinchBaseHeight),
                                        scale * pinchBaseHeight,
                                        totalHeight,
                                    ),
                                )
                            }
                            pushPinch(scale, pan, force = false)
                        }

                        // A restarted pointer loop (size change mid-drag) must not leave the HUD pinned.
                        try { while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }

                            val starts = multiStartPositions
                            if (starts != null) {
                                event.changes.forEach { change ->
                                    val start = starts[change.id]
                                    if (start == null) {
                                        // A finger that joined after the gesture began still counts for the tap test.
                                        if (change.pressed && !change.previousPressed) {
                                            starts[change.id] = change.position
                                        }
                                        return@forEach
                                    }
                                    multiTravel = maxOf(multiTravel, (change.position - start).getDistance())
                                }
                            }

                            if (pressed.isEmpty()) {
                                stopSpeedBoost(suppressTap = true)
                                if (pinching) endPinch()
                                if (axis == DragAxis.PAN) latestTransformChange(panScale, panNow.x, panNow.y)
                                if (axis == DragAxis.HORIZONTAL && seekDelta != 0.0) latestSeekRelative(seekDelta)
                                if (starts != null &&
                                    isThreeFingerTap(threeFingers, now() - multiStartedAt, multiTravel, touchSlop)
                                ) {
                                    latestThreeFingerTap()
                                }
                                multiStartPositions = null
                                threeFingers = false
                                single = null
                                axis = null
                                hudHeld = false
                                continue
                            }

                            if (starts != null) {
                                if (pressed.size >= 3 && !threeFingers) {
                                    threeFingers = true
                                    tapSuppressedUntil = now() + TAP_SUPPRESS_MS
                                    // No zoom for a three-finger gesture, and no pan when fingers lift.
                                    abortPinch()
                                }
                                if (pinching) {
                                    if (pressed.size >= 2) {
                                        updatePinch(pressed)
                                    } else {
                                        // One finger stayed down: keep panning the zoomed crop with it.
                                        endPinch()
                                        multiStartPositions = null
                                        threeFingers = false
                                        single = pressed[0].id
                                        singleZone = GestureZone.CENTER
                                        downPosition = pressed[0].position
                                        axis = DragAxis.PAN
                                        panScale = pinchScaleNow
                                        panNow = pinchPanNow
                                        panBaseWidth = pinchBaseWidth
                                        panBaseHeight = pinchBaseHeight
                                        lastPushAt = 0L
                                    }
                                }
                                continue
                            }

                            if (pressed.size >= 2) {
                                startMulti(pressed)
                                continue
                            }

                            val change = pressed[0]
                            if (single == null) {
                                if (!change.previousPressed) {
                                    stopSpeedBoost(suppressTap = false)
                                    val pointerId = change.id
                                    single = pointerId
                                    singleZone = classifyGestureZone(change.position.x, totalWidth)
                                    downPosition = change.position
                                    axis = null
                                    seekDelta = 0.0
                                    hudHeld = false
                                    longPressJob = gestureScope.launch {
                                        delay(LONG_PRESS_SPEED_MS)
                                        if (single == pointerId && axis == null && !pinching && multiStartPositions == null) {
                                            speedBoosting = true
                                            tapSuppressedUntil = now() + 60_000L
                                            latestSpeedBoostChange(true)
                                        }
                                    }
                                }
                                continue
                            }
                            if (change.id != single) {
                                stopSpeedBoost(suppressTap = true)
                                single = null
                                continue
                            }

                            if (speedBoosting) {
                                change.consume()
                                continue
                            }

                            // Keep taps and double taps alive until the drag passes the slop.
                            if (axis == null) {
                                val traveled = change.position - downPosition
                                if (traveled.getDistance() < touchSlop) continue
                                longPressJob?.cancel()
                                longPressJob = null
                                val zoomed = latestTransform.scale > 1.01f
                                val picked = when (singleZone) {
                                    GestureZone.CENTER -> when {
                                        // While zoomed, a centre drag moves the crop instead of seeking.
                                        zoomed -> DragAxis.PAN
                                        abs(traveled.x) > abs(traveled.y) -> DragAxis.HORIZONTAL
                                        else -> DragAxis.NONE
                                    }
                                    else ->
                                        if (abs(traveled.y) > abs(traveled.x)) DragAxis.VERTICAL else DragAxis.NONE
                                }
                                axis = picked
                                when (picked) {
                                    DragAxis.VERTICAL -> {
                                        startLevel = if (singleZone == GestureZone.RIGHT) {
                                            latestVolume().coerceIn(0.0f, 1.0f)
                                        } else {
                                            latestBrightness().coerceIn(0.01f, 1.0f)
                                        }
                                        level = startLevel
                                        reportedPercent = (level * 100).toInt()
                                        hudLevel = level
                                        activeHud = if (singleZone == GestureZone.RIGHT) HudType.VOLUME else HudType.BRIGHTNESS
                                        hudHeld = true
                                    }
                                    DragAxis.PAN -> {
                                        val transform = latestTransform
                                        val area = latestVideoArea()
                                        panScale = transform.scale
                                        panNow = Offset(transform.panX, transform.panY)
                                        panBaseWidth = (area?.first ?: 0).toFloat()
                                        panBaseHeight = (area?.second ?: 0).toFloat()
                                        lastPushAt = 0L
                                    }
                                    DragAxis.HORIZONTAL, DragAxis.NONE -> Unit
                                }
                                change.consume()
                                continue
                            }

                            val delta = change.position - change.previousPosition
                            when (axis) {
                                DragAxis.VERTICAL -> {
                                    val volume = singleZone == GestureZone.RIGHT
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
                                DragAxis.PAN -> {
                                    val width = panScale * panBaseWidth
                                    val height = panScale * panBaseHeight
                                    if (width > 0f && height > 0f) {
                                        panNow = Offset(
                                            clampPan(panNow.x + delta.x / width, width, totalWidth),
                                            clampPan(panNow.y + delta.y / height, height, totalHeight),
                                        )
                                        val stamp = now()
                                        if (stamp - lastPushAt >= TRANSFORM_PUSH_INTERVAL_MS) {
                                            lastPushAt = stamp
                                            latestTransformChange(panScale, panNow.x, panNow.y)
                                        }
                                    }
                                }
                                DragAxis.NONE, null -> Unit
                            }
                            change.consume()
                        } } finally {
                            stopSpeedBoost(suppressTap = false)
                            hudHeld = false
                            pinchHudScale = null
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
                        .widthIn(min = 140.dp)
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
                            HudPercent(hudLevel, valueStyle)
                        }
                        HudType.VOLUME -> {
                            HudIcon(R.drawable.ic_volume_up, "볼륨")
                            HudGauge(fraction = hudLevel)
                            HudPercent(hudLevel, valueStyle)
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

            // Zoom feedback: the live scale while pinching.
            val liveScale = pinchHudScale
            val zoomed = videoTransform.scale > 1.01f
            AnimatedVisibility(
                visible = speedBoostActive && activeHud == HudType.NONE && liveScale == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .padding(top = 32.dp),
            ) {
                ZoomChip(text = "2.0× 재생 중")
            }
            AnimatedVisibility(
                visible = liveScale != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .padding(top = 32.dp)
            ) {
                if (liveScale != null) ZoomChip(text = formatZoomLabel(liveScale))
            }
            // Reset chip: only while the controls are up, below the top bar (inset + 14 dp + 48 dp
            // button) so it never covers the back button or the file title.
            AnimatedVisibility(
                visible = zoomed && liveScale == null && controlsVisible && activeHud == HudType.NONE,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .padding(top = 70.dp)
            ) {
                ZoomChip(
                    text = "원래대로",
                    onClick = { latestResetTransform() },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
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

/** Fixed-width level so the HUD hugs its content instead of spanning the screen. */
@Composable
private fun HudPercent(level: Float, style: androidx.compose.ui.text.TextStyle) {
    Text(
        text = "${(level * 100).toInt()}%",
        color = DalbitTheme.colors.onGlassPrimary,
        style = style,
        modifier = Modifier.width(44.dp),
        textAlign = TextAlign.End,
    )
}

/** Small glass chip: pinch scale, or the "원래대로" reset while the video stays zoomed. */
@Composable
private fun ZoomChip(text: String, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .background(DalbitTheme.colors.glassChip)
            .border(1.dp, DalbitTheme.colors.glassBorder, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = DalbitTheme.colors.onGlassPrimary,
            style = TimecodeStyle.copy(fontSize = 12.sp),
            maxLines = 1,
        )
    }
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
