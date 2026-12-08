package app.dalbit.player.playback

import android.content.Intent
import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class BecomingNoisyReceiverTest {
    @Test
    fun `audio route change invokes the pause callback`() {
        var pauseCount = 0
        val receiver = BecomingNoisyReceiver { pauseCount += 1 }

        receiver.onReceive(
            RuntimeEnvironment.getApplication(),
            Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
        )

        assertEquals(1, pauseCount)
    }

    @Test
    fun `unrelated broadcasts are ignored`() {
        var pauseCount = 0
        val receiver = BecomingNoisyReceiver { pauseCount += 1 }

        receiver.onReceive(RuntimeEnvironment.getApplication(), Intent("app.dalbit.player.UNRELATED"))

        assertEquals(0, pauseCount)
    }
}
