package app.dalbit.player.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PlayerTitleTest {

    @Test
    fun `episode code leads the second line and the series leads the first`() {
        val title = playerTitleLines("S01E02.mkv", "명건 나스 · mono / Season 01 (2025)")

        assertEquals("mono", title.title)
        assertEquals("S01E02 · Season 01 (2025)", title.subtitle)
        assertFalse(title.title.contains(".mkv"))
        assertFalse(title.subtitle.contains("/"))
    }

    @Test
    fun `trailing episode code is split from the series title`() {
        val title = playerTitleLines("mono (2025) - S01E02.mkv", "명건 나스 · mono (2025)")

        assertEquals("mono (2025)", title.title)
        assertEquals("S01E02", title.subtitle)
    }

    @Test
    fun `plain movie drops the extension and keeps the location on the second line`() {
        val title = playerTitleLines("은빛 날개의 마술사.mkv", "명건 나스 · Conan")

        assertEquals("은빛 날개의 마술사", title.title)
        assertEquals("명건 나스 · Conan", title.subtitle)
    }

    @Test
    fun `local file falls back to the device label`() {
        val title = playerTitleLines("1437", "이 기기")

        assertEquals("1437", title.title)
        assertEquals("이 기기", title.subtitle)
    }

    @Test
    fun `episode first label only reorders labels that carry an episode code`() {
        assertEquals("S01E02", episodeFirstLabel("S01E02"))
        assertEquals("S01E02 · Season 01 (2025)", episodeFirstLabel("Season 01 (2025) · S01E02"))
        assertEquals("명건 나스 · mono", episodeFirstLabel("명건 나스 · mono"))
    }
}
