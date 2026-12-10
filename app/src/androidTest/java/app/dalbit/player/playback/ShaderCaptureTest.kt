package app.dalbit.player.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Captures one paused frame per scene for each of the 4 [ShaderPreset]s in a single playback session,
 * so the PNGs can be compared side by side. Skipped unless `mediaUri` is given.
 *
 * ```
 * am instrument -w -e class app.dalbit.player.playback.ShaderCaptureTest \
 *   -e mediaUri file:///sdcard/Android/data/app.dalbit.player.debug/files/compare/anime_1080p.mkv \
 *   -e scenes S1:145.5:0,S5:260.5:1 -e outDir shader-compare \
 *   app.dalbit.player.debug.test/androidx.test.runner.AndroidJUnitRunner
 * ```
 *
 * `scenes` entries are `id:seconds:includeSubs`. Frames come from `screenshot-to-file window|scaled`,
 * so output-resolution shaders are applied; `screenshot-to-file video` would capture the source frame
 * where their `//!WHEN` conditions never hold. Writes `<outDir>/<scene>_<Preset>.png` plus `meta.csv`.
 */
@RunWith(AndroidJUnit4::class)
class ShaderCaptureTest {
    private data class SceneSpec(val id: String, val seconds: Double, val subs: Boolean)

    @Test
    fun captureAllPresets() {
        val args = InstrumentationRegistry.getArguments()
        val mediaUri = args.getString("mediaUri")
        assumeTrue("capture runs only when mediaUri is supplied", mediaUri != null)
        val scenes = requireNotNull(args.getString("scenes")) { "scenes arg required" }
            .split(",").filter { it.isNotBlank() }.map { token ->
                val parts = token.split(":")
                SceneSpec(parts[0].trim(), parts[1].trim().toDouble(), parts.getOrNull(2)?.trim() == "1")
            }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val outDir = File(context.getExternalFilesDir(null), args.getString("outDir") ?: "shader-compare")
            .apply { mkdirs() }
        val meta = File(outDir, "meta.csv").apply {
            writeText("scene,requested_s,actual_s,preset,file,bytes\n")
        }

        // A saved shader choice would otherwise override the preset applied below.
        context.getSharedPreferences("player-preferences", Context.MODE_PRIVATE).edit().clear().commit()

        val presets = listOf(ShaderPreset.None, ShaderPreset.FSR, ShaderPreset.Anime4K, ShaderPreset.Anime4KPure)
        NativeMpv.destroy()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(mediaUri), context, app.dalbit.player.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ActivityScenario.launch<app.dalbit.player.MainActivity>(intent).use {
                val loadDeadline = SystemClock.elapsedRealtime() + 20_000
                while (NativeMpv.playbackStatus() != PlaybackStatus.Playing && SystemClock.elapsedRealtime() < loadDeadline)
                    SystemClock.sleep(50)
                assertTrue("video loaded", NativeMpv.playbackStatus() == PlaybackStatus.Playing)

                // Let video size/fps settle so the view model's shader sync cannot race the presets.
                val infoDeadline = SystemClock.elapsedRealtime() + 5_000
                while ((NativeMpv.property("width") == null || NativeMpv.property("container-fps") == null) &&
                    SystemClock.elapsedRealtime() < infoDeadline) SystemClock.sleep(50)
                SystemClock.sleep(400)

                assertTrue(NativeMpv.setOption("loop-file", "inf"))
                assertTrue(NativeMpv.setOption("panscan", "0"))
                assertTrue(NativeMpv.setOption("keepaspect", "yes"))
                assertTrue(NativeMpv.setPaused(true))
                SystemClock.sleep(300)

                val firstSub = NativeMpv.tracks().firstOrNull { it.type == "sub" }
                val shaderManager = ShaderManager(context, NativeMpv)

                for (scene in scenes) {
                    if (scene.subs && firstSub != null) {
                        assertTrue("select subtitle", NativeMpv.selectTrack("sub", firstSub.id))
                    } else {
                        NativeMpv.selectTrack("sub", null)
                    }

                    // One exact seek per scene: every preset captures this same decoded frame.
                    assertTrue("seek ${scene.id}", NativeMpv.seekTo(scene.seconds))
                    val seekDeadline = SystemClock.elapsedRealtime() + 15_000
                    var timeline = NativeMpv.timeline()
                    while ((timeline.seeking || abs(timeline.positionSeconds - scene.seconds) > 0.2) &&
                        SystemClock.elapsedRealtime() < seekDeadline) {
                        SystemClock.sleep(50)
                        timeline = NativeMpv.timeline()
                    }
                    assertTrue("seek settled for ${scene.id}: $timeline", !timeline.seeking)
                    // Position must hold still across two reads before any capture.
                    var stable = timeline.positionSeconds
                    repeat(3) {
                        SystemClock.sleep(100)
                        val next = NativeMpv.timeline().positionSeconds
                        assertTrue("position stable for ${scene.id}: $stable -> $next", abs(next - stable) < 0.05)
                        stable = next
                    }

                    for (preset in presets) {
                        assertTrue("apply $preset", shaderManager.applyShader(preset, deband = false))
                        // Let the new render pass produce its first frame.
                        repeat(5) { NativeMpv.timeline(); SystemClock.sleep(50) }
                        val outFile = File(outDir, "${scene.id}_${preset.name}.png")
                        assertTrue("screenshot ${outFile.name}",
                            NativeMpv.screenshotWindowToFile(outFile.absolutePath, scene.subs))
                        assertTrue("output exists: ${outFile.absolutePath}", outFile.isFile)
                        assertTrue("output non-empty: ${outFile.absolutePath}", outFile.length() > 0)
                        meta.appendText(
                            "${scene.id},${scene.seconds},%.4f,${preset.name},${outFile.name},${outFile.length()}\n"
                                .format(stable)
                        )
                    }
                }
            }
        } finally {
            NativeMpv.destroy()
        }
    }
}
