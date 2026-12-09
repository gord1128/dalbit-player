package app.dalbit.player.playback

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Long playback soak that compares upscalers on a real device; skipped unless `mediaUri` is given.
 *
 * ```
 * am instrument -w -e class app.dalbit.player.playback.PlaybackSoakTest \
 *   -e mediaUri file:///data/user/0/app.dalbit.player.debug/cache/soak.mkv \
 *   -e preset FSR -e scale ewa_lanczossharp -e minutes 24 -e label fsr \
 *   app.dalbit.player.debug.test/androidx.test.runner.AndroidJUnitRunner
 * ```
 *
 * Writes one CSV row a minute to the app's external files dir (`soak-<label>.csv`): playback
 * position, decoder/VO drop counters from the debug `DalbitMpv` stats log, thermal status and
 * headroom, AP/skin/battery temperatures, and the battery charge counter and current.
 */
@RunWith(AndroidJUnit4::class)
class PlaybackSoakTest {
    private fun shell(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }

    @Test
    fun soak() {
        val args = InstrumentationRegistry.getArguments()
        val mediaUri = args.getString("mediaUri")
        assumeTrue("soak runs only on request", mediaUri != null)
        val preset = ShaderPreset.valueOf(args.getString("preset") ?: "None")
        val scale = args.getString("scale")
        val minutes = args.getString("minutes")?.toIntOrNull()?.coerceIn(1, 60) ?: 24
        val label = args.getString("label") ?: preset.name
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val out = File(context.getExternalFilesDir(null), "soak-$label.csv")
        out.writeText("minute,position,decoder_drops,vo_drops,thermal_status,headroom,ap_c,skin_c,bat_c,charge_uah,current_ua,level,plugged\n")

        NativeMpv.destroy()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(mediaUri), context, app.dalbit.player.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ActivityScenario.launch<app.dalbit.player.MainActivity>(intent).use {
                val deadline = SystemClock.elapsedRealtime() + 20_000
                while (NativeMpv.playbackStatus() != PlaybackStatus.Playing && SystemClock.elapsedRealtime() < deadline)
                    SystemClock.sleep(50)
                assertTrue("video loaded", NativeMpv.playbackStatus() == PlaybackStatus.Playing)
                assertTrue(NativeMpv.setOption("loop-file", "inf"))
                // Subtitles are part of the real load (libass); show the first track if mpv left it off.
                NativeMpv.tracks().firstOrNull { it.type == "sub" }?.let { assertTrue(NativeMpv.selectTrack("sub", it.id)) }
                assertTrue("shader applies", ShaderManager(context, NativeMpv).applyShader(preset))
                if (scale != null) assertTrue("scale $scale applies", NativeMpv.setOption("scale", scale))
                shell("logcat -c")
                var drops = "0,0"
                val started = SystemClock.elapsedRealtime()
                for (minute in 0..minutes) {
                    val due = started + minute * 60_000L
                    while (SystemClock.elapsedRealtime() < due) {
                        // The debug engine logs its drop counters while the timeline is polled.
                        NativeMpv.timeline()
                        SystemClock.sleep(250)
                    }
                    Regex("decoder-drops=(\\d+) vo-drops=(\\d+)").findAll(shell("logcat -d -s DalbitMpv")).lastOrNull()
                        ?.let { drops = "${it.groupValues[1]},${it.groupValues[2]}" }
                    shell("logcat -c")
                    out.appendText(row(context, minute, NativeMpv.timeline().positionSeconds, drops) + "\n")
                }
                out.appendText("done\n")
            }
        } finally {
            NativeMpv.destroy()
        }
    }

    private fun row(context: Context, minute: Int, position: Double, drops: String): String {
        val power = context.getSystemService(PowerManager::class.java)
        val battery = context.getSystemService(BatteryManager::class.java)
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temps = shell("dumpsys thermalservice").substringBefore("Current cooling devices")
        fun temp(name: String) = Regex("mValue=([\\d.]+), mType=\\d+, mName=$name,").find(temps)?.groupValues?.get(1) ?: ""
        return listOf(
            minute,
            "%.1f".format(position),
            drops,
            power.currentThermalStatus,
            "%.3f".format(power.getThermalHeadroom(10)),
            temp("AP"),
            temp("SKIN"),
            temp("BAT"),
            battery.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER),
            battery.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW),
            sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1,
            sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1,
        ).joinToString(",")
    }
}
