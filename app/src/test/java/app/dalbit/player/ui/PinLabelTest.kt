package app.dalbit.player.ui

import app.dalbit.player.data.FolderPin
import app.dalbit.player.ui.library.pinLabel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class PinLabelTest {

    @Test
    fun `a root pin is labelled with the server name`() {
        assertEquals("거실 NAS", pinLabel(FolderPin("nas", ""), "거실 NAS"))
    }

    @Test
    fun `a nested pin is labelled with its last path segment`() {
        assertEquals("anime", pinLabel(FolderPin("nas", "video/anime"), "거실 NAS"))
        assertEquals("video", pinLabel(FolderPin("nas", "video/"), "거실 NAS"))
    }
}
