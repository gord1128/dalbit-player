package app.dalbit.player.playback

import android.media.session.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class PlayerMediaSessionTest {

    private class Recorder : PlayerMediaSession.Callbacks {
        var plays = 0
        var pauses = 0
        val seeks = mutableListOf<Double>()
        var nexts = 0
        var previouses = 0

        override fun play() {
            plays += 1
        }

        override fun pause() {
            pauses += 1
        }

        override fun seekTo(seconds: Double) {
            seeks += seconds
        }

        override fun next() {
            nexts += 1
        }

        override fun previous() {
            previouses += 1
        }
    }

    private fun session(
        recorder: Recorder = Recorder(),
        clock: () -> Long = { 0L },
    ): PlayerMediaSession = PlayerMediaSession(RuntimeEnvironment.getApplication(), recorder, clock)

    @Test
    fun `identical updates do not resend the playback state`() {
        val session = session()
        try {
            session.update(true, true, 10.0, 1440.0, 1.0, "episode", false, true)
            val sent = session.stateUpdates

            session.update(true, true, 10.0, 1440.0, 1.0, "episode", false, true)

            assertEquals(sent, session.stateUpdates)
            assertNotNull(session.lastPlaybackState)
        } finally {
            session.close()
        }
    }

    @Test
    fun `the position is resent only when it leaves the expected one`() {
        var now = 0L
        val session = session(clock = { now })
        try {
            session.update(true, true, 10.0, 1440.0, 1.0, "episode", false, true)
            val sent = session.stateUpdates

            // Five seconds of playback ran, so 15s is where the controller already expects the position.
            now = 5000L
            session.update(true, true, 15.0, 1440.0, 1.0, "episode", false, true)
            assertEquals(sent, session.stateUpdates)

            // A stale position is more than two seconds away and must be corrected.
            session.update(true, true, 10.0, 1440.0, 1.0, "episode", false, true)
            assertEquals(sent + 1, session.stateUpdates)
        } finally {
            session.close()
        }
    }

    @Test
    fun `small stale offsets accumulate until the state must be corrected`() {
        var now = 0L
        val session = session(clock = { now })
        try {
            session.update(true, true, 10.0, 1440.0, 1.0, "episode", false, true)
            val sent = session.stateUpdates

            // Each report trails the true position by 1.5s, so no single one is far enough to resend.
            now = 1000L
            session.update(true, true, 11.5, 1440.0, 1.0, "episode", false, true)
            now = 2000L
            session.update(true, true, 13.0, 1440.0, 1.0, "episode", false, true)
            now = 3000L
            session.update(true, true, 14.5, 1440.0, 1.0, "episode", false, true)
            assertEquals(sent, session.stateUpdates)

            // Two seconds of drift is still tolerated; the basis must not have been moved by the skipped updates.
            now = 4000L
            session.update(true, true, 16.0, 1440.0, 1.0, "episode", false, true)
            assertEquals(sent, session.stateUpdates)

            // Past two seconds the session is corrected.
            now = 5000L
            session.update(true, true, 17.5, 1440.0, 1.0, "episode", false, true)
            assertEquals(sent + 1, session.stateUpdates)
        } finally {
            session.close()
        }
    }

    @Test
    fun `a paused state reports zero speed`() {
        val session = session()
        try {
            session.update(true, false, 30.0, 1440.0, 1.5, "episode", false, true)
            assertEquals(PlaybackState.STATE_PAUSED, session.lastPlaybackState!!.state)
            assertEquals(0f, session.lastPlaybackState!!.playbackSpeed)

            session.update(true, true, 30.0, 1440.0, 1.5, "episode", false, true)
            assertEquals(PlaybackState.STATE_PLAYING, session.lastPlaybackState!!.state)
            assertEquals(1.5f, session.lastPlaybackState!!.playbackSpeed)
        } finally {
            session.close()
        }
    }

    @Test
    fun `becoming inactive sends the none state once`() {
        val session = session()
        try {
            session.update(true, true, 10.0, 1440.0, 1.0, "episode", false, true)
            val sent = session.stateUpdates

            session.update(false, true, 10.0, 1440.0, 1.0, "episode", false, true)
            assertEquals(sent + 1, session.stateUpdates)
            assertEquals(PlaybackState.STATE_NONE, session.lastPlaybackState!!.state)

            // Later inactive updates change nothing, even when the media metadata would differ.
            session.update(false, false, 10.0, 1200.0, 1.0, "another", false, false)
            assertEquals(sent + 1, session.stateUpdates)
        } finally {
            session.close()
        }
    }

    @Test
    fun `pause keys stay pauses and never toggle playback`() {
        val recorder = Recorder()
        val session = session(recorder)
        try {
            session.callback.onPause()
            session.callback.onPause()

            assertEquals(2, recorder.pauses)
            assertEquals(0, recorder.plays)
        } finally {
            session.close()
        }
    }

    @Test
    fun `there is no skip to next action without a next episode`() {
        val session = session()
        try {
            session.update(true, false, 0.0, 1440.0, 1.0, "episode", false, false)
            val actions = session.lastPlaybackState!!.actions

            assertEquals(0L, actions and PlaybackState.ACTION_SKIP_TO_NEXT)
            assertTrue((actions and PlaybackState.ACTION_PLAY_PAUSE) != 0L)
            assertTrue((actions and PlaybackState.ACTION_SEEK_TO) != 0L)
        } finally {
            session.close()
        }
    }

    @Test
    fun `the skip actions follow the neighbouring episodes`() {
        val session = session()
        try {
            session.update(true, false, 0.0, 1440.0, 1.0, "episode", true, true)
            val actions = session.lastPlaybackState!!.actions

            assertTrue((actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L)
            assertTrue((actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L)
        } finally {
            session.close()
        }
    }
}
