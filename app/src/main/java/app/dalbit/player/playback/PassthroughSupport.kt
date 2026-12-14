package app.dalbit.player.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Whether the current media output can take an undecoded AC-3/DTS bitstream. Speakers and Bluetooth
 * cannot: mpv's audiotrack output then never opens and playback stalls, so passthrough must stay off.
 */
class PassthroughSupport(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)

    fun isSupported(): Boolean = outputs().any(::acceptsBitstream)

    /** Calls [onChange] on the main thread whenever an output is plugged or unplugged; returns the unregister action. */
    fun watch(onChange: () -> Unit): () -> Unit {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = onChange()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = onChange()
        }
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        return { audioManager.unregisterAudioDeviceCallback(callback) }
    }

    /** The device media actually plays on (API 33+); before that, every connected output. */
    private fun outputs(): List<AudioDeviceInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
            audioManager.getAudioDevicesForAttributes(media).mapNotNull { routed ->
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
                    it.type == routed.type && it.address == routed.address
                }
            }
        } else {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        }

    private fun acceptsBitstream(device: AudioDeviceInfo): Boolean {
        if (device.type !in digitalOutputs) return false
        // An HDMI sink that reports no encodings has not been probed; trusting it is what other players do.
        val encodings = device.encodings
        return encodings.isEmpty() || encodings.any { it in bitstreamEncodings }
    }

    private companion object {
        val digitalOutputs = setOf(
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_HDMI_ARC,
            AudioDeviceInfo.TYPE_HDMI_EARC,
            AudioDeviceInfo.TYPE_LINE_DIGITAL,
        )
        val bitstreamEncodings = setOf(
            AudioFormat.ENCODING_AC3,
            AudioFormat.ENCODING_E_AC3,
            AudioFormat.ENCODING_DTS,
            AudioFormat.ENCODING_DTS_HD,
            AudioFormat.ENCODING_DOLBY_TRUEHD,
            AudioFormat.ENCODING_IEC61937,
        )
    }
}
