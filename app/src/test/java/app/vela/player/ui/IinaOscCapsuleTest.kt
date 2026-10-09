package app.vela.player.ui

import app.vela.player.ui.components.IinaOscCapsule
import org.junit.Assert.assertEquals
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
}
