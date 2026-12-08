package app.dalbit.player.subtitles

import android.net.Uri
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class SidecarCacheTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var cache: SidecarCache
    private lateinit var fontsDirectory: File

    @Before
    fun setUp() {
        val root = tempFolder.newFolder("subtitles")
        fontsDirectory = File(tempFolder.root, "fonts")
        cache = SidecarCache(root, fontsDirectory)
    }

    private fun write(kind: String, source: String, name: String = "ep01.srt"): SidecarFile =
        cache.write(kind, source, Uri.parse(source), name, "자막".toByteArray(Charsets.UTF_8), Charsets.UTF_8)

    private fun stagingDirs(): List<File> =
        fontsDirectory.parentFile?.listFiles().orEmpty().filter { it.name.startsWith(fontsDirectory.name + ".staging") }

    @Test
    fun `same file name from different sources gets different folders`() {
        val first = write("local", "content://one/ep01.srt")
        val second = write("local", "content://two/ep01.srt")

        assertEquals("ep01.srt", first.file.name)
        assertEquals("ep01.srt", second.file.name)
        assertNotEquals(first.file.parentFile, second.file.parentFile)
        assertTrue(first.file.exists())
        assertTrue(second.file.exists())
    }

    @Test
    fun `clear removes only the requested kind`() {
        val local = write("local", "content://one/ep01.srt")
        val smb = write("smb", "smb://nas/Storage/ep01.srt")

        cache.clear("local")

        assertFalse(local.file.exists())
        assertTrue(smb.file.exists())
    }

    @Test
    fun `rewrite leaves no temp file and recreates a cleared folder`() {
        val subtitle = write("local", "content://one/ep01.srt")

        cache.rewrite(subtitle, "새 자막".toByteArray(Charsets.UTF_8), Charsets.UTF_8)
        assertEquals("새 자막", subtitle.file.readText())
        assertFalse(File(subtitle.file.parentFile, subtitle.file.name + ".tmp").exists())

        subtitle.file.parentFile!!.deleteRecursively()
        cache.rewrite(subtitle, "다시".toByteArray(Charsets.UTF_8), Charsets.UTF_8)
        assertTrue(subtitle.file.exists())
        assertEquals("다시", subtitle.file.readText())
    }

    @Test
    fun `empty font list clears staged fonts`() {
        cache.stageFonts(listOf(FontSource("A.ttf", 3) { "abc".byteInputStream() }))
        assertTrue(File(fontsDirectory, "A.ttf").exists())

        cache.stageFonts(emptyList())

        assertTrue(fontsDirectory.listFiles().orEmpty().isEmpty())
        assertTrue(stagingDirs().isEmpty())
    }

    @Test
    fun `unchanged font set is not reopened`() {
        val opens = AtomicInteger()
        fun font() = FontSource("A.ttf", 3) {
            opens.incrementAndGet()
            "abc".byteInputStream()
        }

        cache.stageFonts(listOf(font()))
        assertEquals(1, opens.get())

        cache.stageFonts(listOf(font()))
        assertEquals(1, opens.get())
        assertEquals("abc", File(fontsDirectory, "A.ttf").readText())
        assertTrue(stagingDirs().isEmpty())
    }

    @Test
    fun `denied commit leaves the previous fonts in place`() {
        cache.stageFonts(listOf(FontSource("A.ttf", 3) { "abc".byteInputStream() }))
        val opens = AtomicInteger()

        cache.stageFonts(
            listOf(FontSource("B.ttf", 3) { opens.incrementAndGet(); "xyz".byteInputStream() }),
            shouldCommit = { false },
        )

        assertEquals(listOf("A.ttf"), fontsDirectory.listFiles().orEmpty().map { it.name })
        assertEquals(1, opens.get())
        assertTrue(stagingDirs().isEmpty())
    }
}
