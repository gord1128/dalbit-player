package app.vela.player.playback

import android.net.Uri
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class LibMpvPlaybackControllerTest {
    @Test
    fun `native initialization failure becomes a recoverable load failure`() {
        val native = FakeNativeMpv(initializeResult = false)
        val controller = LibMpvPlaybackController(native)

        val result = controller.load(Uri.parse("content://media/external/video/media/1"))

        assertTrue(result.isFailure)
        assertFalse(native.loadCalled)
    }

    private class FakeNativeMpv(
        private val initializeResult: Boolean,
    ) : NativeMpvBridge {
        var loadCalled = false

        override fun initialize(): Boolean = initializeResult

        override fun load(uri: String): Boolean {
            loadCalled = true
            return true
        }

        override fun setPaused(paused: Boolean): Boolean = true

        override fun attachSurface(surface: android.view.Surface): Boolean = true

        override fun detachSurface() = Unit

        override fun destroy() = Unit
    }
}
