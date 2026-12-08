package app.dalbit.player.net

import java.io.BufferedReader
import java.io.Closeable
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class StreamResponse(
    val statusCode: Int,
    val contentLength: Long,
    val contentRange: String,
    val data: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StreamResponse) return false
        return statusCode == other.statusCode &&
                contentLength == other.contentLength &&
                contentRange == other.contentRange &&
                data.contentEquals(other.data)
    }

    override fun hashCode(): Int {
        var result = statusCode
        result = 31 * result + contentLength.hashCode()
        result = 31 * result + contentRange.hashCode()
        result = 31 * result + data.contentHashCode()
        return result
    }
}

class SmbStreamServer(
    private val dataSource: SmbDataSource,
    port: Int = 8920
) : Closeable {

    private val initialPort = port
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()
    private val isRunning = AtomicBoolean(false)
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()

    val port: Int
        get() = serverSocket?.localPort ?: initialPort

    fun getStreamUrl(path: String): String {
        val encoded = URLEncoder.encode(path, "UTF-8")
        return "http://127.0.0.1:$port/stream?path=$encoded"
    }

    fun handleRangeRequest(path: String, start: Long, end: Long): StreamResponse {
        val fileSize = dataSource.getFileSize(path)
        val validEnd = if (end <= 0 || end >= fileSize) fileSize - 1 else end
        val validStart = start.coerceIn(0, validEnd)
        val length = validEnd - validStart + 1

        val bytes = dataSource.readRange(path, validStart, length)
        return StreamResponse(
            statusCode = 206,
            contentLength = length,
            contentRange = "bytes $validStart-$validEnd/$fileSize",
            data = bytes
        )
    }

    fun findMatchingSubtitles(videoPath: String): List<String> {
        val fileName = videoPath.substringAfterLast('/').substringAfterLast('\\')
        val baseName = fileName.substringBeforeLast('.')
        val siblings = dataSource.listSiblingFiles(videoPath)
        val subtitleExtensions = listOf("smi", "srt", "ass", "ssa", "vtt")

        return siblings.filter { sibling ->
            val siblingExt = sibling.substringAfterLast('.').lowercase()
            val siblingBase = sibling.substringBeforeLast('.')
            siblingExt in subtitleExtensions && siblingBase.equals(baseName, ignoreCase = true)
        }
    }

    fun start() {
        if (isRunning.getAndSet(true)) return

        val socket = ServerSocket(initialPort, 50, InetAddress.getByName("127.0.0.1"))
        serverSocket = socket
        executor.execute {
            while (isRunning.get()) {
                try {
                    val clientSocket = socket.accept() ?: break
                    executor.execute { handleClient(clientSocket) }
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    private fun handleClient(socket: Socket) {
        activeSockets.add(socket)
        try {
            socket.use { s ->
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val out: OutputStream = s.getOutputStream()

                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2 || parts[0] != "GET") {
                    sendError(out, 400, "Bad Request")
                    return
                }

                val uri = parts[1]
                if (!uri.startsWith("/stream")) {
                    sendError(out, 404, "Not Found")
                    return
                }

                var rangeHeader: String? = null
                var line: String? = reader.readLine()
                while (!line.isNullOrBlank()) {
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                    line = reader.readLine()
                }

                val pathParam = uri.substringAfter("path=", "")
                val decodedPath = URLDecoder.decode(pathParam, "UTF-8")
                if (decodedPath.isBlank()) {
                    sendError(out, 400, "Missing path")
                    return
                }

                val fileSize = dataSource.getFileSize(decodedPath)

                if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                    val rangeVal = rangeHeader.substringAfter("bytes=").trim()
                    val rangeParts = rangeVal.split("-")
                    var reqStart = -1L
                    var reqEnd = -1L

                    if (rangeParts[0].isNotEmpty()) {
                        reqStart = rangeParts[0].toLongOrNull() ?: -1L
                    }
                    if (rangeParts.size > 1 && rangeParts[1].isNotEmpty()) {
                        reqEnd = rangeParts[1].toLongOrNull() ?: -1L
                    }

                    val (start, end) = when {
                        reqStart >= 0 && reqEnd >= 0 -> reqStart to reqEnd
                        reqStart >= 0 -> reqStart to (fileSize - 1)
                        reqEnd >= 0 -> (fileSize - reqEnd).coerceAtLeast(0L) to (fileSize - 1)
                        else -> -1L to -1L
                    }

                    if (start < 0 || start >= fileSize || (end >= 0 && start > end)) {
                        val errorHeaders = "HTTP/1.1 416 Range Not Satisfiable\r\n" +
                                "Content-Range: bytes */$fileSize\r\n" +
                                "Content-Length: 0\r\n" +
                                "Connection: close\r\n" +
                                "\r\n"
                        out.write(errorHeaders.toByteArray(Charsets.UTF_8))
                        out.flush()
                        return
                    }

                    val validEnd = if (end < 0 || end >= fileSize) fileSize - 1 else end
                    val contentLength = validEnd - start + 1

                    val headers = "HTTP/1.1 206 Partial Content\r\n" +
                            "Content-Type: video/mp4\r\n" +
                            "Accept-Ranges: bytes\r\n" +
                            "Content-Range: bytes $start-$validEnd/$fileSize\r\n" +
                            "Content-Length: $contentLength\r\n" +
                            "Connection: close\r\n" +
                            "\r\n"

                    out.write(headers.toByteArray(Charsets.UTF_8))
                    out.flush()

                    streamRange(decodedPath, start, validEnd, out)
                } else {
                    val headers = "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: video/mp4\r\n" +
                            "Accept-Ranges: bytes\r\n" +
                            "Content-Length: $fileSize\r\n" +
                            "Connection: close\r\n" +
                            "\r\n"

                    out.write(headers.toByteArray(Charsets.UTF_8))
                    out.flush()

                    streamRange(decodedPath, 0L, fileSize - 1, out)
                }
            }
        } catch (_: Exception) {
            // Socket or I/O closed normally during streaming or client disconnect
        } finally {
            activeSockets.remove(socket)
        }
    }

    private fun streamRange(path: String, start: Long, end: Long, out: OutputStream) {
        var current = start
        val maxChunk = 256 * 1024L
        while (current <= end && isRunning.get()) {
            val toRead = (end - current + 1).coerceAtMost(maxChunk)
            val chunk = dataSource.readRange(path, current, toRead)
            if (chunk.isEmpty()) break
            out.write(chunk)
            out.flush()
            current += chunk.size
            if (chunk.size < toRead) break
        }
    }

    private fun sendError(out: OutputStream, code: Int, msg: String) {
        val resp = "HTTP/1.1 $code $msg\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    fun stop() {
        isRunning.set(false)
        try { serverSocket?.close() } catch (_: Exception) {}
        for (sock in activeSockets) {
            try { sock.close() } catch (_: Exception) {}
        }
        activeSockets.clear()
        executor.shutdownNow()
    }

    override fun close() {
        stop()
    }
}
