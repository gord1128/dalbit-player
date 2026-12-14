package app.dalbit.player.playback

import android.content.Context
import android.net.Uri
import app.dalbit.player.subtitles.SidecarFile
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class SubtitlePreferenceTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val videoUri: Uri = Uri.parse("content://video/1")
    private val key = "video"

    private fun savedLibrary(subtitle: String = "auto", secondary: String = "off"): PlaybackLibrary =
        PlaybackLibrary(context).apply {
            update(key, videoUri.toString(), "movie.mkv") { media ->
                media.copy(settings = media.settings.copy(subtitle = subtitle, secondarySubtitle = secondary))
            }
        }

    private fun sidecar(name: String) = SidecarFile(
        file = File("/cache/$name"),
        source = "content://sub/$name",
        readUri = Uri.parse("content://sub/$name"),
    )

    /** A session that loaded [key] and received the sidecars, as the player does before playback starts. */
    private fun session(
        controller: FakeController,
        library: PlaybackLibrary?,
        preference: SubtitleLanguagePreference,
        files: List<SidecarFile> = emptyList(),
    ): SubtitleSession {
        val session = SubtitleSession(controller, library) { preference }
        session.reset(key, videoUri, "movie.mkv")
        session.offerInitial(files)
        session.onPlayable(false)
        return session
    }

    @Test
    fun `pref Korean picks the Korean sidecar over the embedded default and keeps the choice auto`() {
        val controller = FakeController().apply { addEmbedded("eng", isDefault = true, selected = true) }
        val library = savedLibrary()

        session(controller, library, SubtitleLanguagePreference.Korean, listOf(sidecar("movie.ko.srt")))

        val shown = controller.selectedSub()
        assertNotNull(shown)
        assertTrue(shown!!.external)
        assertEquals("ko", shown.language)
        assertEquals("auto", library.find(key)!!.settings.subtitle)
    }

    @Test
    fun `pref Off selects nothing and the CC toggle still shows a subtitle`() {
        val controller = FakeController().apply { addEmbedded("eng", isDefault = true, selected = true) }
        val subtitles = session(controller, savedLibrary(), SubtitleLanguagePreference.Off, listOf(sidecar("movie.ko.srt")))

        assertNull(controller.selectedSub())

        assertTrue(subtitles.toggle())
        assertNotNull(controller.selectedSub())
    }

    @Test
    fun `a saved track choice wins over the preference`() {
        val controller = FakeController().apply { addEmbedded("eng", isDefault = true, selected = false) }

        session(controller, savedLibrary(subtitle = "id:1"), SubtitleLanguagePreference.Korean, listOf(sidecar("movie.ko.srt")))

        assertEquals(1L, controller.selectedSub()?.id)
    }

    @Test
    fun `a saved off choice wins over the preference`() {
        val controller = FakeController().apply { addEmbedded("eng", isDefault = true, selected = false) }

        session(controller, savedLibrary(subtitle = "off"), SubtitleLanguagePreference.Korean, listOf(sidecar("movie.ko.srt")))

        assertNull(controller.selectedSub())
    }

    @Test
    fun `pref Auto shows the first sidecar as before`() {
        val controller = FakeController().apply { addEmbedded("eng", isDefault = true, selected = true) }

        session(
            controller,
            savedLibrary(),
            SubtitleLanguagePreference.Auto,
            listOf(sidecar("movie.ko.srt"), sidecar("movie.ja.srt")),
        )

        val shown = controller.selectedSub()
        assertNotNull(shown)
        assertTrue(shown!!.external)
        assertEquals("movie.ko.srt", File(shown.externalFilename!!).name)
    }

    @Test
    fun `pref Japanese falls back to an unknown-language sidecar`() {
        val controller = FakeController().apply { addEmbedded("eng", isDefault = true, selected = true) }

        session(controller, savedLibrary(), SubtitleLanguagePreference.Japanese, listOf(sidecar("movie.srt")))

        val shown = controller.selectedSub()
        assertNotNull(shown)
        assertTrue(shown!!.external)
        assertNull(shown.language)
    }

    @Test
    fun `local loading with pref Off hides the embedded track on the first playable tick`() {
        val controller = FakeController().apply { addEmbedded("eng", isDefault = true, selected = true) }
        val subtitles = SubtitleSession(controller, savedLibrary()) { SubtitleLanguagePreference.Off }
        subtitles.reset(key, videoUri, "movie.mkv")

        // Local files report playable before the asynchronous sidecar batch arrives.
        assertTrue(subtitles.onPlayable(becamePlayable = true))
        assertNull(controller.selectedSub())

        subtitles.offerInitial(listOf(sidecar("movie.ko.srt")))
        assertTrue(subtitles.onPlayable(becamePlayable = false))
        assertNull(controller.selectedSub())
    }

    @Test
    fun `a rescan that finds a preferred sidecar selects it after the empty first batch`() {
        val controller = FakeController().apply { addEmbedded("eng", isDefault = true, selected = true) }
        val subtitles = SubtitleSession(controller, savedLibrary()) { SubtitleLanguagePreference.Korean }
        subtitles.reset(key, videoUri, "movie.mkv")
        subtitles.offerInitial(emptyList())
        assertTrue(subtitles.onPlayable(becamePlayable = true))
        assertEquals("eng", controller.selectedSub()?.language)

        subtitles.offerRescan(listOf(sidecar("movie.ko.srt")))
        assertTrue(subtitles.onPlayable(becamePlayable = false))
        assertEquals("ko", controller.selectedSub()?.language)
    }

    @Test
    fun `a rescan finding no preferred language selects the first fresh sidecar`() {
        val controller = FakeController().apply { addEmbedded("eng", isDefault = true, selected = true) }
        val subtitles = SubtitleSession(controller, savedLibrary()) { SubtitleLanguagePreference.Korean }
        subtitles.reset(key, videoUri, "movie.mkv")
        subtitles.offerInitial(emptyList())
        assertTrue(subtitles.onPlayable(becamePlayable = true))

        subtitles.offerRescan(listOf(sidecar("movie.en.srt")))
        assertTrue(subtitles.onPlayable(becamePlayable = false))
        val shown = controller.selectedSub()
        assertNotNull(shown)
        assertTrue(shown!!.external)
        assertEquals("en", shown.language)
    }

    @Test
    fun `a remembered uri that is gone falls back to the preference`() {
        val controller = FakeController().apply { addEmbedded("eng", isDefault = true, selected = true) }
        val library = savedLibrary(subtitle = "uri:content://sub/movie.gone.srt")

        session(controller, library, SubtitleLanguagePreference.Japanese, listOf(sidecar("movie.ja.srt")))

        val shown = controller.selectedSub()
        assertNotNull(shown)
        assertTrue(shown!!.external)
        assertEquals("ja", shown.language)
        // The fallback is automatic, not a new saved choice.
        assertEquals("uri:content://sub/movie.gone.srt", library.find(key)!!.settings.subtitle)
    }

    @Test
    fun `the automatic pick is not stored and the remembered secondary never lands on it`() {
        val controller = FakeController().apply { addEmbedded("eng", isDefault = true, selected = true) }
        val library = savedLibrary(secondary = "uri:content://sub/movie.ko.srt")

        val subtitles = session(
            controller,
            library,
            SubtitleLanguagePreference.Korean,
            listOf(sidecar("movie.ko.srt")),
        )

        assertEquals("ko", controller.selectedSub()?.language)
        assertTrue(controller.tracks().none { it.secondary })
        assertEquals("uri:content://sub/movie.ko.srt", library.find(key)!!.settings.secondarySubtitle)
        assertEquals("auto", library.find(key)!!.settings.subtitle)
        // A later playable tick must not re-apply the preference or save it.
        subtitles.onPlayable(true)
        assertEquals("auto", library.find(key)!!.settings.subtitle)
    }

    /** Mirrors mpv's track list: sub-add appends an external track; select switches the primary one. */
    private class FakeController : PlaybackController {
        private var trackList = emptyList<MediaTrack>()
        private var nextId = 1L

        fun addEmbedded(language: String?, isDefault: Boolean = false, selected: Boolean = false) {
            trackList = trackList + MediaTrack(
                nextId++, "sub", "sub", language, selected, external = false, isDefault = isDefault,
            )
        }

        fun selectedSub(): MediaTrack? = trackList.firstOrNull { it.type == "sub" && it.selected }

        override fun load(uri: Uri): Result<Unit> = Result.success(Unit)

        override fun setPaused(paused: Boolean) {}

        override fun playbackStatus(): PlaybackStatus = PlaybackStatus.Playing

        override fun addSubtitle(uri: String, select: Boolean): Boolean {
            val name = uri.substringAfterLast('/')
            val track = MediaTrack(
                nextId++, "sub", name, TrackLabels.languageFromFilename(name), false,
                external = true, externalFilename = uri,
            )
            trackList = trackList + track
            if (select) selectTrack("sub", track.id)
            return true
        }

        override fun selectTrack(type: String, id: Long?): Boolean {
            trackList = trackList.map { if (it.type == type && !it.secondary) it.copy(selected = it.id == id) else it }
            return true
        }

        override fun selectSecondarySubtitle(id: Long?): Boolean {
            trackList = trackList.map { if (it.type == "sub") it.copy(secondary = id != null && it.id == id) else it }
            return true
        }

        override fun setOption(name: String, value: String): Boolean = true

        override fun tracks(): List<MediaTrack> = trackList
    }
}
