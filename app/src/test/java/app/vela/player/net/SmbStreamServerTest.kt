package app.vela.player.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbStreamServerTest {

    private val testFileBytes = ByteArray(1000) { it.toByte() }

    private val mockSmbClient = object : SmbDataSource {
        override fun getFileSize(path: String): Long = testFileBytes.size.toLong()

        override fun readRange(path: String, start: Long, length: Long): ByteArray {
            val s = start.toInt().coerceIn(0, testFileBytes.size)
            val len = length.toInt().coerceIn(0, testFileBytes.size - s)
            return testFileBytes.copyOfRange(s, s + len)
        }

        override fun listSiblingFiles(path: String): List<String> {
            return listOf(
                "Detective.Conan. MV-04.mkv",
                "Detective.Conan. MV-04.smi",
                "Detective.Conan. MV-04.srt"
            )
        }

        override fun readFile(path: String): ByteArray = testFileBytes
    }

    @Test
    fun testRangeRequestReturnsCorrectBytesAndHeaders() {
        val server = SmbStreamServer(mockSmbClient, port = 8920)
        val response = server.handleRangeRequest("/test.mkv", start = 100, end = 199)

        assertEquals(206, response.statusCode)
        assertEquals(100, response.contentLength)
        assertEquals("bytes 100-199/1000", response.contentRange)
        assertEquals(100, response.data.size)
        assertEquals(100.toByte(), response.data[0])
        assertEquals(199.toByte(), response.data[99])
    }

    @Test
    fun testStreamUrlGeneration() {
        val server = SmbStreamServer(mockSmbClient, port = 8920)
        val url = server.getStreamUrl("/anime/conan.mkv")
        assertTrue(url.startsWith("http://127.0.0.1:8920/stream?path="))
        assertTrue(url.contains("conan.mkv"))
    }

    @Test
    fun testFindMatchingSubtitle() {
        val server = SmbStreamServer(mockSmbClient, port = 8920)
        val subtitles = server.findMatchingSubtitles("/anime/Detective.Conan. MV-04.mkv")
        assertEquals(2, subtitles.size)
        assertTrue(subtitles.contains("Detective.Conan. MV-04.smi"))
        assertTrue(subtitles.contains("Detective.Conan. MV-04.srt"))
    }
}
