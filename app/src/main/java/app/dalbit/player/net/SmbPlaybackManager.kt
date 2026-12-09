package app.dalbit.player.net

import android.net.Uri
import android.util.Log
import app.dalbit.player.data.CredentialRepository
import app.dalbit.player.data.FolderProtocol
import app.dalbit.player.data.SmbServer
import app.dalbit.player.data.SmbServerStore
import app.dalbit.player.data.defaultPort
import app.dalbit.player.data.shareSegments
import app.dalbit.player.data.uriFor
import app.dalbit.player.playback.Episode
import app.dalbit.player.playback.VideoFiles
import app.dalbit.player.subtitles.FontSource
import app.dalbit.player.subtitles.SidecarCache
import app.dalbit.player.subtitles.SidecarFile
import app.dalbit.player.subtitles.SubtitleMatcher
import java.io.Closeable
import java.io.InputStream
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SmbStreamResult(
    val streamUri: Uri,
    val subtitles: List<SidecarFile>,
)

/** A missing network-folder configuration or password; the message is shown as the failure screen text. */
class SmbSetupException(message: String) : Exception(message)

/**
 * Turns a network-folder URI (smb://, dav://, davs://) into a local stream URL: finds the server
 * settings and password, publishes a stream proxy, matches sidecar subtitles into the shared cache
 * and stages fonts for mpv.
 */
class SmbPlaybackManager(
    private val servers: SmbServerStore,
    private val credentials: CredentialRepository,
    private val cache: SidecarCache,
    private val serverPort: Int = 8920,
    private val clientFactory: RemoteClientFactory = DefaultRemoteClients,
) : Closeable {

    private class ActiveSession(
        val server: SmbServer,
        /** SHA-256 of the password, so an edited credential is detected without keeping plaintext. */
        val credentialDigest: String,
        val client: SmbDataSource,
        val streamServer: SmbStreamServer,
    ) {
        /** True when the connection was made for exactly these settings and this password. */
        fun matches(server: SmbServer, digest: String): Boolean =
            this.server.host.unbracket().equals(server.host.unbracket(), ignoreCase = true) &&
                this.server.port == server.port &&
                this.server.shareMatches(server.share) &&
                this.server.username == server.username &&
                this.server.domain == server.domain &&
                this.server.protocol == server.protocol &&
                this.server.secure == server.secure &&
                this.server.certSha256 == server.certSha256 &&
                credentialDigest == digest

        /** SMB shares are case-insensitive; a WebDAV start path is a path the server may distinguish. */
        private fun SmbServer.shareMatches(share: String): Boolean =
            if (protocol == FolderProtocol.WEBDAV) this.share == share else this.share.equals(share, ignoreCase = true)
    }

    private val preparationMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var active: ActiveSession? = null
    /** Bumped by every preparation; a release requested before a newer preparation must not close it. */
    private val requests = java.util.concurrent.atomic.AtomicLong()

    /** Connects, publishes the stream and returns its local URL plus the normalized sidecars. */
    suspend fun prepareSmbStream(networkUri: Uri, charsetFor: (String) -> Charset?): SmbStreamResult {
        requests.incrementAndGet()
        return withContext(Dispatchers.IO) {
            preparationMutex.withLock {
                try {
                    val server = resolveServer(networkUri)
                    val relativePath = relativePathFor(server, networkUri)
                    val password = credentials.getPassword("smb:${server.id}")
                        ?: throw SmbSetupException("네트워크 폴더 비밀번호가 없습니다")
                    val session = try {
                        val digest = passwordDigest(password)
                        openSession(server, digest, password, relativePath)
                    } finally {
                        // SmbClient copies the password on construction; this array is ours alone.
                        password.fill('\u0000')
                    }

                    // A canceled preparation must not clear or replace the next video's cache entries.
                    coroutineContext.ensureActive()
                    cache.clear("smb")
                    val videoName = networkUri.lastPathSegment ?: relativePath.substringAfterLast('/')
                    val subtitles = collectSubtitles(session, server, videoName, relativePath, charsetFor)
                    coroutineContext.ensureActive()
                    val job = coroutineContext[Job]
                    stageFonts(session, relativePath) { job?.isActive != false }
                    Log.i(TAG, "Streaming ${server.name}: $relativePath")
                    SmbStreamResult(Uri.parse(session.streamServer.getStreamUrl(relativePath)), subtitles)
                } catch (e: Exception) {
                    throw e.asSetupFailure()
                }
            }
        }
    }

    /** Re-reads a subtitle from the connected server when [file] came from it. */
    suspend fun reencode(file: SidecarFile, charset: Charset?): Boolean = withContext(Dispatchers.IO) {
        preparationMutex.withLock {
            val readUri = file.readUri ?: return@withLock false
            val session = active ?: return@withLock false
            if (!matches(session.server, readUri)) return@withLock false
            val relativePath = relativePathFor(session.server, readUri)
            runCatching {
                val bytes = session.client.readFile(relativePath, SidecarCache.MAX_SUBTITLE_BYTES)
                cache.rewrite(file, bytes, charset)
            }.isSuccess
        }
    }

    /** Videos in the same folder as [smbUri], using the connection prepared for that server. */
    suspend fun listVideos(smbUri: Uri): List<Episode> = withContext(Dispatchers.IO) {
        preparationMutex.withLock {
            val session = active ?: return@withLock emptyList()
            if (!matches(session.server, smbUri)) return@withLock emptyList()
            val parent = relativePathFor(session.server, smbUri).substringBeforeLast('/', "")
            runCatching { session.client.list(parent) }.getOrNull().orEmpty()
                .filter { !it.isDirectory && VideoFiles.isVideo(it.name) }
                .sortedWith(compareBy(VideoFiles.naturalOrder) { it.name })
                .map { entry ->
                    val path = if (parent.isEmpty()) entry.name else "$parent/${entry.name}"
                    Episode(session.server.uriFor(path), entry.name)
                }
        }
    }

    /** Asynchronous shutdown; safe to call from the main thread because smbj closes on the IO dispatcher. */
    fun release() {
        val requested = requests.get()
        scope.launch {
            preparationMutex.withLock {
                if (requests.get() != requested) return@withLock
                val session = active ?: return@withLock
                active = null
                closeSession(session)
            }
        }
    }

    override fun close() = release()

    private fun resolveServer(uri: Uri): SmbServer {
        val host = uri.host?.unbracket() ?: throw SmbSetupException("네트워크 폴더 설정이 없습니다")
        val server = when (uri.scheme) {
            "smb" -> {
                val port = uri.port.takeIf { it > 0 } ?: 445
                val share = uri.pathSegments.firstOrNull()
                if (share == null) null else servers.find(host, port, share)
            }
            "dav", "davs" -> {
                val secure = uri.scheme == "davs"
                val port = uri.port.takeIf { it > 0 } ?: if (secure) 5006 else 5005
                servers.findWebDav(host, port, secure, uri.pathSegments.joinToString("/"))
            }
            else -> null
        }
        return server ?: throw SmbSetupException("네트워크 폴더 설정이 없습니다")
    }

    /** The client's path: relative to the share (SMB) or the start path (WebDAV), like the browser's path. */
    private fun relativePathFor(server: SmbServer, uri: Uri): String = when (server.protocol) {
        FolderProtocol.SMB -> uri.pathSegments.drop(1).joinToString("/")
        FolderProtocol.WEBDAV -> uri.pathSegments.drop(server.shareSegments().size).joinToString("/")
    }

    private fun matches(server: SmbServer, uri: Uri): Boolean {
        if (uri.host?.unbracket()?.equals(server.host.unbracket(), ignoreCase = true) != true) return false
        return when (server.protocol) {
            FolderProtocol.SMB -> {
                val port = uri.port.takeIf { it > 0 } ?: 445
                val share = uri.pathSegments.firstOrNull() ?: return false
                uri.scheme == "smb" && port == server.port && share.equals(server.share, ignoreCase = true)
            }
            FolderProtocol.WEBDAV -> {
                val port = uri.port.takeIf { it > 0 } ?: server.defaultPort()
                val share = server.shareSegments()
                uri.scheme == (if (server.secure) "davs" else "dav") &&
                    port == server.port &&
                    uri.pathSegments.take(share.size) == share
            }
        }
    }

    /**
     * Reuses the connection only for unchanged settings and password. A dead reused session is
     * dropped and reconnected once with the current settings.
     */
    private fun openSession(server: SmbServer, digest: String, password: CharArray, relativePath: String): ActiveSession {
        active?.let { existing ->
            if (existing.matches(server, digest) && runCatching { existing.client.getFileSize(relativePath) }.isSuccess) {
                return existing
            }
            active = null
            closeSession(existing)
        }

        val client = clientFactory.open(server, password)
        val streamServer = SmbStreamServer(
            dataSource = client,
            keySegments = streamKeySegments(server),
            token = servers.streamToken(),
            listenPort = serverPort,
        )
        try {
            // Authenticate before publishing a playable stream.
            client.getFileSize(relativePath)
            streamServer.start()
        } catch (e: Exception) {
            runCatching { streamServer.close() }
            runCatching { client.close() }
            throw e
        }
        return ActiveSession(server, digest, client, streamServer).also { active = it }
    }

    /**
     * URL segments between the token and the file: [authority, share] for SMB (the original format,
     * so existing resume keys stay valid), or [scheme, host:port, start path...] for WebDAV.
     */
    private fun streamKeySegments(server: SmbServer): List<String> = when (server.protocol) {
        FolderProtocol.SMB -> listOf(
            if (server.port == 445) server.host else "${server.host}:${server.port}",
            server.share,
        )
        FolderProtocol.WEBDAV -> buildList {
            add(if (server.secure) "davs" else "dav")
            add("${server.host}:${server.port}")
            addAll(server.shareSegments())
        }
    }

    /** WebDAV certificate and authentication failures become a setup message the player can show. */
    private fun Throwable.asSetupFailure(): Throwable {
        var cause: Throwable? = this
        while (cause != null) {
            when (cause) {
                is UntrustedCertificateException -> return SmbSetupException(
                    if (cause.pinMismatch) {
                        "서버 인증서가 바뀌었습니다. 네트워크 폴더를 편집해 다시 확인하세요"
                    } else {
                        "서버 인증서를 확인해야 합니다. 네트워크 폴더를 편집해 확인하세요"
                    }
                )
                is WebDavAuthException -> return SmbSetupException("네트워크 폴더 로그인에 실패했습니다")
            }
            cause = cause.cause
        }
        return this
    }

    private fun closeSession(session: ActiveSession) {
        runCatching { session.streamServer.close() }
        runCatching { session.client.close() }
    }

    private fun collectSubtitles(
        session: ActiveSession,
        server: SmbServer,
        videoName: String,
        relativePath: String,
        charsetFor: (String) -> Charset?,
    ): List<SidecarFile> {
        val parent = relativePath.substringBeforeLast('/', "")
        val entries = runCatching { session.client.list(parent) }.getOrNull().orEmpty()
        val byName = entries.associateBy { it.name }
        return SubtitleMatcher.match(videoName, entries.filter { !it.isDirectory }.map { it.name })
            .mapNotNull { name ->
                val entry = byName[name] ?: return@mapNotNull null
                if (entry.size > SidecarCache.MAX_SUBTITLE_BYTES) return@mapNotNull null
                val path = if (parent.isEmpty()) name else "$parent/$name"
                val uri = server.uriFor(path)
                val bytes = runCatching { session.client.readFile(path, SidecarCache.MAX_SUBTITLE_BYTES) }
                    .getOrNull() ?: return@mapNotNull null
                runCatching { cache.write("smb", uri.toString(), uri, name, bytes, charsetFor(uri.toString())) }
                    .getOrNull()
            }
    }

    /** Same folder and its fonts/ child; an empty list still clears the previous video's fonts. */
    private fun stageFonts(session: ActiveSession, relativePath: String, shouldCommit: () -> Boolean) {
        val parent = relativePath.substringBeforeLast('/', "")
        val entries = runCatching { session.client.list(parent) }.getOrNull().orEmpty()
        val candidates = buildList {
            entries.filter { !it.isDirectory && isFont(it.name) }.forEach { entry ->
                add(entry to if (parent.isEmpty()) entry.name else "$parent/${entry.name}")
            }
            entries.firstOrNull { it.isDirectory && it.name.equals("fonts", ignoreCase = true) }?.let { fonts ->
                val fontsPath = if (parent.isEmpty()) fonts.name else "$parent/${fonts.name}"
                runCatching { session.client.list(fontsPath) }.getOrNull().orEmpty()
                    .filter { !it.isDirectory && isFont(it.name) }
                    .forEach { add(it to "$fontsPath/${it.name}") }
            }
        }.distinctBy { (entry, _) -> entry.name.lowercase() }
        cache.stageFonts(
            candidates.map { (entry, path) ->
                FontSource(entry.name, entry.size) { SmbInputStream(session.client.openReader(path)) }
            },
            shouldCommit = shouldCommit,
        )
    }

    private fun isFont(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase() in SidecarCache.FONT_EXTENSIONS

    /** Hashes the password without keeping a plaintext copy; the encoder buffer is wiped too. */
    private fun passwordDigest(password: CharArray): String {
        val encoded = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(password))
        val bytes = ByteArray(encoded.remaining())
        try {
            encoded.get(bytes)
            return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        } finally {
            if (encoded.hasArray()) encoded.array().fill(0)
            bytes.fill(0)
        }
    }

    private companion object {
        const val TAG = "DalbitSmb"
    }
}

/** Android keeps the brackets of an IPv6 literal in [Uri.getHost]; server settings store the bare host. */
private fun String.unbracket(): String = removePrefix("[").removeSuffix("]")

/** Bridges a streamed [SmbReader] to the [InputStream] that font staging copies from. */
private class SmbInputStream(private val reader: SmbReader) : InputStream() {
    private val buffer = ByteArray(64 * 1024)
    private var bufferOffset = 0
    private var bufferLength = 0
    private var position = 0L
    private var finished = false

    override fun read(): Int {
        if (read(buffer, 0, 1) < 0) return -1
        return buffer[0].toInt() and 0xFF
    }

    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bufferOffset >= bufferLength) {
            if (finished) return -1
            val read = reader.read(position, buffer, buffer.size)
            if (read <= 0) {
                finished = true
                return -1
            }
            position += read
            bufferOffset = 0
            bufferLength = read
        }
        val count = minOf(length, bufferLength - bufferOffset)
        System.arraycopy(buffer, bufferOffset, target, offset, count)
        bufferOffset += count
        return count
    }

    override fun close() = reader.close()
}
