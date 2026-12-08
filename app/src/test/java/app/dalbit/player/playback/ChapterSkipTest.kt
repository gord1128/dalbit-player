package app.dalbit.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterSkipTest {

    private fun chapter(title: String, startSeconds: Double) = MediaChapter(title, startSeconds)

    @Test
    fun `opening title variants are recognized`() {
        for (title in listOf("OP", "Opening 1", "[OP]")) {
            val chapters = listOf(chapter(title, 0.0), chapter("Part A", 90.0))

            val target = ChapterSkip.findOpening(chapters, 1440.0)

            assertEquals("오프닝 건너뛰기", target?.label)
            assertEquals(0.0, target!!.startSeconds, 0.0)
            assertEquals(90.0, target.endSeconds, 0.0)
        }
    }

    @Test
    fun `similar words are not openings`() {
        val chapters = listOf(
            chapter("Stop", 0.0),
            chapter("Hope", 60.0),
            chapter("Shop", 120.0),
            chapter("Part A", 180.0),
        )

        assertNull(ChapterSkip.findOpening(chapters, 1440.0))
    }

    @Test
    fun `an opening longer than three minutes is not skipped`() {
        val chapters = listOf(chapter("OP", 0.0), chapter("Part A", 200.0))
        assertNull(ChapterSkip.findOpening(chapters, 1440.0))

        val withShortOpening = listOf(chapter("Chapter 1", 0.0), chapter("OP", 60.0), chapter("Part A", 150.0))
        assertEquals(60.0, ChapterSkip.findOpening(withShortOpening, 1440.0)!!.startSeconds, 0.0)
    }

    @Test
    fun `nameless chapters with two candidates are left alone`() {
        val chapters = listOf(chapter("Chapter 1", 0.0), chapter("Chapter 2", 90.0), chapter("Chapter 3", 180.0))

        assertNull(ChapterSkip.findOpening(chapters, 1500.0))
    }

    @Test
    fun `nameless chapters with a single candidate are skipped`() {
        val chapters = listOf(chapter("Chapter 1", 0.0), chapter("Chapter 2", 95.0), chapter("Chapter 3", 1500.0))

        val target = ChapterSkip.findOpening(chapters, 1500.0)

        assertEquals(0.0, target!!.startSeconds, 0.0)
        assertEquals(95.0, target.endSeconds, 0.0)
    }

    @Test
    fun `generic titles still allow the fallback`() {
        val chapters = listOf(chapter("챕터 1", 0.0), chapter("00:01:35", 95.0), chapter("00:25:00", 1500.0))

        val target = ChapterSkip.findOpening(chapters, 1500.0)

        assertEquals(0.0, target!!.startSeconds, 0.0)
        assertEquals(95.0, target.endSeconds, 0.0)
    }

    @Test
    fun `a titled chapter disables the fallback`() {
        val chapters = listOf(chapter("", 0.0), chapter("아방", 95.0), chapter("", 1500.0))

        assertNull(ChapterSkip.findOpening(chapters, 1500.0))
    }

    @Test
    fun `the fallback needs an episode length`() {
        val chapters = listOf(chapter("", 0.0), chapter("", 95.0), chapter("", 5400.0))

        assertNull(ChapterSkip.findOpening(chapters, 5400.0))
    }

    @Test
    fun `the last chapter needs a known duration`() {
        val chapters = listOf(chapter("Part A", 0.0), chapter("OP", 600.0))
        assertNull(ChapterSkip.findOpening(chapters, null))

        val withDuration = chapters + chapter("Part B", 690.0)
        assertEquals(600.0, ChapterSkip.findOpening(withDuration, 1440.0)!!.startSeconds, 0.0)
    }

    @Test
    fun `the chip window ends two seconds before the chapter does`() {
        val target = SkipTarget("오프닝 건너뛰기", 90.0, 180.0)

        assertNull(ChapterSkip.activeAt(target, 89.9))
        assertEquals(target, ChapterSkip.activeAt(target, 90.0))
        assertEquals(target, ChapterSkip.activeAt(target, 177.999))
        assertNull(ChapterSkip.activeAt(target, 178.0))
        assertNull(ChapterSkip.activeAt(target, 180.0))
        assertNull(ChapterSkip.activeAt(null, 100.0))
    }
}
