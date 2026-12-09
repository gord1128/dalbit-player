package app.dalbit.player.net

import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMBApiException
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.FileNotFoundException
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val HEX_DIGITS = "0123456789ABCDEF"
private const val STREAM_BUFFER_SIZE = 256 * 1024

class SmbStreamServer(
    private val dataSource: SmbDataSource,
    /** Fixed URL segments between the token and the file; every request must repeat them. */
    private val keySegments: List<String>,
    private val token: String,
    private val listenPort: Int = 8920
) : Closeable {

    private val running = AtomicBoolean(false)
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var executor: ExecutorService? = null

    @Volatile
    private var boundPort = listenPort

    val port: Int
        get() = boundPort

    fun getStreamUrl(path: String): String {
        val builder = StringBuilder("http://127.0.0.1:")
            .append(port)
            .append('/')
            .append(encodeSegment(token))
        for (segment in keySegments) {
            builder.append('/').append(encodeSegment(segment))
        }
        for (segment in path.split('/')) {
            if (segment.isEmpty()) continue
            builder.append('/').append(encodeSegment(segment))
        }
        return builder.toString()
    }

    @Synchronized
    fun start() {
        if (running.get()) return

        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), listenPort), 50)

        serverSocket = socket
        boundPort = socket.localPort
        running.set(true)

        val pool = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "smb-stream").apply { isDaemon = true }
        }
        executor = pool
        pool.execute { acceptLoop(socket) }
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running.get()) {
            val client = try {
                socket.accept()
            } catch (_: Exception) {
                break
            }
            activeSockets.add(client)
            val pool = executor
            if (pool == null) {
                activeSockets.remove(client)
                try { client.close() } catch (_: Exception) {}
                continue
            }
            try {
                pool.execute { handleClient(client) }
            } catch (_: Exception) {
                activeSockets.remove(client)
                try { client.close() } catch (_: Exception) {}
            }
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.use { client ->
                client.soTimeout = 10_000
                val input = client.getInputStream()
                val output = client.getOutputStream()
                val reader = BufferedReader(InputStreamReader(input, Charsets.US_ASCII))

                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    sendError(output, 400)
                    return
                }
                val method = parts[0].uppercase()
                if (method != "GET" && method != "HEAD") {
                    sendError(output, 405)
                    return
                }

                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                }

                val segments = parts[1].substringBefore('?').removePrefix("/").split('/')
                // token + every key segment + at least one file segment
                if (segments.size < keySegments.size + 2) {
                    sendError(output, 403)
                    return
                }

                val requestToken = decodeSegment(segments[0])
                if (requestToken == null) {
                    sendError(output, 400)
                    return
                }
                if (!requestToken.equals(token, ignoreCase = true)) {
                    sendError(output, 403)
                    return
                }
                for (index in keySegments.indices) {
                    val segment = decodeSegment(segments[index + 1])
                    if (segment == null) {
                        sendError(output, 400)
                        return
                    }
                    if (!segment.equals(keySegments[index], ignoreCase = true)) {
                        sendError(output, 403)
                        return
                    }
                }

                val pathSegments = ArrayList<String>(segments.size - keySegments.size - 1)
                for (index in keySegments.size + 1 until segments.size) {
                    val segment = decodeSegment(segments[index])
                    if (segment == null) {
                        sendError(output, 400)
                        return
                    }
                    if (segment == "." || segment == ".." ||
                        '/' in segment || '\\' in segment || '\u0000' in segment
                    ) {
                        sendError(output, 400)
                        return
                    }
                    if (segment.isNotEmpty()) pathSegments.add(segment)
                }
                if (pathSegments.isEmpty()) {
                    sendError(output, 400)
                    return
                }
                val relativePath = pathSegments.joinToString("/")

                val streamReader: SmbReader?
                val fileSize: Long
                if (method == "GET") {
                    val reader = try {
                        dataSource.openReader(relativePath)
                    } catch (e: Exception) {
                        sendError(output, statusFor(e))
                        return
                    }
                    streamReader = reader
                    fileSize = reader.size
                } else {
                    streamReader = null
                    fileSize = try {
                        dataSource.getFileSize(relativePath)
                    } catch (e: Exception) {
                        sendError(output, statusFor(e))
                        return
                    }
                }

                val range = parseRange(rangeHeader, fileSize)
                if (range is RangeResult.Unsatisfiable) {
                    streamReader?.close()
                    sendUnsatisfiable(output, fileSize)
                    return
                }

                val status: Int
                val start: Long
                val end: Long
                if (range is RangeResult.Partial) {
                    status = 206
                    start = range.start
                    end = range.end
                } else {
                    status = 200
                    start = 0
                    end = fileSize - 1
                }
                val contentLength = if (fileSize == 0L) 0L else end - start + 1

                try {
                    val headers = StringBuilder()
                    headers.append("HTTP/1.1 ").append(status)
                    headers.append(if (status == 206) " Partial Content" else " OK").append("\r\n")
                    headers.append("Content-Type: ").append(contentTypeFor(relativePath)).append("\r\n")
                    headers.append("Accept-Ranges: bytes\r\n")
                    if (status == 206) {
                        headers.append("Content-Range: bytes ")
                            .append(start).append('-').append(end).append('/').append(fileSize)
                            .append("\r\n")
                    }
                    headers.append("Content-Length: ").append(contentLength).append("\r\n")
                    headers.append("Connection: close\r\n\r\n")
                    output.write(headers.toString().toByteArray(Charsets.US_ASCII))
                    output.flush()

                    if (streamReader != null) {
                        val buffer = ByteArray(STREAM_BUFFER_SIZE)
                        var offset = start
                        while (running.get() && offset <= end) {
                            val wanted = (end - offset + 1).coerceAtMost(buffer.size.toLong()).toInt()
                            val read = streamReader.read(offset, buffer, wanted)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            offset += read
                        }
                    }
                } finally {
                    streamReader?.close()
                }
            }
        } catch (_: Exception) {
            // Client disconnected or the server stopped mid-stream.
        } finally {
            activeSockets.remove(socket)
        }
    }

    internal fun statusFor(error: Throwable): Int {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is SMBApiException) {
                val status = cause.status
                return if (status == NtStatus.STATUS_OBJECT_NAME_NOT_FOUND ||
                    status == NtStatus.STATUS_OBJECT_PATH_NOT_FOUND
                ) {
                    404
                } else {
                    502
                }
            }
            // WebDAV reports a missing file this way.
            if (cause is FileNotFoundException) return 404
            cause = cause.cause
        }
        return 502
    }

    private fun contentTypeFor(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase()) {
            "mkv" -> "video/x-matroska"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "ts", "m2ts" -> "video/mp2t"
            "wmv" -> "video/x-ms-wmv"
            "flv" -> "video/x-flv"
            else -> "application/octet-stream"
        }
    }

    private sealed class RangeResult {
        object Full : RangeResult()
        object Unsatisfiable : RangeResult()
        class Partial(val start: Long, val end: Long) : RangeResult()
    }

    private fun parseRange(header: String?, size: Long): RangeResult {
        if (header == null || !header.startsWith("bytes=", ignoreCase = true)) {
            return RangeResult.Full
        }
        val spec = header.substringAfter('=').trim()
        if (spec.contains(',')) return RangeResult.Full
        val dash = spec.indexOf('-')
        if (dash < 0) return RangeResult.Full

        val startText = spec.substring(0, dash).trim()
        val endText = spec.substring(dash + 1).trim()

        if (startText.isEmpty()) {
            val suffix = endText.toLongOrNull() ?: return RangeResult.Full
            if (suffix <= 0 || size <= 0) return RangeResult.Unsatisfiable
            return RangeResult.Partial((size - suffix).coerceAtLeast(0), size - 1)
        }

        val start = startText.toLongOrNull() ?: return RangeResult.Full
        if (start < 0) return RangeResult.Full
        if (size <= 0 || start >= size) return RangeResult.Unsatisfiable
        val end = if (endText.isEmpty()) size - 1 else (endText.toLongOrNull() ?: return RangeResult.Full)
        if (end < start) return RangeResult.Unsatisfiable
        return RangeResult.Partial(start, end.coerceAtMost(size - 1))
    }

    private fun encodeSegment(segment: String): String {
        val builder = StringBuilder(segment.length)
        for (byte in segment.toByteArray(Charsets.UTF_8)) {
            val code = byte.toInt() and 0xFF
            val unreserved = (code in 0x30..0x39) ||
                (code in 0x41..0x5A) ||
                (code in 0x61..0x7A) ||
                code == 0x2D || code == 0x2E || code == 0x5F || code == 0x7E
            if (unreserved) {
                builder.append(code.toChar())
            } else {
                builder.append('%').append(HEX_DIGITS[code shr 4]).append(HEX_DIGITS[code and 0x0F])
            }
        }
        return builder.toString()
    }

    private fun decodeSegment(value: String): String? {
        if (value.indexOf('%') < 0) return value

        val bytes = ByteArrayOutputStream(value.length)
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '%') {
                if (index + 2 >= value.length) return null
                val high = Character.digit(value[index + 1], 16)
                val low = Character.digit(value[index + 2], 16)
                if (high < 0 || low < 0) return null
                bytes.write((high shl 4) or low)
                index += 3
            } else {
                if (char.code < 0x80) {
                    bytes.write(char.code)
                } else {
                    bytes.write(char.toString().toByteArray(Charsets.UTF_8))
                }
                index++
            }
        }
        return bytes.toByteArray().toString(Charsets.UTF_8)
    }

    private fun sendError(output: OutputStream, status: Int) {
        val text = when (status) {
            400 -> "Bad Request"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            else -> "Bad Gateway"
        }
        output.write(
            "HTTP/1.1 $status $text\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                .toByteArray(Charsets.US_ASCII)
        )
        output.flush()
    }

    private fun sendUnsatisfiable(output: OutputStream, size: Long) {
        val response = "HTTP/1.1 416 Range Not Satisfiable\r\n" +
            "Content-Range: bytes */$size\r\n" +
            "Content-Length: 0\r\n" +
            "Connection: close\r\n\r\n"
        output.write(response.toByteArray(Charsets.US_ASCII))
        output.flush()
    }

    @Synchronized
    fun stop() {
        running.set(false)
        val socket = serverSocket
        serverSocket = null
        try { socket?.close() } catch (_: Exception) {}
        for (client in activeSockets) {
            try { client.close() } catch (_: Exception) {}
        }
        activeSockets.clear()
        val pool = executor
        executor = null
        pool?.shutdownNow()
    }

    override fun close() {
        stop()
    }
}
