package app.dalbit.player.playback

import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeMpvSmokeTest {
    @Test
    fun activity_recreation_preserves_intent_media_position() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = java.io.File(instrumentation.targetContext.cacheDir, "seek-recreation-30s.mp4")
        instrumentation.context.assets.open("seek-recreation-30s.mp4").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        NativeMpv.destroy()
        try {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val intent = android.content.Intent(context, app.dalbit.player.MainActivity::class.java)
                .setAction(android.content.Intent.ACTION_VIEW)
                .setData(android.net.Uri.fromFile(file))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            androidx.test.core.app.ActivityScenario.launch<app.dalbit.player.MainActivity>(intent).use { scenario ->
                val loadDeadline = android.os.SystemClock.elapsedRealtime() + 5000
                while (NativeMpv.playbackStatus() !in listOf(PlaybackStatus.Playing, PlaybackStatus.Paused) &&
                    android.os.SystemClock.elapsedRealtime() < loadDeadline) android.os.SystemClock.sleep(20)
                assertTrue("media loaded", NativeMpv.playbackStatus() in listOf(PlaybackStatus.Playing, PlaybackStatus.Paused))
                assertTrue(NativeMpv.setPaused(true))
                val seekDeadline = android.os.SystemClock.elapsedRealtime() + 5000
                var seekAccepted = NativeMpv.seekTo(10.0)
                while (!seekAccepted && android.os.SystemClock.elapsedRealtime() < seekDeadline) {
                    android.os.SystemClock.sleep(20)
                    seekAccepted = NativeMpv.seekTo(10.0)
                }
                assertTrue("stable surface accepts seek: ${NativeMpv.timeline()}", seekAccepted)
                val deadline = android.os.SystemClock.elapsedRealtime() + 5000
                while (NativeMpv.timeline().positionSeconds < 9.0 && android.os.SystemClock.elapsedRealtime() < deadline) {
                    android.os.SystemClock.sleep(20)
                }
                assertTrue("seek reached ten seconds", NativeMpv.timeline().positionSeconds >= 9.0)
                scenario.recreate()
                android.os.SystemClock.sleep(1000)
                assertTrue("recreation must not reload the intent at zero", NativeMpv.timeline().positionSeconds >= 9.0)
            }
        } finally { NativeMpv.destroy(); file.delete() }
    }

    @Test
    fun surface_size_updates_reject_invalid_or_detached_windows() {
        withInitializedEngine {
            assertTrue(NativeMpv.resizeSurface(1280, 720))
            assertTrue(NativeMpv.resizeSurface(720, 1280))
            assertFalse(NativeMpv.resizeSurface(0, 720))
            assertFalse(NativeMpv.resizeSurface(1280, -1))
            NativeMpv.detachSurface()
            assertFalse(NativeMpv.resizeSurface(1280, 720))
        }
    }

    @Test
    fun accepted_missing_file_becomes_failed_asynchronously() {
        withInitializedEngine {
            assertTrue(NativeMpv.load("/dalbit-test-file-that-does-not-exist.mp4"))
            awaitStatus(PlaybackStatus.Failed)
        }
    }

    @Test
    fun loaded_media_reports_pause_and_preserves_pause_across_surface_loss() {
        val file = silentWav(30)
        try {
            withInitializedEngine {
                assertTrue(NativeMpv.load(file.absolutePath))
                awaitStatus(PlaybackStatus.Playing)
                assertTrue(NativeMpv.setPaused(true))
                awaitStatus(PlaybackStatus.Paused)
                NativeMpv.detachSurface()
                val texture = SurfaceTexture(false)
                val surface = Surface(texture)
                try {
                    assertTrue(NativeMpv.attachSurface(surface))
                    assertEquals(PlaybackStatus.Paused, NativeMpv.playbackStatus())
                    assertTrue(NativeMpv.setPaused(false))
                    awaitStatus(PlaybackStatus.Playing)
                } finally {
                    NativeMpv.detachSurface()
                    surface.release()
                    texture.release()
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun eof_is_reported_when_keep_open_retains_the_media() {
        val file = silentWav(1)
        try {
            withInitializedEngine {
                assertTrue(NativeMpv.load(file.absolutePath))
                awaitStatus(PlaybackStatus.Ended)
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun replacing_a_failed_request_does_not_publish_its_error_for_new_media() {
        val file = silentWav(30)
        try {
            withInitializedEngine {
                repeat(5) {
                    assertTrue(NativeMpv.load("/dalbit-missing-$it.mp4"))
                    assertTrue(NativeMpv.load(file.absolutePath))
                    awaitStatus(PlaybackStatus.Playing)
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun external_subtitle_reports_its_filename_and_reload_yields_a_new_track() {
        val media = assetCopy("seek-recreation-30s.mp4", "subtitle-30s.mp4")
        val subtitle = java.io.File.createTempFile("dalbit-subtitle-", ".srt", media.parentFile)
        try {
            withInitializedEngine {
                assertTrue(NativeMpv.load(media.absolutePath))
                awaitStatus(PlaybackStatus.Playing)
                subtitle.writeText(subtitleText("Dalbit external subtitle"))
                assertTrue(NativeMpv.addSubtitle(subtitle.absolutePath, select = true))
                val added = awaitSubtitle()
                assertTrue("added track is external", added.external)
                assertEquals(subtitle.absolutePath, added.externalFilename)
                subtitle.writeText(subtitleText("Dalbit reloaded subtitle"))
                assertTrue(NativeMpv.reloadSubtitle(added.id))
                val reloaded = awaitSubtitle(exceptId = added.id)
                assertEquals(subtitle.absolutePath, reloaded.externalFilename)
            }
        } finally {
            subtitle.delete()
            media.delete()
        }
    }

    @Test
    fun timeline_maps_buffering_state_and_chapters_without_crashing() {
        val file = silentWav(30)
        try {
            withInitializedEngine {
                assertTrue(NativeMpv.load(file.absolutePath))
                awaitStatus(PlaybackStatus.Playing)
                val deadline = android.os.SystemClock.elapsedRealtime() + 5000
                while (NativeMpv.timeline().buffering && android.os.SystemClock.elapsedRealtime() < deadline) {
                    android.os.SystemClock.sleep(20)
                }
                val timeline = NativeMpv.timeline()
                assertTrue("position is a finite media time: $timeline",
                    timeline.positionSeconds.isFinite() && timeline.positionSeconds >= 0.0)
                assertTrue("local file has a known duration: $timeline", (timeline.durationSeconds ?: 0.0) >= 29.0)
                assertTrue("cache time is unknown or absolute: $timeline",
                    timeline.bufferedSeconds == null || timeline.bufferedSeconds >= 0.0)
                assertFalse("a fully buffered local file must not report buffering", timeline.buffering)
                assertFalse("nothing is being sought", timeline.seeking)
                assertTrue("chapterless media reports no chapters", NativeMpv.chapters().isEmpty())
            }
        } finally {
            file.delete()
        }
    }

    private fun subtitleText(text: String) = "1\n00:00:00,000 --> 00:00:05,000\n$text\n"

    private fun awaitSubtitle(exceptId: Long? = null): MediaTrack {
        val deadline = android.os.SystemClock.elapsedRealtime() + 5000
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            val track = NativeMpv.tracks().firstOrNull { it.type == "sub" && it.id != exceptId }
            if (track != null) return track
            android.os.SystemClock.sleep(20)
        }
        throw AssertionError("subtitle track never appeared: ${NativeMpv.tracks()}")
    }

    private fun assetCopy(asset: String, name: String): java.io.File {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = java.io.File(instrumentation.targetContext.cacheDir, name)
        instrumentation.context.assets.open(asset).use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        return file
    }

    private fun silentWav(seconds: Int): java.io.File {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = java.io.File.createTempFile("dalbit-state-", ".wav", context.cacheDir)
        val dataSize = seconds * 8000 * 2
        val header = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray())
        header.putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16)
        header.put("data".toByteArray()).putInt(dataSize)
        file.outputStream().use { it.write(header.array()); it.write(ByteArray(dataSize)) }
        return file
    }

    private fun awaitStatus(expected: PlaybackStatus) {
        val deadline = android.os.SystemClock.elapsedRealtime() + 5000
        while (NativeMpv.playbackStatus() != expected && android.os.SystemClock.elapsedRealtime() < deadline) {
            android.os.SystemClock.sleep(20)
        }
        assertEquals(expected, NativeMpv.playbackStatus())
    }

    private fun withInitializedEngine(block: () -> Unit) {
        NativeMpv.destroy()
        val texture = SurfaceTexture(false)
        val surface = Surface(texture)
        try {
            assertTrue(NativeMpv.configure(InstrumentationRegistry.getInstrumentation().targetContext))
            assertTrue(NativeMpv.attachSurface(surface))
            assertTrue(NativeMpv.initialize())
            block()
        } finally {
            NativeMpv.destroy()
            surface.release()
            texture.release()
        }
    }

    @Test
    fun initialized_engine_accepts_replacement_surface_after_detach() {
        val firstTexture = SurfaceTexture(false)
        val secondTexture = SurfaceTexture(false)
        val first = Surface(firstTexture)
        val second = Surface(secondTexture)
        try {
            assertTrue(NativeMpv.configure(InstrumentationRegistry.getInstrumentation().targetContext))
            assertTrue(NativeMpv.attachSurface(first))
            assertTrue(NativeMpv.initialize())
            NativeMpv.detachSurface()
            NativeMpv.detachSurface()
            assertTrue("initialized engine must accept the replacement surface", NativeMpv.attachSurface(second))
            assertTrue("duplicate size callbacks must be harmless", NativeMpv.attachSurface(second))
            assertTrue("engine remains available", NativeMpv.setPaused(true))
        } finally {
            NativeMpv.destroy()
            first.release()
            second.release()
            firstTexture.release()
            secondTexture.release()
        }
    }

    @Test
    fun rejects_initialization_without_a_surface() {
        NativeMpv.destroy()
        try {
            assertFalse("an absent surface must not start the video engine", NativeMpv.initialize())
        } finally {
            NativeMpv.destroy()
        }
    }

    @Test
    fun application_context_can_be_configured_again_after_engine_destruction() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        try {
            assertTrue("initial context registration", NativeMpv.configure(context))
            assertTrue("repeated context registration", NativeMpv.configure(context))
            NativeMpv.destroy()
            assertTrue("context registration after destruction", NativeMpv.configure(context))
        } finally {
            NativeMpv.destroy()
        }
    }

    @Test
    fun initializes_with_a_surface_attached_before_engine_start() {
        val texture = SurfaceTexture(0)
        val surface = Surface(texture)

        try {
            assertTrue("surface should attach before initialization", NativeMpv.attachSurface(surface))
            assertTrue("pinned libmpv should initialize with the surface", NativeMpv.initialize())
        } finally {
            NativeMpv.destroy()
            surface.release()
            texture.release()
        }
    }
}
