package app.vela.player.playback

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class PlayerViewModelTest {
    @Test
    fun `prepared SMB stream preserves display URI and attaches subtitles only after playback begins`() {
        val controller = FakePlaybackController()
        val source = Uri.parse("smb://nas/Storage/movie.mkv")
        val proxy = Uri.parse("http://127.0.0.1:8920/stream?path=movie.mkv")
        val subtitle = java.io.File("/cache/movie.smi")
        val viewModel = PlayerViewModel(controller, prepareSmb = {
            app.vela.player.net.SmbStreamResult(proxy, listOf(subtitle))
        })
        viewModel.openMedia(source, "movie.mkv")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(listOf(proxy), controller.loadedUris)
        assertEquals(emptyList<String>(), controller.subtitles)
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ready(source, "movie.mkv", true), viewModel.state.value)
        assertEquals(listOf("/cache/movie.smi"), controller.subtitles)
        viewModel.refreshPlaybackState()
        assertEquals(1, controller.subtitles.size)
    }

    @Test
    fun `SMB preparation failure does not leave the screen loading or reach native playback`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller, prepareSmb = { throw java.io.IOException("auth") })
        viewModel.openMedia(Uri.parse("smb://nas/Storage/movie.mkv"), "movie.mkv")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        org.junit.Assert.assertTrue(viewModel.state.value is PlaybackState.Failed)
        assertEquals(emptyList<Uri>(), controller.loadedUris)
    }

    @Test
    fun `shader selection publishes only options accepted by the engine`() {
        val controller = FakePlaybackController()
        val calls = mutableListOf<Pair<ShaderPreset, Boolean>>()
        val viewModel = PlayerViewModel(controller, applyShader = { preset, deband ->
            calls.add(preset to deband)
            preset != ShaderPreset.Anime4K
        })
        viewModel.selectShader(ShaderPreset.FSR)
        viewModel.setDeband(true)
        viewModel.selectShader(ShaderPreset.Anime4K)
        assertEquals(ShaderPreset.FSR, viewModel.shader.value)
        assertEquals(true, viewModel.deband.value)
        assertEquals(listOf(ShaderPreset.FSR to false, ShaderPreset.FSR to true,
            ShaderPreset.Anime4K to true), calls)
        org.junit.Assert.assertNotNull(viewModel.controlError.value)
    }

    @Test
    fun `SMB requests without a stream preparer fail without reaching native playback`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("smb://nas/Storage/movie.mkv")
        viewModel.openMedia(uri, "movie.mkv")
        assertEquals(emptyList<Uri>(), controller.loadedUris)
        org.junit.Assert.assertTrue(viewModel.state.value is PlaybackState.Failed)
    }

    @Test
    fun `an engine lost after accepting media becomes an error instead of loading forever`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/external/video/media/42")
        viewModel.openMedia(uri, "sample.mp4")
        controller.status = PlaybackStatus.Empty
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Failed(uri, "sample.mp4", "이 영상을 열 수 없습니다"), viewModel.state.value)
    }

    @Test
    fun `accepted load stays loading until native playback is confirmed`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/external/video/media/42")

        viewModel.openMedia(uri, "sample.mp4")

        assertEquals(listOf(uri), controller.loadedUris)
        assertEquals(
            PlaybackState.Loading,
            viewModel.state.value,
        )
    }

    @Test
    fun `native playback pause eof and late failure drive the screen`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/external/video/media/42")
        viewModel.openMedia(uri, "sample.mp4")
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ready(uri, "sample.mp4", true), viewModel.state.value)
        controller.status = PlaybackStatus.Paused
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ready(uri, "sample.mp4", false), viewModel.state.value)
        controller.status = PlaybackStatus.Ended
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ended(uri, "sample.mp4"), viewModel.state.value)
        controller.status = PlaybackStatus.Failed
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Failed(uri, "sample.mp4", "이 영상을 열 수 없습니다"), viewModel.state.value)
    }

    @Test
    fun `polling cannot overwrite an immediate load failure with old playback`() {
        val controller = FakePlaybackController(Result.failure(IllegalStateException("load")))
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/external/video/media/42")
        viewModel.openMedia(uri, "sample.mp4")
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Failed(uri, "sample.mp4", "이 영상을 열 수 없습니다"), viewModel.state.value)
    }

    @Test
    fun `opening a URI with a controller failure exposes a safe error`() {
        val uri = Uri.parse("content://media/external/video/media/99")
        val controller = FakePlaybackController(loadResult = Result.failure(IllegalStateException("native")))
        val viewModel = PlayerViewModel(controller)

        viewModel.openMedia(uri, "broken.mp4")

        assertEquals(
            PlaybackState.Failed(uri, "broken.mp4", "이 영상을 열 수 없습니다"),
            viewModel.state.value,
        )
    }

    @Test
    fun `becoming noisy pauses active playback and cancels automatic resume`() {
        val controller = FakePlaybackController()
        val focus = FakePlaybackAudioFocus()
        val viewModel = PlayerViewModel(controller, audioFocus = focus)
        viewModel.openMedia(Uri.parse("content://media/42"), "sample.mp4")
        controller.status = PlaybackStatus.Playing

        viewModel.pauseForBecomingNoisy()

        assertEquals(listOf(true), controller.pausedValues)
        assertEquals(1, focus.userPauseCount)
        controller.status = PlaybackStatus.Paused
        viewModel.pauseForBecomingNoisy()
        assertEquals(listOf(true), controller.pausedValues)
    }

    @Test
    fun `audio focus is requested before a media load`() {
        val events = mutableListOf<String>()
        val controller = FakePlaybackController(events = events)
        val focus = FakePlaybackAudioFocus(events = events)
        val viewModel = PlayerViewModel(controller, audioFocus = focus)

        viewModel.openMedia(Uri.parse("content://media/42"), "sample.mp4")

        assertEquals(listOf("focus", "load"), events)
        assertEquals(1, focus.requestCount)
    }

    @Test
    fun `media is not loaded when audio focus is denied`() {
        val controller = FakePlaybackController()
        val focus = FakePlaybackAudioFocus(granted = false)
        val viewModel = PlayerViewModel(controller, audioFocus = focus)
        val uri = Uri.parse("content://media/42")

        viewModel.openMedia(uri, "sample.mp4")

        assertEquals(emptyList<Uri>(), controller.loadedUris)
        assertEquals(
            PlaybackState.Failed(uri, "sample.mp4", "오디오 포커스를 얻지 못했습니다"),
            viewModel.state.value,
        )
    }

    @Test
    fun `toggling ready media resumes it through the controller`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/external/video/media/42")
        viewModel.openMedia(uri, "sample.mp4")
        controller.status = PlaybackStatus.Paused
        viewModel.refreshPlaybackState()

        viewModel.togglePlayback()

        assertEquals(listOf(false), controller.pausedValues)
        assertEquals(PlaybackState.Ready(uri, "sample.mp4", isPlaying = false), viewModel.state.value)
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ready(uri, "sample.mp4", isPlaying = true), viewModel.state.value)
    }

    private class FakePlaybackAudioFocus(
        private val events: MutableList<String>? = null,
        var granted: Boolean = true,
    ) : PlaybackAudioFocus {
        var requestCount = 0
        var userPauseCount = 0
        override fun requestFocus(): Boolean {
            requestCount += 1
            events?.add("focus")
            return granted
        }
        override fun abandonFocus() = Unit
        override fun onUserPaused() { userPauseCount += 1 }
    }

    private class FakePlaybackController(
        private val loadResult: Result<Unit> = Result.success(Unit),
        private val events: MutableList<String>? = null,
    ) : PlaybackController {
        val subtitles = mutableListOf<String>()
        override fun addSubtitle(uri: String): Boolean { subtitles.add(uri); return true }
        val loadedUris = mutableListOf<Uri>()
        val pausedValues = mutableListOf<Boolean>()
        var status = PlaybackStatus.Loading

        override fun playbackStatus(): PlaybackStatus = status

        override fun load(uri: Uri): Result<Unit> {
            loadedUris += uri
            events?.add("load")
            return loadResult
        }

        override fun setPaused(paused: Boolean) {
            pausedValues += paused
        }
    }
}
