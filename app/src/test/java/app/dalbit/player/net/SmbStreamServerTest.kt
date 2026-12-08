package app.dalbit.player.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Socket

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

    private data class HttpResponse(
        val statusCode: Int,
        val headers: Map<String, String>,
        val bodyStream: InputStream
    )

    private fun readResponse(input: InputStream): HttpResponse {
        val headerBytes = ByteArrayOutputStream()
        var match = 0
        val crlf2 = byteArrayOf(13.toByte(), 10.toByte(), 13.toByte(), 10.toByte())
        while (true) {
            val b = input.read()
            if (b < 0) break
            headerBytes.write(b)
            if (b.toByte() == crlf2[match]) {
                match++
                if (match == 4) break
            } else {
                match = if (b.toByte() == crlf2[0]) 1 else 0
            }
        }
        val headerText = headerBytes.toString(Charsets.ISO_8859_1.name())
        val lines = headerText.lines()
        val statusLine = lines.firstOrNull() ?: ""
        val statusCode = statusLine.split(" ").getOrNull(1)?.toIntOrNull() ?: -1
        val headers = mutableMapOf<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            if (line.isBlank()) continue
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                headers[key] = value
            }
        }
        return HttpResponse(statusCode, headers, input)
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

    @Test
    fun testStreamingLargeVirtualFileWithChunks() {
        val threeGiB = 3L * 1024 * 1024 * 1024
        val maxChunkLimit = 256 * 1024L

        val largeDataSource = object : SmbDataSource {
            override fun getFileSize(path: String): Long = threeGiB

            override fun readRange(path: String, start: Long, length: Long): ByteArray {
                require(length <= maxChunkLimit) {
                    "Requested chunk exceeds 256KiB limit: length=" + length
                }
                val count = length.toInt()
                return ByteArray(count) { ((start + it) % 256).toByte() }
            }

            override fun listSiblingFiles(path: String): List<String> = emptyList()
            override fun readFile(path: String): ByteArray = error("Should not read 3GiB fully")
        }

        val server = SmbStreamServer(largeDataSource, port = 0)
        server.start()
        try {
            val port = server.port
            Socket("127.0.0.1", port).use { socket ->
                socket.soTimeout = 3000
                val out = socket.getOutputStream()
                val request = listOf(
                    "GET /stream?path=large.mkv HTTP/1.1",
                    "Host: 127.0.0.1",
                    "Range: bytes=0-",
                    "Connection: close",
                    "",
                    ""
                ).joinToString("" + 13.toChar() + 10.toChar())
                out.write(request.toByteArray(Charsets.UTF_8))
                out.flush()

                val resp = readResponse(socket.getInputStream())
                assertEquals(206, resp.statusCode)
                assertEquals("bytes 0-" + (threeGiB - 1) + "/" + threeGiB, resp.headers["content-range"])

                val buffer = ByteArray(8192)
                var bytesRead = 0
                while (bytesRead < 8192) {
                    val r = resp.bodyStream.read(buffer, bytesRead, 8192 - bytesRead)
                    if (r < 0) break
                    bytesRead += r
                }
                assertEquals(8192, bytesRead)
                for (i in 0 until 8192) {
                    assertEquals((i % 256).toByte(), buffer[i])
                }
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun testSingleByteRangeRequest() {
        val threeGiB = 3L * 1024 * 1024 * 1024
        val largeDataSource = object : SmbDataSource {
            override fun getFileSize(path: String): Long = threeGiB
            override fun readRange(path: String, start: Long, length: Long): ByteArray {
                require(length <= 256 * 1024L)
                return ByteArray(length.toInt()) { ((start + it) % 256).toByte() }
            }
            override fun listSiblingFiles(path: String): List<String> = emptyList()
            override fun readFile(path: String): ByteArray = error("N/A")
        }

        val server = SmbStreamServer(largeDataSource, port = 0)
        server.start()
        try {
            Socket("127.0.0.1", server.port).use { socket ->
                socket.soTimeout = 3000
                val out = socket.getOutputStream()
                val request = listOf(
                    "GET /stream?path=large.mkv HTTP/1.1",
                    "Host: 127.0.0.1",
                    "Range: bytes=0-0",
                    "Connection: close",
                    "",
                    ""
                ).joinToString("" + 13.toChar() + 10.toChar())
                out.write(request.toByteArray(Charsets.UTF_8))
                out.flush()

                val resp = readResponse(socket.getInputStream())
                assertEquals(206, resp.statusCode)
                assertEquals("bytes 0-0/" + threeGiB, resp.headers["content-range"])
                assertEquals("1", resp.headers["content-length"])

                val byteVal = resp.bodyStream.read()
                assertEquals(0, byteVal)
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun testUnsatisfiableRangeReturns416() {
        val threeGiB = 3L * 1024 * 1024 * 1024
        val largeDataSource = object : SmbDataSource {
            override fun getFileSize(path: String): Long = threeGiB
            override fun readRange(path: String, start: Long, length: Long): ByteArray = ByteArray(0)
            override fun listSiblingFiles(path: String): List<String> = emptyList()
            override fun readFile(path: String): ByteArray = error("N/A")
        }

        val server = SmbStreamServer(largeDataSource, port = 0)
        server.start()
        try {
            Socket("127.0.0.1", server.port).use { socket ->
                socket.soTimeout = 3000
                val out = socket.getOutputStream()
                val request = listOf(
                    "GET /stream?path=large.mkv HTTP/1.1",
                    "Host: 127.0.0.1",
                    "Range: bytes=" + threeGiB + "-",
                    "Connection: close",
                    "",
                    ""
                ).joinToString("" + 13.toChar() + 10.toChar())
                out.write(request.toByteArray(Charsets.UTF_8))
                out.flush()

                val resp = readResponse(socket.getInputStream())
                assertEquals(416, resp.statusCode)
                assertEquals("bytes */" + threeGiB, resp.headers["content-range"])
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun testFullGetReturns200() {
        val server = SmbStreamServer(mockSmbClient, port = 0)
        server.start()
        try {
            Socket("127.0.0.1", server.port).use { socket ->
                socket.soTimeout = 3000
                val out = socket.getOutputStream()
                val request = listOf(
                    "GET /stream?path=test.mkv HTTP/1.1",
                    "Host: 127.0.0.1",
                    "Connection: close",
                    "",
                    ""
                ).joinToString("" + 13.toChar() + 10.toChar())
                out.write(request.toByteArray(Charsets.UTF_8))
                out.flush()

                val resp = readResponse(socket.getInputStream())
                assertEquals(200, resp.statusCode)
                assertEquals("1000", resp.headers["content-length"])

                val body = ByteArray(1000)
                var total = 0
                while (total < 1000) {
                    val r = resp.bodyStream.read(body, total, 1000 - total)
                    if (r < 0) break
                    total += r
                }
                assertEquals(1000, total)
            }
        } finally {
            server.stop()
        }
    }
}
