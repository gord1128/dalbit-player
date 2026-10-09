package app.vela.player.ui

import app.vela.player.ui.components.IinaOscCapsule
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
    fun testOscCapsuleVisibilityControlsSubtitleMargin() {
        val marginVisible = IinaOscCapsule.calculateSubtitleMargin(visible = true)
        assertEquals(80, marginVisible)

        val marginHidden = IinaOscCapsule.calculateSubtitleMargin(visible = false)
        assertEquals(20, marginHidden)
    }

    @Test
    fun testFormatTime() {
        assertEquals("00:00", IinaOscCapsule.formatTime(0.0))
        assertEquals("01:05", IinaOscCapsule.formatTime(65.0))
        assertEquals("01:01:05", IinaOscCapsule.formatTime(3665.0))
    }

    @Test
    fun testDeXEnlargedViewportCalculatesScaledMargin() {
        val viewportHeight = 1349
        val bottomControlsExtent = 240
        val clearance = 24

        // Old fixed 80 margin scaled back fails geometry inequality
        val oldMargin = 80
        val oldScaledBackPx = oldMargin * viewportHeight / 720.0
        assertTrue(oldScaledBackPx < bottomControlsExtent + clearance)

        // New calculation must yield margin 141 and clear bottom controls
        val margin = IinaOscCapsule.calculateSubtitleMargin(
            visible = true,
            controlsOuterHeightPx = bottomControlsExtent,
            viewportHeightPx = viewportHeight,
            clearancePx = clearance
        )
        assertEquals(141, margin)

        val scaledBackPx = margin * viewportHeight / 720.0
        assertTrue(scaledBackPx >= bottomControlsExtent + clearance)
    }
}
