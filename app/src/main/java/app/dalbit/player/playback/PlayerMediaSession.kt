package app.dalbit.player.playback

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import java.io.Closeable
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Receives headset and hardware media keys while the app is visible (picture-in-picture included).
 * There is no background playback, so the session advertises itself only while [update] says it is active.
 */
class PlayerMediaSession(
    context: Context,
    private val callbacks: Callbacks,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) : Closeable {
    interface Callbacks {
        fun play()
        fun pause()
        fun seekTo(seconds: Double)
        fun next()
        fun previous()
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1000.0

        /** The system interpolates the position itself, so a resend is only needed after a real jump. */
        const val POSITION_TOLERANCE_SECONDS = 2.0
    }

    private val session = MediaSession(context, "DalbitPlayer")

    // Tests observe these instead of a controller, which Robolectric does not wire to a session.
    internal var stateUpdates = 0
        private set
    internal var lastPlaybackState: PlaybackState? = null
        private set
    internal val callback = object : MediaSession.Callback() {
        override fun onPlay() {
            callbacks.play()
        }

        override fun onPause() {
            callbacks.pause()
        }

        override fun onSeekTo(pos: Long) {
            callbacks.seekTo(pos / MILLIS_PER_SECOND)
        }

        override fun onSkipToNext() {
            callbacks.next()
        }

        override fun onSkipToPrevious() {
            callbacks.previous()
        }
    }

    private var active = false
    private var playing = false
    private var speed = 1.0
    private var positionSeconds = 0.0
    private var positionAt = clock()
    private var durationSeconds: Double? = null
    private var title: String? = null
    private var hasPrevious = false
    private var hasNext = false

    init {
        session.setCallback(callback)
    }

    /** Sends only what changed; the controller already extrapolates position from the state and speed. */
    fun update(
        active: Boolean,
        playing: Boolean,
        positionSeconds: Double,
        durationSeconds: Double?,
        speed: Double,
        title: String?,
        hasPrevious: Boolean,
        hasNext: Boolean,
    ) {
        val now = clock()
        val activeChanged = active != this.active
        if (!active) {
            if (activeChanged) {
                this.active = false
                session.isActive = false
                // The state basis moves with every state the session actually receives.
                this.positionSeconds = positionSeconds
                this.positionAt = now
                sendState(PlaybackState.Builder().setState(PlaybackState.STATE_NONE, 0L, 0f).build())
            }
            return
        }
        // Only a state that was actually sent moves the basis; the controller extrapolates from it,
        // so comparing against the last sent position is what catches a stall or a missed seek.
        val expected = expectedPosition(now)
        val playingChanged = playing != this.playing
        val speedChanged = speed != this.speed
        val navigationChanged = hasPrevious != this.hasPrevious || hasNext != this.hasNext
        val metadataChanged = title != this.title || durationSeconds != this.durationSeconds
        val positionJumped = abs(positionSeconds - expected) > POSITION_TOLERANCE_SECONDS

        this.active = true
        this.playing = playing
        this.speed = speed
        this.durationSeconds = durationSeconds
        this.title = title
        this.hasPrevious = hasPrevious
        this.hasNext = hasNext

        if (activeChanged) session.isActive = true
        if (metadataChanged) session.setMetadata(metadata())
        if (activeChanged || playingChanged || speedChanged || navigationChanged || positionJumped) {
            this.positionSeconds = positionSeconds
            this.positionAt = now
            sendState(playbackState())
        }
    }

    private fun sendState(state: PlaybackState) {
        session.setPlaybackState(state)
        lastPlaybackState = state
        stateUpdates++
    }

    override fun close() {
        session.isActive = false
        session.release()
    }

    private fun expectedPosition(now: Long): Double =
        if (playing) positionSeconds + (now - positionAt) / MILLIS_PER_SECOND * speed else positionSeconds

    private fun playbackState(): PlaybackState {
        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SEEK_TO
        if (hasPrevious) actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        if (hasNext) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        return PlaybackState.Builder()
            .setActions(actions)
            .setState(
                if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                (positionSeconds.coerceAtLeast(0.0) * MILLIS_PER_SECOND).roundToLong(),
                // Android expects a paused state to advertise no movement at all.
                if (playing) speed.toFloat() else 0f,
            )
            .build()
    }

    private fun metadata(): MediaMetadata {
        val builder = MediaMetadata.Builder()
        title?.takeIf { it.isNotBlank() }?.let {
            builder.putString(MediaMetadata.METADATA_KEY_TITLE, it)
        }
        durationSeconds?.takeIf { it > 0.0 }?.let {
            builder.putLong(MediaMetadata.METADATA_KEY_DURATION, (it * MILLIS_PER_SECOND).roundToLong())
        }
        return builder.build()
    }
}
