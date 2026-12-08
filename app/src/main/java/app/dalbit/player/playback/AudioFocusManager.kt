package app.dalbit.player.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

class AudioFocusManager(
    context: Context,
    private val playback: PlaybackController,
) : PlaybackAudioFocus {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusGranted = false
    private var focusRequestActive = false
    private var resumeOnFocusGain = false

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build(),
        )
        .setAcceptsDelayedFocusGain(false)
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener(
            { focusChange -> handleAudioFocusChange(focusChange) },
            Handler(Looper.getMainLooper()),
        )
        .build()

    override fun requestFocus(): Boolean {
        if (focusGranted) {
            resumeOnFocusGain = false
            return true
        }

        val granted = audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        focusGranted = granted
        focusRequestActive = granted
        resumeOnFocusGain = false
        return granted
    }

    override fun abandonFocus() {
        resumeOnFocusGain = false
        if (focusRequestActive) audioManager.abandonAudioFocusRequest(focusRequest)
        focusGranted = false
        focusRequestActive = false
    }

    override fun onUserPaused() {
        resumeOnFocusGain = false
    }

    internal fun handleAudioFocusChange(focusChange: Int) {
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                focusGranted = true
                focusRequestActive = true
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    playback.setPaused(false)
                }
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                focusGranted = false
                focusRequestActive = false
                resumeOnFocusGain = false
                playback.setPaused(true)
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                focusGranted = false
                if (playback.playbackStatus() == PlaybackStatus.Playing) {
                    resumeOnFocusGain = true
                }
                playback.setPaused(true)
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Android automatically ducks USAGE_MEDIA audio for transient MAY_DUCK requests.
            }
        }
    }
}
