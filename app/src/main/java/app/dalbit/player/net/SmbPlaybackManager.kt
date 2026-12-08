package app.dalbit.player.net

import android.content.Context
import android.net.Uri
import android.util.Log
import app.dalbit.player.subtitles.SubtitleNormalizer
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

data class SmbStreamResult(
    val streamUri: Uri,
    val subtitleFiles: List<File>
)

class SmbPlaybackManager(
    private val context: Context? = null,
    private val customCacheDir: File? = null,
    private val serverPort: Int = 8920,
    private val clientFactory: ((SmbConfig) -> SmbDataSource)? = null
) : Closeable {

    private val preparationMutex = Mutex()
    private var currentServer: SmbStreamServer? = null
    private var currentClient: Closeable? = null

    private fun getCacheDir(): File {
        return customCacheDir ?: context?.cacheDir ?: File(System.getProperty("java.io.tmpdir"), "dalbit_cache")
    }

    suspend fun prepareSmbStream(smbUri: Uri): SmbStreamResult = preparationMutex.withLock {
        try {
            withContext(Dispatchers.IO) {
                val host = smbUri.host ?: "NAS-IP"
                val segments = smbUri.pathSegments
                val share = segments.firstOrNull() ?: "Storage"
                val relativePath = segments.drop(1).joinToString("/")

                stop()

                val securePassword = context?.let {
                    app.dalbit.player.data.EncryptedCredentialRepository(it).getPassword("smb_default")?.let { chars ->
                        val s = String(chars)
                        chars.fill('0')
                        s
                    }
                } ?: ""

                val config = SmbConfig(
                    host = host,
                    share = share,
                    username = "gord1128",
                    password = securePassword,
                    domain = "",
                    port = 445
                )

                val dataSource: SmbDataSource = if (clientFactory != null) {
                    clientFactory.invoke(config)
                } else {
                    val client = SmbClient(config)
                    currentClient = client
                    client
                }
                if (dataSource is Closeable && clientFactory != null) {
                    currentClient = dataSource
                }

                try {
                    dataSource.getFileSize(relativePath) // Authenticate before publishing a playable stream.
                } catch (e: Exception) {
                    stop()
                    throw e
                }
                coroutineContext.ensureActive()
                val server = SmbStreamServer(dataSource, port = serverPort)
                server.start()
                currentServer = server

                val streamUrl = server.getStreamUrl(relativePath)
                Log.i("SmbStreamServer", "Streaming started: $streamUrl (proxy-ready)")

                val normalizedSubFiles = mutableListOf<File>()
                try {
                    val matchingSubtitles = server.findMatchingSubtitles(relativePath)
                    val parentPath = if (relativePath.contains('/')) relativePath.substringBeforeLast('/') else ""
                    val cacheSubDir = File(getCacheDir(), "subtitles").apply { mkdirs() }

                    for (subName in matchingSubtitles) {
                        val fullSubPath = if (parentPath.isNotEmpty()) "$parentPath/$subName" else subName
                        val rawBytes = dataSource.readFile(fullSubPath)
                        val normalized = SubtitleNormalizer.normalize(rawBytes, subName)
                        val subFile = File(cacheSubDir, subName)
                        subFile.writeText(normalized.cleanText, Charsets.UTF_8)
                        normalizedSubFiles.add(subFile)
                        Log.i("SubtitleNormalizer", "sub-add: ${subFile.absolutePath}")
                    }
                } catch (e: Exception) {
                    Log.w("SmbStreamServer", "Failed to fetch matching subtitles: ${e.message}")
                }

                coroutineContext.ensureActive()
                SmbStreamResult(Uri.parse(streamUrl), normalizedSubFiles)
            }
        } catch (e: Exception) {
            stop()
            throw e
        }
    }

    fun stop() {
        try {
            currentServer?.stop()
        } catch (_: Exception) {}
        try {
            currentClient?.close()
        } catch (_: Exception) {}
        currentServer = null
        currentClient = null
    }

    override fun close() {
        stop()
    }
}
