package app.dalbit.player.ui

import app.dalbit.player.ui.components.IinaOscCapsule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class IinaOscCapsuleTest {

    @Test
    fun testOscCapsuleVisibilityControlsSubtitlePosition() {
        assertEquals(89, IinaOscCapsule.calculateSubtitlePosition(visible = true))
        assertEquals(100, IinaOscCapsule.calculateSubtitlePosition(visible = false))
    }

    @Test
    fun testFormatTime() {
        assertEquals("00:00", IinaOscCapsule.formatTime(0.0))
        assertEquals("01:05", IinaOscCapsule.formatTime(65.0))
        assertEquals("01:01:05", IinaOscCapsule.formatTime(3665.0))
    }

    @Test
    fun testDeXEnlargedViewportLiftsSubtitlesAboveControls() {
        val viewportHeight = 1349
        val bottomControlsExtent = 240
        val clearance = 24

        val position = IinaOscCapsule.calculateSubtitlePosition(
            visible = true,
            controlsOuterHeightPx = bottomControlsExtent,
            viewportHeightPx = viewportHeight,
            clearancePx = clearance
        )
        assertEquals(80, position)

        val liftPx = (100 - position) * viewportHeight / 100.0
        assertTrue(liftPx >= bottomControlsExtent + clearance)
    }
}
