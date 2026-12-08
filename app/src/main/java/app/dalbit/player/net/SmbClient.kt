package app.dalbit.player.net

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileStandardInformation
import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.protocol.commons.EnumWithValue
import com.hierynomus.protocol.transport.TransportException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig as SmbjConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.common.SMBRuntimeException
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import java.io.Closeable
import java.io.IOException
import java.util.EnumSet
import java.util.concurrent.TimeUnit

data class SmbEntry(val name: String, val isDirectory: Boolean, val size: Long)

interface SmbDataSource : Closeable {
    fun getFileSize(path: String): Long
    fun readRange(path: String, start: Long, length: Long): ByteArray
    fun list(directory: String): List<SmbEntry>
    fun readFile(path: String, limit: Long = 10L * 1024 * 1024): ByteArray
    fun openReader(path: String): SmbReader
}

interface SmbReader : Closeable {
    val size: Long
    fun read(offset: Long, buffer: ByteArray, length: Int): Int
}

class SmbConfig(
    val host: String,
    val port: Int,
    val share: String,
    val username: String,
    val domain: String,
    val password: CharArray
)

class SmbClient(config: SmbConfig) : SmbDataSource, Closeable {

    private val host = config.host
    private val port = config.port
    private val shareName = config.share
    private val username = config.username
    private val domain = config.domain
    private val password = config.password.copyOf()

    private val client = SMBClient(SmbjConfig.builder().withTimeout(15, TimeUnit.SECONDS).build())
    private var connection: Connection? = null
    private var session: Session? = null
    private var diskShare: DiskShare? = null
    private var epoch = 0L
    private var closed = false

    private val hiddenNames = setOf("@eaDir", "#recycle", "#snapshot")

    private class ShareHandle(val share: DiskShare, val epoch: Long)

    private class OpenHandle(val file: File, val epoch: Long)

    @Synchronized
    private fun ensureConnected(): ShareHandle {
        if (closed) throw IllegalStateException("SmbClient is closed")
        val current = diskShare
        if (current != null && current.isConnected && connection?.isConnected == true) {
            return ShareHandle(current, epoch)
        }

        releaseCurrent(force = true)

        val conn = client.connect(host, port)
        try {
            val sess = conn.authenticate(AuthenticationContext(username, password, domain))
            try {
                val share = sess.connectShare(shareName) as DiskShare
                connection = conn
                session = sess
                diskShare = share
                epoch += 1
                return ShareHandle(share, epoch)
            } catch (e: Exception) {
                try { sess.close() } catch (_: Exception) {}
                throw e
            }
        } catch (e: Exception) {
            try { conn.close(true) } catch (_: Exception) {}
            throw e
        }
    }

    /** Must hold the lock. A new epoch makes stale readers stop touching this connection. */
    private fun releaseCurrent(force: Boolean) {
        val share = diskShare
        val sess = session
        val conn = connection
        diskShare = null
        session = null
        connection = null
        if (share != null || sess != null || conn != null) epoch += 1
        if (force) {
            try { conn?.close(true) } catch (_: Exception) {}
            try { share?.close() } catch (_: Exception) {}
            try { sess?.close() } catch (_: Exception) {}
        } else {
            try { share?.close() } catch (_: Exception) {}
            try { sess?.close() } catch (_: Exception) {}
            try { conn?.close(false) } catch (_: Exception) {}
        }
    }

    /**
     * Drops the connection only if no other thread has replaced it since [expectedEpoch];
     * a failed operation on an already-replaced connection must not tear down the new one.
     */
    @Synchronized
    private fun dropConnection(expectedEpoch: Long, force: Boolean) {
        if (closed || epoch != expectedEpoch) return
        releaseCurrent(force)
    }

    @Synchronized
    private fun isEpochCurrent(expectedEpoch: Long): Boolean = !closed && epoch == expectedEpoch

    private fun isRetryable(error: Exception): Boolean {
        if (error is TransportException) return true
        if (error is SMBApiException) {
            return when (error.status) {
                NtStatus.STATUS_USER_SESSION_DELETED,
                NtStatus.STATUS_NETWORK_SESSION_EXPIRED,
                NtStatus.STATUS_NETWORK_NAME_DELETED -> true
                else -> false
            }
        }
        return error is SMBRuntimeException
    }

    private fun <T> withShare(block: (DiskShare) -> T): T {
        var retried = false
        while (true) {
            val handle = ensureConnected()
            try {
                return block(handle.share)
            } catch (e: Exception) {
                if (retried || !isRetryable(e)) throw e
                retried = true
                dropConnection(handle.epoch, force = true)
            }
        }
    }

    private fun normalizePath(path: String): String {
        return path.trimStart('/').replace('/', '\\')
    }

    private fun openFile(share: DiskShare, normalizedPath: String): File {
        return share.openFile(
            normalizedPath,
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null
        )
    }

    private fun openHandle(normalizedPath: String): OpenHandle {
        val handle = ensureConnected()
        return OpenHandle(openFile(handle.share, normalizedPath), handle.epoch)
    }

    override fun getFileSize(path: String): Long = withShare { share ->
        share.getFileInformation(normalizePath(path)).standardInformation.endOfFile
    }

    override fun readRange(path: String, start: Long, length: Long): ByteArray {
        if (length <= 0) return ByteArray(0)
        return withShare { share ->
            openFile(share, normalizePath(path)).use { file ->
                val buffer = ByteArray(length.toInt())
                var totalRead = 0
                while (totalRead < length) {
                    val toRead = (length - totalRead).toInt().coerceAtMost(64 * 1024)
                    val read = file.read(buffer, start + totalRead, totalRead, toRead)
                    if (read <= 0) break
                    totalRead += read
                }
                if (totalRead == buffer.size) buffer else buffer.copyOf(totalRead)
            }
        }
    }

    override fun list(directory: String): List<SmbEntry> = withShare { share ->
        share.list(normalizePath(directory)).mapNotNull { info ->
            val name = info.fileName
            if (name == "." || name == ".." || name.startsWith('.') || name in hiddenNames) {
                null
            } else {
                SmbEntry(
                    name = name,
                    isDirectory = EnumWithValue.EnumUtils.isSet(
                        info.fileAttributes,
                        FileAttributes.FILE_ATTRIBUTE_DIRECTORY
                    ),
                    size = info.endOfFile
                )
            }
        }
    }

    override fun readFile(path: String, limit: Long): ByteArray {
        val size = getFileSize(path)
        if (size > limit) throw IOException("File is too large to read: $size bytes (limit $limit)")
        return readRange(path, 0, size)
    }

    override fun openReader(path: String): SmbReader {
        val normalized = normalizePath(path)
        var retried = false
        while (true) {
            val handle = ensureConnected()
            try {
                val file = openFile(handle.share, normalized)
                val size = try {
                    file.getFileInformation(FileStandardInformation::class.java).endOfFile
                } catch (e: Exception) {
                    try { file.close() } catch (_: Exception) {}
                    throw e
                }
                return SmbFileReader(this, normalized, file, size, handle.epoch)
            } catch (e: Exception) {
                if (retried || !isRetryable(e)) throw e
                retried = true
                dropConnection(handle.epoch, force = true)
            }
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        releaseCurrent(force = true)
        try { client.close() } catch (_: Exception) {}
        password.fill('\u0000')
    }

    private class SmbFileReader(
        private val client: SmbClient,
        private val normalizedPath: String,
        private var file: File,
        override val size: Long,
        private var epoch: Long
    ) : SmbReader {

        private var closed = false

        override fun read(offset: Long, buffer: ByteArray, length: Int): Int {
            if (length <= 0) return 0
            var retried = false
            while (true) {
                if (closed) throw IOException("SmbReader is closed")
                try {
                    val read = file.read(buffer, offset, 0, length)
                    return if (read < 0) -1 else read
                } catch (e: Exception) {
                    if (retried || !client.isRetryable(e)) throw e
                    retried = true
                    // Drop the dead transport first: closing the handle on it would wait for another timeout.
                    client.dropConnection(epoch, force = true)
                    val handle = client.openHandle(normalizedPath)
                    file = handle.file
                    epoch = handle.epoch
                }
            }
        }

        override fun close() {
            if (closed) return
            closed = true
            // A newer connection generation already released this handle's share.
            if (!client.isEpochCurrent(epoch)) return
            try { file.close() } catch (_: Exception) {}
        }
    }
}
