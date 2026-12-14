package app.dalbit.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleSelectorTest {

    private fun sub(
        id: Long,
        language: String? = null,
        external: Boolean = false,
        codec: String? = null,
        forced: Boolean = false,
        isDefault: Boolean = false,
        secondary: Boolean = false,
    ) = MediaTrack(
        id = id, type = "sub", title = "", language = language, selected = false,
        external = external, codec = codec, forced = forced, isDefault = isDefault, secondary = secondary,
    )

    @Test
    fun `off and auto leave the file default alone`() {
        val tracks = listOf(sub(1, "ko"))
        assertEquals(SubtitleChoice.Off, SubtitleSelector.select(tracks, SubtitleLanguagePreference.Off))
        assertEquals(SubtitleChoice.KeepDefault, SubtitleSelector.select(tracks, SubtitleLanguagePreference.Auto))
    }

    @Test
    fun `external korean beats embedded korean`() {
        val tracks = listOf(sub(1, "ko"), sub(2, "kor", external = true))
        assertEquals(SubtitleChoice.Track(2), SubtitleSelector.select(tracks, SubtitleLanguagePreference.Korean))
    }

    @Test
    fun `non-forced korean beats forced korean`() {
        val tracks = listOf(sub(3, "ko", forced = true), sub(4, "ko"))
        assertEquals(SubtitleChoice.Track(4), SubtitleSelector.select(tracks, SubtitleLanguagePreference.Korean))
    }

    @Test
    fun `text korean beats bitmap korean`() {
        val tracks = listOf(
            sub(5, "ko", codec = "hdmv_pgs_subtitle", isDefault = true),
            sub(6, "ko", codec = "subrip"),
        )
        assertEquals(SubtitleChoice.Track(6), SubtitleSelector.select(tracks, SubtitleLanguagePreference.Korean))
    }

    @Test
    fun `region tags and three letter codes match the preference`() {
        val tracks = listOf(sub(7, "ja-JP"), sub(8, "kor"))
        assertEquals(SubtitleChoice.Track(8), SubtitleSelector.select(tracks, SubtitleLanguagePreference.Korean))
        assertEquals(SubtitleChoice.Track(7), SubtitleSelector.select(tracks, SubtitleLanguagePreference.Japanese))
    }

    @Test
    fun `unknown language falls back to the external track then the embedded one`() {
        val tracks = listOf(sub(9, null), sub(10, "und", external = true))
        assertEquals(SubtitleChoice.Track(10), SubtitleSelector.select(tracks, SubtitleLanguagePreference.Korean))
        val embeddedOnly = listOf(sub(9, null), sub(11, "und"))
        assertEquals(SubtitleChoice.Track(9), SubtitleSelector.select(embeddedOnly, SubtitleLanguagePreference.Korean))
    }

    @Test
    fun `other languages keep the file default`() {
        val tracks = listOf(sub(12, "ja"), sub(13, "eng", external = true))
        assertEquals(SubtitleChoice.KeepDefault, SubtitleSelector.select(tracks, SubtitleLanguagePreference.Korean))
    }

    @Test
    fun `secondary and non-subtitle tracks are ignored`() {
        val tracks = listOf(
            sub(14, "ko", secondary = true),
            MediaTrack(15, "audio", "Korean", "kor", true, false),
            MediaTrack(16, "video", "", null, true, false),
        )
        assertEquals(SubtitleChoice.KeepDefault, SubtitleSelector.select(tracks, SubtitleLanguagePreference.Korean))
        val withPrimary = tracks + sub(17, "ko")
        assertEquals(SubtitleChoice.Track(17), SubtitleSelector.select(withPrimary, SubtitleLanguagePreference.Korean))
    }

    @Test
    fun `preferences expose mpv values and normalized codes`() {
        assertEquals("", SubtitleLanguagePreference.Auto.mpvValue)
        assertNull(SubtitleLanguagePreference.Auto.isoCode)
        assertEquals("kor,ko", SubtitleLanguagePreference.Korean.mpvValue)
        assertEquals("ko", SubtitleLanguagePreference.Korean.isoCode)
        assertEquals("jpn,ja", SubtitleLanguagePreference.Japanese.mpvValue)
        assertEquals("ja", SubtitleLanguagePreference.Japanese.isoCode)
        assertEquals("eng,en", SubtitleLanguagePreference.English.mpvValue)
        assertEquals("en", SubtitleLanguagePreference.English.isoCode)
        assertEquals("", SubtitleLanguagePreference.Off.mpvValue)
        assertNull(SubtitleLanguagePreference.Off.isoCode)
    }
}
