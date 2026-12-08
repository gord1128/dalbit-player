package app.dalbit.player.playback

import android.media.AudioManager
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class AudioFocusManagerTest {
    @Test
    fun `transient focus loss pauses and regain resumes previously playing media`() {
        val playback = FakePlaybackController(PlaybackStatus.Playing)
        val manager = AudioFocusManager(RuntimeEnvironment.getApplication(), playback)

        manager.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        manager.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)

        assertEquals(listOf(true, false), playback.pausedValues)
    }

    @Test
    fun `focus regain does not override an explicit user pause`() {
        val playback = FakePlaybackController(PlaybackStatus.Playing)
        val manager = AudioFocusManager(RuntimeEnvironment.getApplication(), playback)

        manager.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        manager.onUserPaused()
        manager.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)

        assertEquals(listOf(true), playback.pausedValues)
    }

    @Test
    fun `repeated transient loss preserves resume intent`() {
        val playback = FakePlaybackController(PlaybackStatus.Playing)
        val manager = AudioFocusManager(RuntimeEnvironment.getApplication(), playback)

        manager.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        // Second transient loss while already paused
        manager.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        manager.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)

        assertEquals(listOf(true, true, false), playback.pausedValues)
    }

    private class FakePlaybackController(
        private var status: PlaybackStatus,
    ) : PlaybackController {
        val pausedValues = mutableListOf<Boolean>()
        override fun load(uri: Uri): Result<Unit> = Result.success(Unit)
        override fun setPaused(paused: Boolean) {
            pausedValues += paused
            status = if (paused) PlaybackStatus.Paused else PlaybackStatus.Playing
        }
        override fun playbackStatus(): PlaybackStatus = status
    }
}
