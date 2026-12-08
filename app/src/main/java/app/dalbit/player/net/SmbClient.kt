package app.dalbit.player.net

import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.util.EnumSet

interface SmbDataSource {
    fun getFileSize(path: String): Long
    fun readRange(path: String, start: Long, length: Long): ByteArray
    fun listSiblingFiles(path: String): List<String>
    fun readFile(path: String): ByteArray
}

data class SmbConfig(
    val host: String = "NAS-IP",
    val share: String = "Storage",
    val username: String = "gord1128",
    val password: String = "",
    val domain: String = "",
    val port: Int = 445
)

class SmbClient(private val config: SmbConfig) : SmbDataSource, Closeable {

    private val client = SMBClient()
    private var connection: Connection? = null
    private var session: Session? = null
    private var diskShare: DiskShare? = null

    @Synchronized
    private fun ensureConnected(): DiskShare {
        val currentShare = diskShare
        if (currentShare != null && currentShare.isConnected) {
            return currentShare
        }

        closeQuietly()

        val conn = client.connect(config.host, config.port)
        val auth = AuthenticationContext(config.username, config.password.toCharArray(), config.domain)
        val sess = conn.authenticate(auth)
        val share = sess.connectShare(config.share) as DiskShare

        connection = conn
        session = sess
        diskShare = share
        return share
    }

    private fun normalizePath(path: String): String {
        return path.trimStart('/').replace('/', '\\')
    }

    override fun getFileSize(path: String): Long {
        val share = ensureConnected()
        val normalized = normalizePath(path)
        val fileInfo = share.getFileInformation(normalized)
        return fileInfo.standardInformation.endOfFile
    }

    override fun readRange(path: String, start: Long, length: Long): ByteArray {
        val share = ensureConnected()
        val normalized = normalizePath(path)
        val file = share.openFile(
            normalized,
            EnumSet.of(com.hierynomus.msdtyp.AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null
        )

        file.use {
            val buffer = ByteArray(length.toInt())
            var totalRead = 0
            while (totalRead < length) {
                val toRead = (length - totalRead).toInt().coerceAtMost(64 * 1024)
                val read = file.read(buffer, start + totalRead, totalRead, toRead)
                if (read <= 0) break
                totalRead += read
            }
            return if (totalRead == buffer.size) buffer else buffer.copyOf(totalRead)
        }
    }

    override fun listSiblingFiles(path: String): List<String> {
        val share = ensureConnected()
        val normalized = normalizePath(path)
        val parentDir = if (normalized.contains('\\')) {
            normalized.substringBeforeLast('\\')
        } else {
            ""
        }

        val entries: List<FileIdBothDirectoryInformation> = share.list(parentDir)
        return entries
            .filter { it.fileName != "." && it.fileName != ".." }
            .map { it.fileName }
    }

    override fun readFile(path: String): ByteArray {
        val size = getFileSize(path)
        return readRange(path, 0, size)
    }

    @Synchronized
    private fun closeQuietly() {
        try { diskShare?.close() } catch (_: Exception) {}
        try { session?.close() } catch (_: Exception) {}
        try { connection?.close() } catch (_: Exception) {}
        diskShare = null
        session = null
        connection = null
    }

    override fun close() {
        closeQuietly()
        try { client.close() } catch (_: Exception) {}
    }
}
