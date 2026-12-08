package app.dalbit.player.net

import android.net.Uri
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.Closeable
import java.nio.charset.Charset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class SmbPlaybackManagerTest {
    @Test
    fun `overlapping preparations cannot authenticate or bind concurrently`() = runBlocking {
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val secondEntered = java.util.concurrent.CountDownLatch(1)
        val counter = java.util.concurrent.atomic.AtomicInteger()
        val manager = SmbPlaybackManager(customCacheDir = tempFolder.newFolder(), serverPort = 18921,
            clientFactory = {
                val index = counter.incrementAndGet()
                object : SmbDataSource by mockDataSource, Closeable {
                    override fun getFileSize(path: String): Long {
                        if (index == 1) {
                            entered.countDown()
                            check(release.await(5, java.util.concurrent.TimeUnit.SECONDS))
                        } else secondEntered.countDown()
                        return 1000L
                    }
                    override fun close() {}
                }
            })
        val first = async(kotlinx.coroutines.Dispatchers.IO) {
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/conan.mkv"))
        }
        try {
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
            val second = async(kotlinx.coroutines.Dispatchers.IO) {
                manager.prepareSmbStream(Uri.parse("smb://nas/Storage/conan.mkv"))
            }
            try {
                org.junit.Assert.assertFalse("second preparation entered while first was blocked",
                    secondEntered.await(300, java.util.concurrent.TimeUnit.MILLISECONDS))
            } finally { release.countDown() }
            first.await()
            second.await()
            Unit
        } finally { release.countDown(); manager.stop() }
    }


    @get:Rule
    val tempFolder = TemporaryFolder()

    private val mockDataSource = object : SmbDataSource, Closeable {
        override fun getFileSize(path: String): Long = 1000L
        override fun readRange(path: String, start: Long, length: Long): ByteArray = ByteArray(length.toInt())
        override fun listSiblingFiles(path: String): List<String> = listOf("conan.mkv", "conan.smi")
        override fun readFile(path: String): ByteArray {
            val sampleSami = "<SAMI><BODY><SYNC Start=1000><P Class=KRCC>테스트 자막</BODY></SAMI>"
            return sampleSami.toByteArray(Charset.forName("CP949"))
        }
        override fun close() {}
    }

    @Test
    fun testPrepareSmbStreamAndSubtitles() = runBlocking {
        val cacheDir = tempFolder.newFolder("cache")
        val manager = SmbPlaybackManager(
            customCacheDir = cacheDir,
            serverPort = 18920,
            clientFactory = { mockDataSource }
        )

        val uri = Uri.parse("smb://NAS-IP/Storage/Anime/conan.mkv")
        val result = manager.prepareSmbStream(uri)

        assertTrue(result.streamUri.toString().startsWith("http://127.0.0.1:18920/stream?path="))
        assertEquals(1, result.subtitleFiles.size)
        assertEquals("conan.smi", result.subtitleFiles[0].name)
        assertTrue(result.subtitleFiles[0].readText(Charsets.UTF_8).contains("테스트 자막"))

        manager.stop()
    }
}
