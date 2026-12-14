package app.dalbit.player.ui.gestures

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerGestureHandlerTest {

    @Test
    fun testSpaceKeyTogglesPlayback() {
        var wasToggled = false
        val handled = handleKeyEvent(Key.Spacebar, onTogglePlayback = { wasToggled = true })
        assertTrue(handled)
        assertTrue(wasToggled)
    }

    @Test
    fun testDirectionKeysSeek() {
        var seekAmount = 0.0
        val handledLeft = handleKeyEvent(Key.DirectionLeft, onSeekRelative = { seekAmount = it })
        assertTrue(handledLeft)
        assertEquals(-5.0, seekAmount, 0.001)

        val handledRight = handleKeyEvent(Key.DirectionRight, onSeekRelative = { seekAmount = it })
        assertTrue(handledRight)
        assertEquals(5.0, seekAmount, 0.001)

        val handledJ = handleKeyEvent(Key.J, onSeekRelative = { seekAmount = it })
        assertTrue(handledJ)
        assertEquals(-10.0, seekAmount, 0.001)

        val handledL = handleKeyEvent(Key.L, onSeekRelative = { seekAmount = it })
        assertTrue(handledL)
        assertEquals(10.0, seekAmount, 0.001)
    }

    @Test
    fun testVolumeAndControlKeys() {
        var volumeDelta = 0f
        val handledUp = handleKeyEvent(Key.DirectionUp, onVolumeRelative = { volumeDelta = it })
        assertTrue(handledUp)
        assertEquals(0.05f, volumeDelta, 0.001f)

        val handledDown = handleKeyEvent(Key.DirectionDown, onVolumeRelative = { volumeDelta = it })
        assertTrue(handledDown)
        assertEquals(-0.05f, volumeDelta, 0.001f)

        var toggledFullscreen = false
        assertTrue(handleKeyEvent(Key.F, onToggleFullscreen = { toggledFullscreen = true }))
        assertTrue(toggledFullscreen)

        var toggledInspector = false
        assertTrue(handleKeyEvent(Key.I, onToggleInspector = { toggledInspector = true }))
        assertTrue(toggledInspector)

        var toggledSubtitles = false
        assertTrue(handleKeyEvent(Key.C, onToggleSubtitles = { toggledSubtitles = true }))
        assertTrue(toggledSubtitles)

        var closedPanels = false
        assertTrue(handleKeyEvent(Key.Escape, onClosePanels = { closedPanels = true }))
        assertTrue(closedPanels)

        assertFalse(handleKeyEvent(Key.A))
    }

    @Test
    fun testGestureZoneClassification() {
        assertEquals(GestureZone.LEFT, classifyGestureZone(100f, 1000f))
        assertEquals(GestureZone.LEFT, classifyGestureZone(299f, 1000f))
        assertEquals(GestureZone.CENTER, classifyGestureZone(300f, 1000f))
        assertEquals(GestureZone.CENTER, classifyGestureZone(500f, 1000f))
        assertEquals(GestureZone.CENTER, classifyGestureZone(700f, 1000f))
        assertEquals(GestureZone.RIGHT, classifyGestureZone(701f, 1000f))
        assertEquals(GestureZone.RIGHT, classifyGestureZone(950f, 1000f))
    }

    @Test
    fun testGestureDeltaCalculations() {
        val brightnessDelta = calculateBrightnessDelta(-100f, 1000f)
        assertEquals(0.1f, brightnessDelta, 0.001f)

        val volumeDelta = calculateVolumeDelta(200f, 1000f)
        assertEquals(-0.2f, volumeDelta, 0.001f)

        val seekDelta = calculateSeekDeltaSeconds(100f, 1000f, 90.0)
        assertEquals(9.0, seekDelta, 0.001)
    }

    @Test
    fun testPinchScaleFollowsSpanAndSnapsBelowTheDeadZone() {
        assertEquals(2f, calculatePinchScale(1f, 100f, 200f), 0.0001f)
        assertEquals(1f, calculatePinchScale(1f, 100f, 102f), 0.0001f)
        assertEquals(4f, calculatePinchScale(1f, 100f, 1000f), 0.0001f)
        assertEquals(1.5f, calculatePinchScale(1.5f, 200f, 200f), 0.0001f)
    }

    @Test
    fun testAnchoredPanKeepsThePointUnderTheFingers() {
        // 1.0x -> 2.0x over a 1280 px wide video: a finger 320 px right of the centre moves the
        // video left by 320*(1/2560 - 1/1280).
        assertEquals(-0.125f, anchoredPan(0f, 320f, 1f, 2f, 1280f), 0.0001f)
    }

    @Test
    fun testPanIsClampedSoNoGapOpensAtTheEdge() {
        assertEquals(0.125f, maxPan(2560f, 1920f), 0.0001f)
        assertEquals(0.125f, clampPan(0.4f, 2560f, 1920f), 0.0001f)
        assertEquals(0f, maxPan(800f, 1920f), 0.0001f)
        assertEquals(0f, clampPan(-0.3f, 800f, 1920f), 0.0001f)
    }

    @Test
    fun testZoomLabelKeepsOneDecimal() {
        assertEquals("1.6×", formatZoomLabel(1.6f))
        assertEquals("1.0×", formatZoomLabel(1f))
    }

    @Test
    fun testStatsShortcutsLeavePlainInspectorKeyAlone() {
        var stats = 0
        var inspector = 0
        assertTrue(
            handleKeyEvent(
                Key.D,
                onToggleStats = { stats++ },
                ctrlPressed = true,
                altPressed = true,
                shiftPressed = true,
            )
        )
        assertEquals(1, stats)
        assertTrue(handleKeyEvent(Key.I, onToggleStats = { stats++ }, shiftPressed = true))
        assertEquals(2, stats)
        assertTrue(handleKeyEvent(Key.I, onToggleInspector = { inspector++ }))
        assertEquals(1, inspector)
        assertTrue(handleKeyEvent(Key.I, onToggleInspector = { inspector++ }, shiftPressed = true))
        assertEquals(1, inspector)
    }

    @Test
    fun testThreeFingerTapNeedsAThirdFinger() {
        // Fingers that land 1 -> 2 and lift 2 -> 1 are a pinch, never a tap, however still.
        assertFalse(isThreeFingerTap(threeFingers = false, elapsedMs = 80L, travelPx = 0f, touchSlopPx = 8f))
    }

    @Test
    fun testThreeFingerTapAcceptsShortStillGesture() {
        // 0 -> 1 -> 2 -> 3 -> 2 -> 1 -> 0: the third finger landed, so the gesture stays three-finger
        // until the last finger lifts, and the elapsed time is measured from the multi-touch start.
        assertTrue(isThreeFingerTap(threeFingers = true, elapsedMs = 120L, travelPx = 4f, touchSlopPx = 8f))
    }

    @Test
    fun testThreeFingerTapRejectsSlowOrTravelledGesture() {
        // Exactly at the time and 2×slop limits still counts.
        assertTrue(isThreeFingerTap(threeFingers = true, elapsedMs = THREE_FINGER_TAP_MS, travelPx = 16f, touchSlopPx = 8f))
        assertFalse(isThreeFingerTap(threeFingers = true, elapsedMs = THREE_FINGER_TAP_MS + 1, travelPx = 0f, touchSlopPx = 8f))
        assertFalse(isThreeFingerTap(threeFingers = true, elapsedMs = 120L, travelPx = 16.5f, touchSlopPx = 8f))
        // A long pinch that ended with three fingers down is not a tap.
        assertFalse(isThreeFingerTap(threeFingers = true, elapsedMs = 900L, travelPx = 0f, touchSlopPx = 8f))
    }
}
