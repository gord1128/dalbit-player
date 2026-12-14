package app.dalbit.player.net

import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMBApiException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.Socket
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class SmbStreamServerTest {

    private val token = "0123456789abcdef0123456789abcdef"
    private val host = "nas"
    private val share = "Storage"

    private val movieBytes = ByteArray(1000) { it.toByte() }

    private class FakeReader(
        private val bytes: ByteArray,
        private val maxChunk: Int,
        private val onClose: () -> Unit
    ) : SmbReader {
        override val size: Long = bytes.size.toLong()

        override fun read(offset: Long, buffer: ByteArray, length: Int): Int {
            if (offset >= bytes.size) return -1
            val count = minOf(length, bytes.size - offset.toInt(), maxChunk)
            if (count <= 0) return -1
            System.arraycopy(bytes, offset.toInt(), buffer, 0, count)
            return count
        }

        override fun close() {
            onClose()
        }
    }

    private class FakeDataSource(
        private val files: Map<String, ByteArray>,
        private val maxChunk: Int = Int.MAX_VALUE,
        private val sizeError: Exception? = null,
        private val openError: Exception? = null
    ) : SmbDataSource {

        val requestedPaths = CopyOnWriteArrayList<String>()
        val opened = AtomicInteger()
        val closed = AtomicInteger()
        val sizeCalls = AtomicInteger()

        override fun getFileSize(path: String): Long {
            sizeCalls.incrementAndGet()
            sizeError?.let { throw it }
            requestedPaths.add(path)
            return bytesFor(path).size.toLong()
        }

        override fun readRange(path: String, start: Long, length: Long): ByteArray {
            val bytes = bytesFor(path)
            val from = start.toInt().coerceIn(0, bytes.size)
            val count = length.toInt().coerceAtMost(bytes.size - from)
            return bytes.copyOfRange(from, from + count)
        }

        override fun list(directory: String): List<SmbEntry> = emptyList()

        override fun readFile(path: String, limit: Long): ByteArray = bytesFor(path)

        override fun openReader(path: String): SmbReader {
            opened.incrementAndGet()
            openError?.let { throw it }
            requestedPaths.add(path)
            return FakeReader(bytesFor(path), maxChunk) { closed.incrementAndGet() }
        }

        override fun close() {}

        private fun bytesFor(path: String): ByteArray {
            return files[path] ?: throw SMBApiException(
                NtStatus.STATUS_OBJECT_NAME_NOT_FOUND.value,
                SMB2MessageCommandCode.SMB2_READ,
                RuntimeException("missing $path")
            )
        }
    }

    private data class Response(
        val status: Int,
        val headers: Map<String, String>,
        val body: ByteArray
    )

    private fun newServer(dataSource: SmbDataSource, listenPort: Int = 0): SmbStreamServer {
        val server = SmbStreamServer(dataSource, listOf(host, share), token, listenPort)
        server.start()
        return server
    }

    private fun pathFor(relativePath: String): String {
        val segments = relativePath.split('/').filter { it.isNotEmpty() }
        return "/$token/$host/$share/" + segments.joinToString("/")
    }

    private fun request(
        server: SmbStreamServer,
        method: String,
        path: String,
        range: String? = null
    ): Response {
        Socket("127.0.0.1", server.port).use { socket ->
            socket.soTimeout = 5000
            val builder = StringBuilder()
            builder.append(method).append(' ').append(path).append(" HTTP/1.1\r\n")
            builder.append("Host: 127.0.0.1\r\n")
            if (range != null) builder.append("Range: ").append(range).append("\r\n")
            builder.append("Connection: close\r\n\r\n")
            socket.getOutputStream().apply {
                write(builder.toString().toByteArray(Charsets.US_ASCII))
                flush()
            }

            val input = socket.getInputStream()
            val (status, headers) = readHeaders(input)
            return Response(status, headers, readAll(input))
        }
    }

    private fun readHeaders(input: InputStream): Pair<Int, Map<String, String>> {
        val headerBytes = ByteArrayOutputStream()
        val pattern = byteArrayOf(13, 10, 13, 10)
        var match = 0
        while (true) {
            val b = input.read()
            if (b < 0) break
            headerBytes.write(b)
            if (b.toByte() == pattern[match]) {
                match++
                if (match == 4) break
            } else {
                match = if (b.toByte() == pattern[0]) 1 else 0
            }
        }

        val lines = headerBytes.toString(Charsets.ISO_8859_1.name()).split("\r\n")
        val status = lines.firstOrNull()?.split(' ')?.getOrNull(1)?.toIntOrNull() ?: -1
        val headers = HashMap<String, String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
        }
        return status to headers
    }

    private fun readAll(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun awaitTrue(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(20)
        }
        assertTrue("Condition was not met within $timeoutMs ms", condition())
    }

    @Test
    fun headMatchesGetHeadersWithoutOpeningReader() {
        val fake = FakeDataSource(mapOf("movie.mkv" to movieBytes))
        val server = newServer(fake)
        try {
            val get = request(server, "GET", pathFor("movie.mkv"), "bytes=10-19")
            val head = request(server, "HEAD", pathFor("movie.mkv"), "bytes=10-19")

            assertEquals(206, get.status)
            assertEquals(get.status, head.status)
            assertEquals(get.headers["content-length"], head.headers["content-length"])
            assertEquals(get.headers["content-range"], head.headers["content-range"])
            assertEquals(get.headers["content-type"], head.headers["content-type"])
            assertEquals("10", head.headers["content-length"])
            assertEquals("bytes 10-19/1000", head.headers["content-range"])
            assertTrue(head.body.isEmpty())
            assertArrayEquals(movieBytes.copyOfRange(10, 20), get.body)
            assertEquals(1, fake.opened.get())
            assertEquals(1, fake.closed.get())
        } finally {
            server.stop()
        }
    }

    @Test
    fun rangeRequestsCoverOpenEndedSuffixAndUnsatisfiable() {
        val fake = FakeDataSource(mapOf("movie.mkv" to movieBytes))
        val server = newServer(fake)
        try {
            val full = request(server, "GET", pathFor("movie.mkv"), "bytes=0-")
            assertEquals(206, full.status)
            assertEquals("bytes 0-999/1000", full.headers["content-range"])
            assertEquals("1000", full.headers["content-length"])
            assertArrayEquals(movieBytes, full.body)

            val suffix = request(server, "GET", pathFor("movie.mkv"), "bytes=-50")
            assertEquals(206, suffix.status)
            assertEquals("bytes 950-999/1000", suffix.headers["content-range"])
            assertEquals("50", suffix.headers["content-length"])
            assertArrayEquals(movieBytes.copyOfRange(950, 1000), suffix.body)

            val outside = request(server, "GET", pathFor("movie.mkv"), "bytes=1000-")
            assertEquals(416, outside.status)
            assertEquals("bytes */1000", outside.headers["content-range"])
            assertEquals("0", outside.headers["content-length"])
            assertTrue(outside.body.isEmpty())
        } finally {
            server.stop()
        }
    }

    @Test
    fun shortReadsStillDeliverEveryByte() {
        val data = ByteArray(100_000) { (it * 31 % 251).toByte() }
        val fake = FakeDataSource(mapOf("large.mkv" to data), maxChunk = 17 * 1024)
        val server = newServer(fake)
        try {
            val response = request(server, "GET", pathFor("large.mkv"), "bytes=0-")
            assertEquals(206, response.status)
            assertEquals("100000", response.headers["content-length"])
            assertArrayEquals(data, response.body)
            assertEquals(1, fake.opened.get())
            assertEquals(1, fake.closed.get())
        } finally {
            server.stop()
        }
    }

    @Test
    fun oneReaderPerRequestAndReaderClosedOnDisconnect() {
        val fake = FakeDataSource(mapOf("movie.mkv" to movieBytes))
        val server = newServer(fake)
        try {
            val first = request(server, "GET", pathFor("movie.mkv"))
            val second = request(server, "GET", pathFor("movie.mkv"), "bytes=0-99")
            assertEquals(200, first.status)
            assertEquals(206, second.status)
            assertEquals(2, fake.opened.get())
            assertEquals(2, fake.closed.get())
        } finally {
            server.stop()
        }

        val bigBytes = ByteArray(16 * 1024 * 1024) { (it % 251).toByte() }
        val disconnectFake = FakeDataSource(mapOf("big.mkv" to bigBytes), maxChunk = 64 * 1024)
        val disconnectServer = newServer(disconnectFake)
        try {
            Socket("127.0.0.1", disconnectServer.port).use { socket ->
                socket.soTimeout = 5000
                socket.getOutputStream().apply {
                    write(("GET " + pathFor("big.mkv") + " HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n").toByteArray(Charsets.US_ASCII))
                    flush()
                }
                val input = socket.getInputStream()
                readHeaders(input)
                input.read(ByteArray(1024))
            }
            awaitTrue(5000) { disconnectFake.closed.get() == 1 }
            assertEquals(1, disconnectFake.opened.get())
        } finally {
            disconnectServer.stop()
        }
    }

    @Test
    fun rejectsWrongTokenHostShareAndParentSegments() {
        val fake = FakeDataSource(mapOf("movie.mkv" to movieBytes))
        val server = newServer(fake)
        try {
            val wrongToken = request(server, "GET", "/ffffffffffffffffffffffffffffffff/$host/$share/movie.mkv")
            assertEquals(403, wrongToken.status)

            val wrongHost = request(server, "GET", "/$token/other/$share/movie.mkv")
            assertEquals(403, wrongHost.status)

            val wrongShare = request(server, "GET", "/$token/$host/Other/movie.mkv")
            assertEquals(403, wrongShare.status)

            val parent = request(server, "GET", "/$token/$host/$share/../movie.mkv")
            assertEquals(400, parent.status)

            val encodedParent = request(server, "GET", "/$token/$host/$share/%2e%2e/movie.mkv")
            assertEquals(400, encodedParent.status)

            assertEquals(0, fake.opened.get())
            assertTrue(fake.requestedPaths.isEmpty())
        } finally {
            server.stop()
        }
    }

    @Test
    fun streamUrlRoundTripsSpecialFilename() {
        val name = "A+B #1 (한글) [100%].mkv"
        val relativePath = "Movies/$name"
        val fake = FakeDataSource(mapOf(relativePath to movieBytes))
        val server = newServer(fake)
        try {
            val rawPath = URI(server.getStreamUrl(relativePath)).rawPath
            val response = request(server, "GET", rawPath)
            assertEquals(200, response.status)
            assertEquals("video/x-matroska", response.headers["content-type"])
            assertArrayEquals(movieBytes, response.body)
            assertEquals(listOf(relativePath), fake.requestedPaths.toList())

            val segments = rawPath.split('/')
            val upperPath = (listOf("", segments[1].uppercase(), segments[2].uppercase(), segments[3].uppercase()) +
                segments.drop(4)).joinToString("/")
            val upperResponse = request(server, "GET", upperPath)
            assertEquals(200, upperResponse.status)
            assertEquals(listOf(relativePath, relativePath), fake.requestedPaths.toList())
        } finally {
            server.stop()
        }
    }

    @Test
    fun smbStreamUrlKeepsTheOriginalTokenAuthorityShareFormat() {
        val fake = FakeDataSource(mapOf("movie.mkv" to movieBytes))
        val server = newServer(fake)
        try {
            assertEquals(
                "http://127.0.0.1:${server.port}/$token/$host/$share/Movies/movie.mkv",
                server.getStreamUrl("Movies/movie.mkv"),
            )
            assertEquals(
                "http://127.0.0.1:${server.port}/$token/$host/$share/My%20Film.mkv",
                server.getStreamUrl("My Film.mkv"),
            )
        } finally {
            server.stop()
        }

        val customPort = SmbStreamServer(fake, listOf("nas:1445", share), token, 0)
        customPort.start()
        try {
            assertEquals(
                "http://127.0.0.1:${customPort.port}/$token/nas%3A1445/Storage/movie.mkv",
                customPort.getStreamUrl("movie.mkv"),
            )
        } finally {
            customPort.stop()
        }
    }

    @Test
    fun webDavStreamUrlCarriesTheProtocolHostPortAndStartPath() {
        val fake = FakeDataSource(mapOf("ep01.mkv" to movieBytes))
        val server = SmbStreamServer(fake, listOf("davs", "nas:5006", "video", "anime"), token, 0)
        server.start()
        try {
            val url = server.getStreamUrl("ep01.mkv")
            assertEquals(
                "http://127.0.0.1:${server.port}/$token/davs/nas%3A5006/video/anime/ep01.mkv",
                url,
            )

            val response = request(server, "GET", URI(url).rawPath, "bytes=0-9")
            assertEquals(206, response.status)
            assertArrayEquals(movieBytes.copyOfRange(0, 10), response.body)
            assertEquals(listOf("ep01.mkv"), fake.requestedPaths.toList())

            assertEquals(403, request(server, "GET", "/$token/dav/nas%3A5006/video/anime/ep01.mkv").status)
            assertEquals(403, request(server, "GET", "/$token/davs/nas%3A5005/video/anime/ep01.mkv").status)
            assertEquals(403, request(server, "GET", "/$token/davs/nas%3A5006/video/anime2/ep01.mkv").status)
        } finally {
            server.stop()
        }
    }

    @Test
    fun multipleRangesFallBackToFullContent() {
        val fake = FakeDataSource(mapOf("movie.mkv" to movieBytes))
        val server = newServer(fake)
        try {
            val response = request(server, "GET", pathFor("movie.mkv"), "bytes=0-10,20-30")
            assertEquals(200, response.status)
            assertEquals("1000", response.headers["content-length"])
            assertEquals(null, response.headers["content-range"])
            assertArrayEquals(movieBytes, response.body)
        } finally {
            server.stop()
        }
    }

    @Test
    fun mapsMissingFileTo404AndOtherErrorsTo502() {
        val missing = FakeDataSource(emptyMap<String, ByteArray>())
        val missingServer = newServer(missing)
        try {
            assertEquals(404, request(missingServer, "GET", pathFor("gone.mkv")).status)
            assertEquals(404, request(missingServer, "HEAD", pathFor("gone.mkv")).status)
        } finally {
            missingServer.stop()
        }

        val broken = FakeDataSource(emptyMap<String, ByteArray>(), openError = IOException("socket down"))
        val brokenServer = newServer(broken)
        try {
            assertEquals(502, request(brokenServer, "GET", pathFor("gone.mkv")).status)
        } finally {
            brokenServer.stop()
        }

        val brokenHead = FakeDataSource(emptyMap<String, ByteArray>(), sizeError = IOException("socket down"))
        val brokenHeadServer = newServer(brokenHead)
        try {
            assertEquals(502, request(brokenHeadServer, "HEAD", pathFor("gone.mkv")).status)
        } finally {
            brokenHeadServer.stop()
        }
    }

    @Test
    fun everyRemoteNotFoundStatusMapsTo404AndOtherErrorsStay502() {
        val server = SmbStreamServer(FakeDataSource(emptyMap()), listOf(host, share), token, 0)
        val command = SMB2MessageCommandCode.SMB2_READ
        val missing = listOf(
            NtStatus.STATUS_OBJECT_NAME_NOT_FOUND,
            NtStatus.STATUS_OBJECT_PATH_NOT_FOUND,
            NtStatus.STATUS_NO_SUCH_FILE,
            NtStatus.STATUS_NOT_A_DIRECTORY,
            NtStatus.STATUS_FILE_DELETED,
        )
        for (status in missing) {
            assertEquals(404, server.statusFor(SMBApiException(status.value, command, RuntimeException("missing"))))
        }
        assertEquals(404, server.statusFor(FileNotFoundException("gone.mkv")))
        assertEquals(404, server.statusFor(IOException("request failed", FileNotFoundException("gone.mkv"))))
        assertEquals(
            502,
            server.statusFor(SMBApiException(NtStatus.STATUS_ACCESS_DENIED.value, command, RuntimeException("denied"))),
        )
        assertEquals(502, server.statusFor(IOException("socket down")))
    }

    @Test
    fun webdavMissingFilesMapTo404() {
        val missing = FakeDataSource(emptyMap<String, ByteArray>(), openError = FileNotFoundException("gone.mkv"))
        val server = newServer(missing)
        try {
            assertEquals(404, request(server, "GET", pathFor("gone.mkv")).status)
        } finally {
            server.stop()
        }

        val wrapped = FakeDataSource(
            emptyMap<String, ByteArray>(),
            sizeError = IOException("request failed", FileNotFoundException("gone.mkv")),
        )
        val wrappedServer = newServer(wrapped)
        try {
            assertEquals(404, request(wrappedServer, "HEAD", pathFor("gone.mkv")).status)
        } finally {
            wrappedServer.stop()
        }
    }

    @Test
    fun rejectsEncodedSeparatorsAndNulInSegments() {
        val fake = FakeDataSource(mapOf("movie.mkv" to movieBytes))
        val server = newServer(fake)
        try {
            assertEquals(400, request(server, "GET", pathFor("a%5Cb.mkv")).status)
            assertEquals(400, request(server, "GET", pathFor("a%2Fb.mkv")).status)
            assertEquals(400, request(server, "GET", pathFor("a%00b.mkv")).status)
            assertEquals(0, fake.opened.get())
            assertTrue(fake.requestedPaths.isEmpty())
        } finally {
            server.stop()
        }
    }

    @Test
    fun getUsesReaderSizeWhileHeadUsesFileSize() {
        val fake = FakeDataSource(mapOf("movie.mkv" to movieBytes))
        val server = newServer(fake)
        try {
            val get = request(server, "GET", pathFor("movie.mkv"))
            assertEquals(200, get.status)
            assertEquals("1000", get.headers["content-length"])
            assertArrayEquals(movieBytes, get.body)
            assertEquals(0, fake.sizeCalls.get())

            val head = request(server, "HEAD", pathFor("movie.mkv"))
            assertEquals(200, head.status)
            assertEquals("1000", head.headers["content-length"])
            assertEquals(1, fake.sizeCalls.get())
            assertEquals(1, fake.opened.get())
        } finally {
            server.stop()
        }
    }

    @Test
    fun restartsOnSamePortAfterStop() {
        val fake = FakeDataSource(mapOf("movie.mkv" to movieBytes))
        val first = newServer(fake)
        val firstPort = first.port
        try {
            assertEquals(200, request(first, "GET", pathFor("movie.mkv")).status)
        } finally {
            first.stop()
        }

        val second = newServer(fake, firstPort)
        try {
            assertEquals(firstPort, second.port)
            assertEquals(200, request(second, "GET", pathFor("movie.mkv")).status)
        } finally {
            second.stop()
        }
    }
}
