package app.dalbit.player.playback

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Catches accepted shader options whose bundled code never executes the actual algorithms. */
@RunWith(AndroidJUnit4::class)
class NativeShaderSmokeTest {
    @Test fun none_plays_without_shader_algorithms() = verify(ShaderPreset.None, emptyList())
    @Test fun fsr_executes_easu_and_rcas() = verify(ShaderPreset.FSR, listOf("(EASU)", "(RCAS)"))
    @Test fun anime4k_executes_restore_and_upscale() = verify(ShaderPreset.Anime4K, listOf("Restore", "Upscale"))
    @Test fun sgsr_executes_super_resolution() = verify(ShaderPreset.SGSR, listOf("Snapdragon Game Super Resolution"))
    @Test fun anime4k_pure_executes_restore_and_upscale() = verify(ShaderPreset.Anime4KPure, listOf("Restore", "Upscale"))
    @Test fun artcnn_executes_conv_passes() = verify(ShaderPreset.ArtCNN, listOf("ArtCNN", "conv2d"))

    private fun shell(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }

    private fun verify(preset: ShaderPreset, requiredPasses: List<String>) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val arguments = InstrumentationRegistry.getArguments()
        assertTrue("paused frame comparisons cannot validate playback drops",
            arguments.getString("pauseAtSeconds") == null ||
                (arguments.getString("requireZeroDrops") != "true" && arguments.getString("requireSteadyZeroDrops") != "true"))
        val context = instrumentation.targetContext
        val file = File(context.cacheDir, "shader-smoke.mp4")
        instrumentation.context.assets.open("seek-recreation-30s.mp4").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        NativeMpv.destroy()
        try {
            shell("logcat -c")
            val uri = InstrumentationRegistry.getArguments().getString("mediaUri") ?: Uri.fromFile(file).toString()
            // MainActivity only opens media delivered as ACTION_VIEW ("open with" from other apps).
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri), context, app.dalbit.player.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ActivityScenario.launch<app.dalbit.player.MainActivity>(intent).use {
                val deadline = SystemClock.elapsedRealtime() + 20000
                while (NativeMpv.playbackStatus() != PlaybackStatus.Playing && SystemClock.elapsedRealtime() < deadline)
                    SystemClock.sleep(50)
                assertTrue("video loaded", NativeMpv.playbackStatus() == PlaybackStatus.Playing)
                val observeMillis = InstrumentationRegistry.getArguments().getString("observeSeconds")
                    ?.toLongOrNull()?.coerceIn(2, 120)?.times(1000) ?: 2000
                val strictColdStart = InstrumentationRegistry.getArguments().getString("requireZeroDrops") == "true"
                var log = ""
                if (strictColdStart) {
                    // Measure the app's default startup before test-only loop/shader changes.
                    // The fixture is 30s, so leave time to enable looping during longer runs.
                    val startupObserveMillis = observeMillis.coerceAtMost(20000L)
                    val startupStarted = SystemClock.elapsedRealtime()
                    android.util.Log.i("DalbitShaderTest", "cold-start-probe-start observe-ms=$startupObserveMillis")
                    do {
                        repeat(40) { NativeMpv.timeline(); SystemClock.sleep(50) }
                        log = shell("logcat -d -s DalbitMpv")
                    } while (SystemClock.elapsedRealtime() - startupStarted < startupObserveMillis)
                    val counts = Regex("decoder-drops=(\\d+) vo-drops=(\\d+)").findAll(log).toList()
                    assertTrue("real startup drop counters must be available", counts.isNotEmpty())
                    assertTrue("cold playback must not drop frames before test options change:\n$log",
                        counts.all { it.groupValues[1].toLong() == 0L && it.groupValues[2].toLong() == 0L })
                    android.util.Log.i("DalbitShaderTest", "cold-start-probe-end")
                }
                assertTrue(NativeMpv.setOption("loop-file", "inf"))
                assertTrue(ShaderManager(context, NativeMpv).applyShader(preset))
                InstrumentationRegistry.getArguments().getString("pauseAtSeconds")?.toDoubleOrNull()?.let { seconds ->
                    assertTrue("pause for aligned frame comparison", NativeMpv.setPaused(true))
                    assertTrue("seek to comparison frame", NativeMpv.seekTo(seconds))
                    val seekDeadline = SystemClock.elapsedRealtime() + 15000
                    while (kotlin.math.abs(NativeMpv.timeline().positionSeconds - seconds) > 0.1 &&
                        SystemClock.elapsedRealtime() < seekDeadline) SystemClock.sleep(50)
                    assertTrue("comparison frame must align", kotlin.math.abs(NativeMpv.timeline().positionSeconds - seconds) <= 0.1)
                }
                val startupObserveMillis = if (strictColdStart) observeMillis.coerceAtMost(20000L) else 0L
                val postObserveMillis = if (strictColdStart) maxOf(2000L, observeMillis - startupObserveMillis) else observeMillis
                val started = SystemClock.elapsedRealtime()
                val renderDeadline = started + maxOf(20000, postObserveMillis)
                android.util.Log.i("DalbitShaderTest", "probe-start preset=$preset observe-ms=$postObserveMillis")
                do {
                    repeat(40) { NativeMpv.timeline(); SystemClock.sleep(50) }
                    log = shell("logcat -d -s DalbitMpv")
                } while ((SystemClock.elapsedRealtime() - started < postObserveMillis ||
                    requiredPasses.any { required -> log.lineSequence().none { "render-pass" in it && required in it } }) &&
                    SystemClock.elapsedRealtime() < renderDeadline)
                requiredPasses.forEach { required ->
                    assertTrue("$preset must execute $required; actual passes:\n$log",
                        log.lineSequence().any { "render-pass" in it && required in it })
                }
                if (preset == ShaderPreset.None) assertTrue("off must remove all shader passes",
                    log.lineSequence().none { "render-pass" in it && ("FidelityFX" in it || "Anime4K" in it) })
                assertTrue("shader must not fail GLSL compilation", !log.contains("Failed compiling"))
                if (strictColdStart) {
                    val counts = Regex("decoder-drops=(\\d+) vo-drops=(\\d+)").findAll(log).toList()
                    assertTrue("drop counters must remain available after startup options", counts.isNotEmpty())
                    assertTrue("playback must not drop frames during startup or later observations:\n$log",
                        counts.all { it.groupValues[1].toLong() == 0L && it.groupValues[2].toLong() == 0L })
                }
                if (InstrumentationRegistry.getArguments().getString("requireSteadyZeroDrops") == "true") {
                    val stable = Regex("stats position=([\\d.]+) decoder-drops=(\\d+) vo-drops=(\\d+)")
                        .findAll(log).filter { it.groupValues[1].toDouble() >= 15.0 }.toList()
                    assertTrue("at least three steady playback samples are required", stable.size >= 3)
                    assertTrue("steady playback must not drop or reset its counters:\n$log",
                        stable.all { it.groupValues[2].toLong() == 0L } &&
                            stable.map { it.groupValues[3].toLong() }.distinct().size == 1)
                }
                android.util.Log.i("DalbitShaderTest", "probe-end preset=$preset position=${NativeMpv.timeline().positionSeconds}")
            }
        } finally { NativeMpv.destroy(); file.delete() }
    }
}
