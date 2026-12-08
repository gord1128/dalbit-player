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
}
