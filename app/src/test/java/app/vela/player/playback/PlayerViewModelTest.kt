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

    private class FakePlaybackController(
        private val loadResult: Result<Unit> = Result.success(Unit),
    ) : PlaybackController {
        val loadedUris = mutableListOf<Uri>()
        val pausedValues = mutableListOf<Boolean>()
        var status = PlaybackStatus.Loading

        override fun playbackStatus(): PlaybackStatus = status

        override fun load(uri: Uri): Result<Unit> {
            loadedUris += uri
            return loadResult
        }

        override fun setPaused(paused: Boolean) {
            pausedValues += paused
        }
    }
}
