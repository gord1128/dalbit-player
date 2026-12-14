package app.dalbit.player.net

import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaRelocatorTest {

    @Test
    fun `renamed series and season folders are found by episode token`() = runBlocking {
        val tree = FakeTree(
            listOf(
                "01_Anime_Series/mono (2025) [tvdbid-447925]/Season 01/mono (2025) - S01E01.mkv",
                "01_Anime_Series/mono (2025) [tvdbid-447925]/Season 01/mono (2025) - S01E02.mkv",
                "01_Anime_Series/other series (2024)/Season 01/other series - S01E01.mkv",
            )
        )

        val outcome = MediaRelocator.relocate("01_Anime_Series/mono/S01E01.mkv", tree.list)

        assertEquals(
            RelocationOutcome.Found(
                "01_Anime_Series/mono (2025) [tvdbid-447925]/Season 01/mono (2025) - S01E01.mkv"
            ),
            outcome
        )
    }

    @Test
    fun `year moved out of the series folder is found in the season folder`() = runBlocking {
        val tree = FakeTree(
            listOf("01_Anime_Series/결혼한다는 게 정말인가요/Season 01 (2024)/S01E01.mkv")
        )

        val outcome = MediaRelocator.relocate(
            "01_Anime_Series/결혼한다는 게 정말인가요 (2024) [tvdbid-433584]/Season 01/S01E01.mkv",
            tree.list
        )

        assertEquals(
            RelocationOutcome.Found("01_Anime_Series/결혼한다는 게 정말인가요/Season 01 (2024)/S01E01.mkv"),
            outcome
        )
    }

    @Test
    fun `a different episode is not accepted and the surviving ancestor is reported`() = runBlocking {
        val tree = FakeTree(
            listOf("01_Anime_Series/mono (2025) [tvdbid-447925]/Season 01/mono (2025) - S01E02.mkv")
        )

        val outcome = MediaRelocator.relocate("01_Anime_Series/mono/S01E01.mkv", tree.list)

        assertEquals(RelocationOutcome.NotFound("01_Anime_Series"), outcome)
    }

    @Test
    fun `two same extension candidates are ambiguous`() = runBlocking {
        val tree = FakeTree(
            listOf(
                "01_Anime_Series/X/X - S01E01 (TV).mkv",
                "01_Anime_Series/X/X - S01E01 (BD).mkv",
            )
        )

        val outcome = MediaRelocator.relocate("01_Anime_Series/X/S01E01.mkv", tree.list)

        assertEquals(RelocationOutcome.Ambiguous("01_Anime_Series/X"), outcome)
    }

    @Test
    fun `the original extension breaks a tie between candidates`() = runBlocking {
        val tree = FakeTree(
            listOf(
                "01_Anime_Series/X/X - S01E01.mp4",
                "01_Anime_Series/X/X - S01E01.mkv",
            )
        )

        val outcome = MediaRelocator.relocate("01_Anime_Series/X/S01E01.mkv", tree.list)

        assertEquals(RelocationOutcome.Found("01_Anime_Series/X/X - S01E01.mkv"), outcome)
    }

    @Test
    fun `a non missing io failure aborts after one listing`() = runBlocking {
        val tree = FakeTree(emptyList())
        tree.failure = IOException("connection reset")

        val outcome = MediaRelocator.relocate("01_Anime_Series/mono/S01E01.mkv", tree.list)

        assertTrue(outcome is RelocationOutcome.Aborted)
        assertEquals(IOException::class.java, (outcome as RelocationOutcome.Aborted).error.javaClass)
        assertEquals(1, tree.listCalls)
    }

    @Test
    fun `listings never exceed the budget`() = runBlocking {
        val tree = FakeTree(emptyList())

        val outcome = MediaRelocator.relocate(
            "a/b/c/d/S01E01.mkv",
            tree.list,
            RelocationBudget(maxListCalls = 3)
        )

        assertEquals(RelocationOutcome.NotFound(null), outcome)
        assertEquals(3, tree.listCalls)
    }

    @Test
    fun `a renamed file in the same folder is found`() = runBlocking {
        val tree = FakeTree(listOf("01_Anime_Series/mono/mono - S01E01.mkv"))

        val outcome = MediaRelocator.relocate("01_Anime_Series/mono/S01E01.mkv", tree.list)

        assertEquals(RelocationOutcome.Found("01_Anime_Series/mono/mono - S01E01.mkv"), outcome)
    }

    @Test
    fun `equals style id tags do not stop the renamed folder match`() = runBlocking {
        val tree = FakeTree(
            listOf(
                "01_Anime_Series/mono (2025) [tvdbid=447925]/Season 01/mono (2025) - S01E01.mkv"
            )
        )

        val outcome = MediaRelocator.relocate("01_Anime_Series/mono/S01E01.mkv", tree.list)

        assertEquals(
            RelocationOutcome.Found(
                "01_Anime_Series/mono (2025) [tvdbid=447925]/Season 01/mono (2025) - S01E01.mkv"
            ),
            outcome
        )
    }

    @Test
    fun `an unknown season does not match an episode in a multi season layout`() = runBlocking {
        val tree = FakeTree(
            listOf(
                "01_Anime_Series/mono/01.mkv",
                "01_Anime_Series/mono/Season 01/mono - S01E02.mkv",
            )
        )

        val outcome = MediaRelocator.relocate("01_Anime_Series/mono/S02E01.mkv", tree.list)

        assertEquals(RelocationOutcome.NotFound("01_Anime_Series/mono"), outcome)
    }

    @Test
    fun `a surviving season folder keeps the season number of the file inside`() = runBlocking {
        val tree = FakeTree(
            listOf(
                "01_Anime_Series/mono/01.mkv",
                "01_Anime_Series/mono/Season 01/mono - 01.mkv",
            )
        )

        val outcome = MediaRelocator.relocate("01_Anime_Series/mono/Season 01/01.mkv", tree.list)

        assertEquals(
            RelocationOutcome.Found("01_Anime_Series/mono/Season 01/mono - 01.mkv"),
            outcome
        )
    }

    @Test
    fun `a single season layout accepts a root file without a season`() = runBlocking {
        val tree = FakeTree(listOf("01_Anime_Series/mono/mono - 01.mkv"))

        val outcome = MediaRelocator.relocate("01_Anime_Series/mono/S01E01.mkv", tree.list)

        assertEquals(RelocationOutcome.Found("01_Anime_Series/mono/mono - 01.mkv"), outcome)
    }

    @Test
    fun `folders that normalize to nothing never match each other`() = runBlocking {
        val tree = FakeTree(listOf("01_Anime_Series/(2025)/S01E01.mkv"))

        val outcome = MediaRelocator.relocate("01_Anime_Series/(2024)/S01E01.mkv", tree.list)

        assertEquals(RelocationOutcome.NotFound("01_Anime_Series"), outcome)
    }

    @Test
    fun `file stems that normalize to nothing never match each other`() = runBlocking {
        val tree = FakeTree(listOf("01_Anime_Series/mono/[720p].mkv"))

        val outcome = MediaRelocator.relocate("01_Anime_Series/mono/[1080p].mkv", tree.list)

        assertEquals(RelocationOutcome.NotFound("01_Anime_Series/mono"), outcome)
    }

    @Test
    fun `folder normalization drops id tags years and punctuation`() {
        assertEquals("mono", normalizeFolderName("mono (2025) [tvdbid-447925]"))
        assertEquals("mono", normalizeFolderName("mono [tvdbid=447925]"))
        assertEquals("mono", normalizeFolderName("mono [malid-123]"))
        assertEquals("mono", normalizeFolderName("mono [anidbid=42]"))
        assertEquals("mono", normalizeFolderName("Mono"))
        assertEquals("x y z", normalizeFolderName("X_Y-Z"))
    }

    @Test
    fun `season folders accept a trailing year`() {
        assertEquals(1, parseSeasonFolder("Season 01 (2024)"))
        assertEquals(0, parseSeasonFolder("Specials"))
        assertNull(parseSeasonFolder("mono"))
    }

    @Test
    fun `episode tokens cover season and episode forms`() {
        assertEquals(1 to 1, extractEpisodeToken("S01E01.mkv", null))
        assertEquals(2 to 5, extractEpisodeToken("show - 05.mkv", 2))
    }
}

private class FakeTree(paths: List<String>) {

    private val children = HashMap<String, MutableList<SmbEntry>>().apply { put("", mutableListOf()) }

    var listCalls = 0
        private set

    var failure: Throwable? = null

    init {
        for (path in paths) add(path)
    }

    private fun add(path: String) {
        val segments = path.split('/')
        var dir = ""
        for (index in 0 until segments.lastIndex) {
            val name = segments[index]
            val entries = children.getOrPut(dir) { mutableListOf() }
            if (entries.none { it.isDirectory && it.name == name }) {
                entries += SmbEntry(name, isDirectory = true, size = 0L)
            }
            dir = if (dir.isEmpty()) name else "$dir/$name"
            children.getOrPut(dir) { mutableListOf() }
        }
        children.getOrPut(dir) { mutableListOf() } += SmbEntry(segments.last(), isDirectory = false, size = 1000L)
    }

    val list: (String) -> List<SmbEntry> = { dir ->
        listCalls++
        failure?.let { throw it }
        children[dir]?.toList() ?: throw FileNotFoundException(dir)
    }
}
