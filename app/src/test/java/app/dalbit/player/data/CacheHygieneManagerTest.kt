package app.dalbit.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CacheHygieneManagerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `evicts oldest files when exceeding maximum size`() {
        val cacheDir = tempFolder.newFolder("cache")
        val file1 = File(cacheDir, "sub1.srt").apply {
            writeBytes(ByteArray(60 * 1024))
            setLastModified(1000L)
        }
        val file2 = File(cacheDir, "sub2.srt").apply {
            writeBytes(ByteArray(60 * 1024))
            setLastModified(2000L)
        }

        // Limit 100KB -> file1 (oldest, 60KB) should be deleted, file2 remains
        val manager = CacheHygieneManager(cacheDir, maxSizeBytes = 100L * 1024L)
        val freed = manager.enforceLimit()

        assertEquals(60L * 1024L, freed)
        assertFalse(file1.exists())
        assertTrue(file2.exists())
    }

    @Test
    fun `does not evict active playing files even if oldest`() {
        val cacheDir = tempFolder.newFolder("cache")
        val file1 = File(cacheDir, "active.srt").apply {
            writeBytes(ByteArray(60 * 1024))
            setLastModified(1000L)
        }
        val file2 = File(cacheDir, "other.srt").apply {
            writeBytes(ByteArray(60 * 1024))
            setLastModified(2000L)
        }

        val manager = CacheHygieneManager(cacheDir, maxSizeBytes = 100L * 1024L)
        val freed = manager.enforceLimit(activeFiles = setOf(file1))

        assertEquals(60L * 1024L, freed)
        assertTrue(file1.exists())
        assertFalse(file2.exists())
    }
}
