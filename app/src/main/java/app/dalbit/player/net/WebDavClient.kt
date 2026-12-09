package app.dalbit.player.net

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.io.StringReader
import java.security.KeyStore
import java.security.cert.Certificate
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import okhttp3.ConnectionSpec
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.net.Socket

class WebDavConfig(
    val secure: Boolean,
    val host: String,
    val port: Int,
    val basePath: String,
    val username: String,
    val password: CharArray,
    val pinnedSha256: String
)

class WebDavAuthException : IOException("WebDAV authentication failed")

class WebDavClient(config: WebDavConfig) : SmbDataSource {

    private val secure = config.secure
    private val host = config.host
    private val port = config.port
    private val basePath = config.basePath
    private val pinnedSha256 = config.pinnedSha256.trim().uppercase(Locale.ROOT)
    private val authHeader: String = config.password.copyOf().let { password ->
        try {
            Credentials.basic(config.username, String(password), Charsets.UTF_8)
        } finally {
            password.fill('\u0000')
        }
    }
    private val closed = AtomicBoolean(false)
    private val client: OkHttpClient = buildClient()

    private val propfindBody = """
        <?xml version="1.0" encoding="utf-8"?>
        <D:propfind xmlns:D="DAV:">
          <D:prop>
            <D:resourcetype/>
            <D:getcontentlength/>
            <D:displayname/>
          </D:prop>
        </D:propfind>
    """.trimIndent().toRequestBody("application/xml; charset=utf-8".toMediaType())

    private fun buildClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            // A secure folder must never be downgraded to plain text by a redirect.
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                // Credentials never travel to a redirect target on another host or port.
                if (request.url.host.equals(host, ignoreCase = true) && request.url.port == port) {
                    chain.proceed(request.newBuilder().header("Authorization", authHeader).build())
                } else {
                    chain.proceed(request)
                }
            }
        if (secure) {
            builder.connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            val trustManager = PinningTrustManager(pinnedSha256)
            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, arrayOf(trustManager), null)
            builder.sslSocketFactory(sslContext.socketFactory, trustManager)
            builder.hostnameVerifier(PinningHostnameVerifier(pinnedSha256))
        }
        return builder.build()
    }

    private fun execute(request: Request): Response {
        if (closed.get()) throw IOException("WebDavClient is closed")
        return client.newCall(request).execute()
    }

    private fun urlFor(path: String, trailingSlash: Boolean = false): HttpUrl {
        val builder = HttpUrl.Builder()
            .scheme(if (secure) "https" else "http")
            .host(host)
            .port(port)
        for (segment in WebDavPaths.segments(basePath, path)) builder.addPathSegment(segment)
        if (trailingSlash) builder.addPathSegment("")
        return builder.build()
    }

    /** Range header only past the start: a `bytes=0-` request answers 416 for an empty file. */
    private fun getRequest(url: HttpUrl, start: Long = 0, end: Long? = null): Request {
        val builder = Request.Builder().url(url)
        if (start > 0) {
            builder.header("Range", if (end != null) "bytes=$start-$end" else "bytes=$start-")
        }
        return builder.get().build()
    }

    private fun propfind(url: HttpUrl, depth: String): String {
        val request = Request.Builder()
            .url(url)
            .method("PROPFIND", propfindBody)
            .header("Depth", depth)
            .build()
        execute(request).use { response ->
            when (response.code) {
                401, 403 -> throw WebDavAuthException()
                404 -> throw FileNotFoundException("WebDAV path not found: ${url.encodedPath}")
            }
            if (response.code != 207) throw IOException("Not a WebDAV folder (HTTP ${response.code})")
            return String(readCapped(response.body!!.source(), MAX_PROPFIND_BYTES), Charsets.UTF_8)
        }
    }

    private fun readCapped(source: BufferedSource, limit: Long): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = source.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            if (output.size().toLong() > limit) throw IOException("WebDAV response exceeds $limit bytes")
        }
        return output.toByteArray()
    }

    private fun checkResponse(response: Response, path: String) {
        when (response.code) {
            in 200..299 -> Unit
            401, 403 -> throw WebDavAuthException()
            404 -> throw FileNotFoundException("WebDAV path not found: $path")
            else -> throw IOException("WebDAV ${response.code} ${response.message} for $path")
        }
    }

    override fun getFileSize(path: String): Long {
        val url = urlFor(path)
        val entry = WebDavPropfind.parse(propfind(url, "0"), "").firstOrNull()
            ?: throw IOException("WebDAV response has no properties for ${url.encodedPath}")
        if (entry.isDirectory) throw IOException("WebDAV path is a folder: ${url.encodedPath}")
        return entry.size
    }

    override fun readRange(path: String, start: Long, length: Long): ByteArray {
        require(start >= 0) { "start must not be negative: $start" }
        require(length <= Int.MAX_VALUE) { "length is too large: $length" }
        if (length <= 0) return ByteArray(0)
        val url = urlFor(path)
        execute(getRequest(url, start, start + length - 1)).use { response ->
            if (response.code == 416) return ByteArray(0)
            checkResponse(response, url.encodedPath)
            val source = response.body!!.source()
            if (response.code != 206) {
                try {
                    source.skip(start)
                } catch (_: EOFException) {
                    return ByteArray(0)
                }
            }
            val buffer = ByteArray(length.toInt())
            var total = 0
            while (total < buffer.size) {
                val read = source.read(buffer, total, buffer.size - total)
                if (read == -1) break
                total += read
            }
            return if (total == buffer.size) buffer else buffer.copyOf(total)
        }
    }

    override fun list(directory: String): List<SmbEntry> {
        val url = urlFor(directory, trailingSlash = true)
        return WebDavPropfind.parse(propfind(url, "1"), url.encodedPath)
    }

    override fun readFile(path: String, limit: Long): ByteArray {
        val url = urlFor(path)
        execute(getRequest(url)).use { response ->
            checkResponse(response, url.encodedPath)
            val body = response.body!!
            val contentLength = body.contentLength()
            if (contentLength > limit) {
                throw IOException("File is too large to read: $contentLength bytes (limit $limit)")
            }
            return readCapped(body.source(), limit)
        }
    }

    override fun openReader(path: String): SmbReader {
        val url = urlFor(path)
        return WebDavFileReader(this, url, getFileSize(path))
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        client.dispatcher.cancelAll()
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
    }

    private fun openStream(url: HttpUrl, offset: Long): Response? {
        val response = execute(getRequest(url, offset))
        try {
            if (response.code == 416) {
                response.close()
                return null
            }
            checkResponse(response, url.encodedPath)
            return response
        } catch (e: Exception) {
            response.close()
            throw e
        }
    }

    /** Keeps the GET stream at the current position and reopens it with a Range header for another offset. */
    private class WebDavFileReader(
        private val client: WebDavClient,
        private val url: HttpUrl,
        override val size: Long
    ) : SmbReader {

        private var response: Response? = null
        private var source: BufferedSource? = null
        private var position = 0L
        private var closed = false

        @Synchronized
        override fun read(offset: Long, buffer: ByteArray, length: Int): Int {
            if (closed) throw IOException("WebDavReader is closed")
            if (length <= 0) return 0
            if (offset >= size) return -1
            try {
                val input = streamAt(offset) ?: return -1
                var total = 0
                while (total < length) {
                    val read = input.read(buffer, total, length - total)
                    if (read == -1) break
                    total += read
                }
                position += total
                return if (total == 0) -1 else total
            } catch (e: IOException) {
                closeStream()
                throw e
            }
        }

        private fun streamAt(offset: Long): BufferedSource? {
            val current = source
            if (current != null && offset == position) return current
            closeStream()
            val newResponse = client.openStream(url, offset) ?: return null
            val newSource = newResponse.body!!.source()
            if (newResponse.code != 206) {
                try {
                    newSource.skip(offset)
                } catch (_: EOFException) {
                    newResponse.close()
                    return null
                } catch (e: IOException) {
                    newResponse.close()
                    throw e
                }
            }
            response = newResponse
            source = newSource
            position = offset
            return newSource
        }

        private fun closeStream() {
            try {
                response?.close()
            } catch (_: Exception) {
            }
            response = null
            source = null
        }

        @Synchronized
        override fun close() {
            if (closed) return
            closed = true
            closeStream()
        }
    }

    private companion object {
        const val MAX_PROPFIND_BYTES = 8L * 1024 * 1024
    }
}

internal object WebDavPaths {

    /** Joins [basePath] and [path]; empty segments are dropped and `.`/`..` are rejected. */
    fun segments(basePath: String, path: String): List<String> =
        (basePath.split('/') + path.split('/')).mapNotNull { segment ->
            when (segment) {
                "", "." -> null
                ".." -> throw IOException("Invalid WebDAV path: $path")
                else -> segment
            }
        }
}

private val defaultHostnameVerifier: HostnameVerifier by lazy { OkHttpClient().hostnameVerifier }

private class PinningTrustManager(private val pinnedSha256: String) : X509ExtendedTrustManager() {

    private val system: X509ExtendedTrustManager = systemTrustManager()

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
        system.checkClientTrusted(chain, authType)
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket?) {
        system.checkClientTrusted(chain, authType, socket)
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine?) {
        system.checkClientTrusted(chain, authType, engine)
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        checkTrust(chain, hostnameOk = true) { system.checkServerTrusted(chain, authType) }
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket?) {
        checkTrust(chain, hostnameOk(chain, (socket as? SSLSocket)?.handshakeSession)) {
            system.checkServerTrusted(chain, authType, socket)
        }
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine?) {
        checkTrust(chain, hostnameOk(chain, engine?.handshakeSession)) {
            system.checkServerTrusted(chain, authType, engine)
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers

    private fun checkTrust(
        chain: Array<X509Certificate>,
        hostnameOk: Boolean,
        systemCheck: () -> Unit,
    ) {
        val systemOk = try {
            systemCheck()
            true
        } catch (_: CertificateException) {
            false
        }
        try {
            evaluateTrust(chain, pinnedSha256, systemOk, hostnameOk)
        } catch (e: UntrustedCertificateException) {
            throw CertificateException("untrusted certificate", e)
        }
    }
}

private fun systemTrustManager(): X509ExtendedTrustManager {
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(null as KeyStore?)
    return factory.trustManagers.filterIsInstance<X509ExtendedTrustManager>().firstOrNull()
        ?: throw IllegalStateException("No X509ExtendedTrustManager available")
}

/** The session's peer certificates are not published yet while the handshake is being verified. */
private class ChainSession(
    private val session: SSLSession,
    private val chain: Array<X509Certificate>,
) : SSLSession by session {

    override fun getPeerCertificates(): Array<Certificate> = chain.map { it as Certificate }.toTypedArray()
}

/** Accepts the hostname when the default verifier does, or when the pinned leaf fingerprint matches. */
private class PinningHostnameVerifier(private val pinnedSha256: String) : HostnameVerifier {

    override fun verify(hostname: String, session: SSLSession): Boolean {
        if (defaultHostnameVerifier.verify(hostname, session)) return true
        if (pinnedSha256.isEmpty()) return false
        val leaf = session.peerCertificates.firstOrNull() as? X509Certificate ?: return false
        return CertificatePinning.sha256(leaf).equals(pinnedSha256, ignoreCase = true)
    }
}

private fun hostnameOk(chain: Array<X509Certificate>, session: SSLSession?): Boolean {
    if (session == null) return true
    val host = session.peerHost?.takeIf { it.isNotEmpty() } ?: return true
    return try {
        defaultHostnameVerifier.verify(host, ChainSession(session, chain))
    } catch (_: Exception) {
        // The client's hostname verifier still runs after the handshake.
        true
    }
}

internal object WebDavPropfind {

    private const val DAV_NAMESPACE = "DAV:"

    /** Drops the requested folder itself from the listing unless [requestedPath] is blank. */
    fun parse(xml: String, requestedPath: String): List<SmbEntry> {
        val parser = XmlPullParserFactory.newInstance().apply { setNamespaceAware(true) }.newPullParser()
        parser.setInput(StringReader(xml))
        val self = if (requestedPath.isBlank()) "" else pathOf(requestedPath)
        val entries = mutableListOf<SmbEntry>()
        while (true) {
            when (parser.next()) {
                XmlPullParser.END_DOCUMENT -> return entries
                XmlPullParser.START_TAG -> if (isDav(parser, "response")) {
                    val item = parseResponse(parser) ?: continue
                    if (self.isNotEmpty() && pathOf(item.href) == self) continue
                    val name = nameOf(item.href)
                    if (name.isNotEmpty()) entries.add(SmbEntry(name, item.isDirectory, item.size))
                }
            }
        }
    }

    private class Item(val href: String, val isDirectory: Boolean, val size: Long)

    private class Props(val isDirectory: Boolean, val size: Long?)

    private fun parseResponse(parser: XmlPullParser): Item? {
        var href: String? = null
        var isDirectory = false
        var size: Long? = null
        while (true) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> when {
                    isDav(parser, "href") -> href = parser.nextText()
                    isDav(parser, "propstat") -> {
                        val props = readPropstat(parser)
                        isDirectory = isDirectory || props.isDirectory
                        if (props.size != null) size = props.size
                    }
                }
                XmlPullParser.END_TAG -> if (isDav(parser, "response")) break
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return href?.let { Item(it, isDirectory, size ?: 0L) }
    }

    /** Only a propstat answered with 200 contributes; 404 propstats carry empty values. */
    private fun readPropstat(parser: XmlPullParser): Props {
        var isDirectory = false
        var size: Long? = null
        var status: String? = null
        while (true) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> when {
                    isDav(parser, "resourcetype") -> isDirectory = readCollection(parser)
                    isDav(parser, "getcontentlength") ->
                        size = parser.nextText().trim().toLongOrNull()
                    isDav(parser, "status") -> status = parser.nextText()
                }
                XmlPullParser.END_TAG -> if (isDav(parser, "propstat")) break
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return if (status?.contains("200") == true) Props(isDirectory, size) else Props(false, null)
    }

    private fun readCollection(parser: XmlPullParser): Boolean {
        var found = false
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> {
                    depth++
                    if (isDav(parser, "collection")) found = true
                }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> return found
            }
        }
        return found
    }

    private fun isDav(parser: XmlPullParser, name: String): Boolean =
        parser.namespace == DAV_NAMESPACE && parser.name == name

    /** Decoded path segments of an href; an absolute URL keeps only its path. */
    private fun segmentsOf(href: String): List<String> {
        var value = href
        val schemeIndex = value.indexOf("://")
        if (schemeIndex >= 0) {
            val slash = value.indexOf('/', schemeIndex + 3)
            value = if (slash >= 0) value.substring(slash) else "/"
        }
        return value.split('/').filter { it.isNotEmpty() }.map { percentDecode(it) }
    }

    private fun pathOf(href: String): String = "/" + segmentsOf(href).joinToString("/")

    private fun nameOf(href: String): String {
        val name = segmentsOf(href).lastOrNull().orEmpty()
        return if (name == "." || name == ".." || '/' in name) "" else name
    }

    /** Decodes `%XX` byte sequences as UTF-8 and leaves a stray `%` alone. */
    private fun percentDecode(value: String): String {
        if ('%' !in value) return value
        val result = StringBuilder(value.length)
        val bytes = ByteArrayOutputStream()
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '%' && index + 2 < value.length) {
                val byte = value.substring(index + 1, index + 3).toIntOrNull(16)
                if (byte != null) {
                    bytes.write(byte)
                    index += 3
                    continue
                }
            }
            if (bytes.size() > 0) {
                result.append(bytes.toByteArray().toString(Charsets.UTF_8))
                bytes.reset()
            }
            result.append(char)
            index++
        }
        if (bytes.size() > 0) result.append(bytes.toByteArray().toString(Charsets.UTF_8))
        return result.toString()
    }
}
