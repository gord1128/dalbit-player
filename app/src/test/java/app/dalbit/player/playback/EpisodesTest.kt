package app.dalbit.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodesTest {
    private fun sorted(vararg names: String): List<String> = names.sortedWith(VideoFiles.naturalOrder)

    @Test
    fun `numbers sort by value`() {
        assertEquals(listOf("ep1.mkv", "ep2.mkv", "ep10.mkv"), sorted("ep10.mkv", "ep2.mkv", "ep1.mkv"))
    }

    @Test
    fun `order ignores case`() {
        assertEquals(listOf("a.mkv", "B.mkv", "c.mkv"), sorted("c.mkv", "B.mkv", "a.mkv"))
    }

    @Test
    fun `very long numbers compare without conversion`() {
        val shorter = "9".repeat(24)
        val longer = "9".repeat(25)
        assertEquals(listOf("ep$shorter.mkv", "ep$longer.mkv"), sorted("ep$longer.mkv", "ep$shorter.mkv"))
    }

    @Test
    fun `leading zeros still order by value`() {
        assertEquals(listOf("[자막] 02.mkv", "[자막] 10.mkv"), sorted("[자막] 10.mkv", "[자막] 02.mkv"))
    }

    // The order makes a comparator that treats fullwidth digits as numbers intransitive (it threw
    // from TimSort before the digit test was restricted to ASCII), while still mixed-script.
    @Test
    fun `mixed scripts and fullwidth digits sort without exception`() {
        val names = listOf(
            "10.mkv", "１.mkv", "ep29.mkv", "ep14.mkv", "ep26.mkv", "ep33.mkv", "가.mkv", "ep7.mkv",
            "ep9.mkv", "ep3.mkv", "ep23.mkv", "ep34.mkv", "ep15.mkv", "ep8.mkv", "ep36.mkv", "ep19.mkv",
            "ep25.mkv", "ep37.mkv", "ep6.mkv", "ep30.mkv", "ep18.mkv", "ep20.mkv", "ep24.mkv", "ep12.mkv",
            "ep17.mkv", "ep10.mkv", "ep13.mkv", "ep28.mkv", "ep4.mkv", "ep11.mkv", "ep2.mkv", "ep21.mkv",
            "ep1.mkv", "ep32.mkv", "ep22.mkv", "ep27.mkv", "ep35.mkv", "ep16.mkv", "ep31.mkv", "ep5.mkv",
        )

        val sorted = names.sortedWith(VideoFiles.naturalOrder)

        assertEquals(names.size, sorted.size)
        assertEquals(names.toSet(), sorted.toSet())
    }

    @Test
    fun `video detection needs a known extension after a dot`() {
        assertTrue(VideoFiles.isVideo("A.MKV"))
        assertTrue(VideoFiles.isVideo("show.ep01.m2ts"))
        assertFalse(VideoFiles.isVideo("mkv"))
        assertFalse(VideoFiles.isVideo("movie.txt"))
    }
}
