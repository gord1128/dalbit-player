package app.dalbit.player.playback

import android.net.Uri
import org.junit.Assert.assertEquals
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
    fun `media waits for a surface then loads when it arrives`() {
        val native = FakeNativeMpv(true)
        val controller = LibMpvPlaybackController(native)
        val model = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/42")
        model.openMedia(uri, "sample.mp4")
        model.refreshPlaybackState()
        assertEquals(PlaybackState.Loading, model.state.value)
        assertFalse(native.loadCalled)
        val texture = android.graphics.SurfaceTexture(0)
        val surface = android.view.Surface(texture)
        try {
            controller.attachSurface(surface)
            controller.resizeSurface(640, 480)
            model.refreshPlaybackState()
            assertTrue(native.loadCalled)
        } finally {
            controller.destroy()
            surface.release()
            texture.release()
        }
    }

    @Test
    fun `attachment failure fails pending media and a later selection can recover`() {
        val native = FakeNativeMpv(true, attachResult = false)
        val controller = LibMpvPlaybackController(native)
        val model = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/42")
        model.openMedia(uri, "sample.mp4")
        val texture = android.graphics.SurfaceTexture(0)
        val surface = android.view.Surface(texture)
        try {
            controller.attachSurface(surface)
            model.refreshPlaybackState()
            assertEquals(PlaybackState.Failed(uri, "sample.mp4", "이 영상을 열 수 없습니다"), model.state.value)
            assertFalse(native.loadCalled)
            native.attachResult = true
            controller.attachSurface(surface)
            controller.resizeSurface(640, 480)
            model.refreshPlaybackState()
            assertFalse("failed selection must not load later by surprise", native.loadCalled)
            model.openMedia(uri, "sample.mp4")
            assertTrue(native.loadCalled)
        } finally {
            controller.destroy()
            surface.release()
            texture.release()
        }
    }

    @Test
    fun `resize failure before selecting media reports failure instead of waiting`() {
        val native = FakeNativeMpv(true, resizeResult = false)
        val controller = LibMpvPlaybackController(native)
        val model = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/42")
        val texture = android.graphics.SurfaceTexture(0)
        val surface = android.view.Surface(texture)
        try {
            controller.attachSurface(surface)
            controller.resizeSurface(640, 480)
            model.openMedia(uri, "sample.mp4")
            assertEquals(PlaybackState.Failed(uri, "sample.mp4", "이 영상을 열 수 없습니다"), model.state.value)
            assertFalse(native.loadCalled)
        } finally {
            controller.destroy()
            surface.release()
            texture.release()
        }
    }

    @Test
    fun `loading recovers when native detach had to destroy the engine`() {
        val controller = LibMpvPlaybackController(
            FakeNativeMpv(initializeResult = true, loseEngineOnDetach = true),
        )
        val texture = android.graphics.SurfaceTexture(0)
        val surface = android.view.Surface(texture)
        val uri = Uri.parse("content://media/external/video/media/1")
        try {
            controller.attachSurface(surface)
            assertTrue(controller.load(uri).isSuccess)
            controller.detachSurface()
            controller.attachSurface(surface)
            assertTrue("a fresh load must recover the native engine", controller.load(uri).isSuccess)
        } finally {
            controller.destroy()
            surface.release()
            texture.release()
        }
    }

    @Test
    fun `watch later save delegates to an initialized native player`() {
        val native = FakeNativeMpv(initializeResult = true)
        val controller = LibMpvPlaybackController(native)

        assertFalse(controller.saveWatchLater())
        assertTrue(controller.load(Uri.parse("content://media/42")).isSuccess)
        assertTrue(controller.saveWatchLater())
        assertTrue(native.saveWatchLaterCalled)
    }

    @Test
    fun `surface can reconnect after a loaded engine loses its window`() {
        val controller = LibMpvPlaybackController(FakeNativeMpv(initializeResult = true))
        val texture = android.graphics.SurfaceTexture(0)
        val surface = android.view.Surface(texture)
        try {
            controller.attachSurface(surface)
            assertTrue(controller.load(Uri.parse("content://media/external/video/media/1")).isSuccess)
            controller.detachSurface()
            assertFalse(controller.isSurfaceAttached)
            controller.attachSurface(surface)
            assertTrue(controller.isSurfaceAttached)
        } finally {
            controller.destroy()
            surface.release()
            texture.release()
        }
    }

    @Test
    fun `native initialization failure becomes a recoverable load failure`() {
        val native = FakeNativeMpv(initializeResult = false)
        val controller = LibMpvPlaybackController(native)

        val result = controller.load(Uri.parse("content://media/external/video/media/1"))

        assertTrue(result.isFailure)
        assertFalse(native.loadCalled)
    }

    @Test
    fun `options set before the engine exists reach it before the first file loads`() {
        val native = FakeNativeMpv(initializeResult = true)
        val controller = LibMpvPlaybackController(native)

        assertTrue(controller.setOption("alang", "jpn,ja"))
        assertTrue(native.options.isEmpty())
        controller.load(Uri.parse("content://media/external/video/media/1"))

        assertEquals(listOf("alang=jpn,ja", "load"), native.calls)
    }

    private class FakeNativeMpv(
        private val initializeResult: Boolean,
        private val loseEngineOnDetach: Boolean = false,
        var attachResult: Boolean = true,
        var resizeResult: Boolean = true,
    ) : NativeMpvBridge {
        var loadCalled = false
        var saveWatchLaterCalled = false
        val options = mutableMapOf<String, String>()
        val calls = mutableListOf<String>()

        override fun setOption(name: String, value: String): Boolean {
            options[name] = value
            calls += "$name=$value"
            return true
        }
        private var engineReady = false

        override fun initialize(): Boolean {
            engineReady = initializeResult
            return engineReady
        }

        override fun load(uri: String): Boolean {
            loadCalled = true
            calls += "load"
            return engineReady
        }

        override fun setPaused(paused: Boolean): Boolean = true

        override fun saveWatchLater(): Boolean {
            saveWatchLaterCalled = true
            return true
        }

        override fun attachSurface(surface: android.view.Surface): Boolean = attachResult

        override fun resizeSurface(width: Int, height: Int): Boolean = resizeResult

        override fun detachSurface() {
            if (loseEngineOnDetach) engineReady = false
        }

        override fun destroy() = Unit

        override fun playbackStatus(): PlaybackStatus = PlaybackStatus.Empty
    }
}
