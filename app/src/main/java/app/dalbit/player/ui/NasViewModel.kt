package app.dalbit.player.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dalbit.player.data.CredentialRepository
import app.dalbit.player.data.SmbServer
import app.dalbit.player.data.SmbServerStore
import app.dalbit.player.data.uriFor
import app.dalbit.player.net.SmbConfig
import app.dalbit.player.net.SmbDataSource
import app.dalbit.player.net.SmbEntry
import app.dalbit.player.playback.VideoFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CREDENTIAL_PREFIX = "smb:"
private const val CONNECT_FAILED = "NAS에 연결할 수 없습니다"
private const val FOLDER_FAILED = "폴더를 열 수 없습니다"
private const val NO_PASSWORD = "비밀번호를 입력하세요"

/** One folder listing while browsing a NAS server; [path] is relative to the share. */
data class NasBrowserState(
    val server: SmbServer,
    val path: String,
    val entries: List<SmbEntry>,
    val loading: Boolean,
    val error: String?,
)

class NasViewModel(
    private val store: SmbServerStore,
    private val credentials: CredentialRepository,
    private val dataSourceFactory: (SmbConfig) -> SmbDataSource,
) : ViewModel() {
    private val mutableServers = MutableStateFlow(store.all())
    val servers: StateFlow<List<SmbServer>> = mutableServers.asStateFlow()

    private val mutableBrowser = MutableStateFlow<NasBrowserState?>(null)
    val browser: StateFlow<NasBrowserState?> = mutableBrowser.asStateFlow()

    /**
     * Browser connection; separate from playback and open only while the browser is.
     * Written on the main thread only, used by SMB calls on IO.
     */
    private var connection: SmbDataSource? = null

    /** Closes connections off the main thread and outlives viewModelScope, so onCleared cannot cancel a close. */
    private val closer = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Main-thread counter: a background result is applied only while its token is still current. */
    private var generation = 0L

    fun saveServer(server: SmbServer, password: CharArray?) {
        // The last folder is remembered by the browser, never edited in the dialog, so keep the stored one.
        val storedPath = store.find(server.id)?.lastPath
        store.save(server.copy(lastPath = storedPath ?: server.lastPath))
        if (password != null) {
            try {
                credentials.savePassword(CREDENTIAL_PREFIX + server.id, password)
            } finally {
                password.fill('\u0000')
            }
        }
        mutableServers.value = store.all()
    }

    fun removeServer(id: String) {
        store.remove(id)
        credentials.removePassword(CREDENTIAL_PREFIX + id)
        mutableServers.value = store.all()
        if (mutableBrowser.value?.server?.id == id) closeBrowser()
    }

    fun openServer(id: String) {
        val server = store.find(id) ?: return
        val token = ++generation
        takeConnection()?.let(::closeLater)
        mutableBrowser.value = NasBrowserState(server, server.lastPath, emptyList(), loading = true, error = null)
        viewModelScope.launch(Dispatchers.IO) {
            val password = credentials.getPassword(CREDENTIAL_PREFIX + id)
            if (password == null) {
                publish(token) { it?.copy(loading = false, error = NO_PASSWORD) }
                return@launch
            }
            val dataSource = try {
                dataSourceFactory(
                    SmbConfig(
                        host = server.host,
                        port = server.port,
                        share = server.share,
                        username = server.username,
                        domain = server.domain,
                        password = password,
                    )
                )
            } catch (_: Exception) {
                null
            } finally {
                password.fill('\u0000')
            }
            if (dataSource == null) {
                publish(token) { it?.copy(loading = false, error = CONNECT_FAILED) }
                return@launch
            }
            // The token is rechecked on the main thread, so a browser closed meanwhile never gets this connection.
            // Cancellation (onCleared) also lands here: the new connection must still be closed.
            val adopted = try {
                adopt(token, dataSource)
            } catch (t: Throwable) {
                closeLater(dataSource)
                throw t
            }
            if (!adopted) {
                closeLater(dataSource)
                return@launch
            }
            var path = server.lastPath
            var entries = listOrNull(dataSource, path)
            if (entries == null && path.isNotEmpty()) {
                path = ""
                entries = listOrNull(dataSource, path)
            }
            publish(token) { state ->
                state?.copy(
                    path = path,
                    entries = entries.orEmpty(),
                    loading = false,
                    error = if (entries == null) CONNECT_FAILED else null,
                )
            }
        }
    }

    fun openFolder(name: String) {
        val state = mutableBrowser.value ?: return
        if (state.loading) return
        navigate(state.server, if (state.path.isEmpty()) name else "${state.path}/$name")
    }

    fun goUp() {
        val state = mutableBrowser.value ?: return
        if (connection == null) {
            // Nothing to navigate: the connection failed or was never made.
            closeBrowser()
            return
        }
        if (state.path.isEmpty()) return
        navigate(state.server, state.path.substringBeforeLast('/', ""))
    }

    fun closeBrowser() {
        ++generation
        mutableBrowser.value = null
        val dataSource = takeConnection() ?: return
        closeLater(dataSource)
    }

    fun videoUri(entry: SmbEntry): Uri {
        val state = checkNotNull(mutableBrowser.value) { "no open NAS browser" }
        return state.server.uriFor(if (state.path.isEmpty()) entry.name else "${state.path}/${entry.name}")
    }

    private fun navigate(server: SmbServer, path: String) {
        val dataSource = connection ?: return
        val token = ++generation
        mutableBrowser.value = mutableBrowser.value?.copy(path = path, entries = emptyList(), loading = true, error = null)
        viewModelScope.launch(Dispatchers.IO) {
            val entries = listOrNull(dataSource, path)
            if (entries == null) {
                publish(token) { it?.copy(loading = false, error = FOLDER_FAILED) }
                return@launch
            }
            withContext(Dispatchers.Main.immediate) {
                if (token != generation) return@withContext
                // Only the folder still shown is remembered; a superseded listing must not overwrite it.
                store.setLastPath(server.id, path)
                mutableBrowser.value = mutableBrowser.value?.copy(path = path, entries = entries, loading = false, error = null)
                // The dialog starts from this list, so it must carry the folder the browser just remembered.
                mutableServers.value = store.all()
            }
        }
    }

    /** Applies a browser change on the main thread; false once a newer action superseded [token]. */
    private suspend fun publish(token: Long, transform: (NasBrowserState?) -> NasBrowserState?): Boolean =
        withContext(Dispatchers.Main.immediate) {
            if (token != generation) return@withContext false
            mutableBrowser.value = transform(mutableBrowser.value)
            true
        }

    /** Takes ownership of a new connection on the main thread; false when it arrived too late. */
    private suspend fun adopt(token: Long, dataSource: SmbDataSource): Boolean =
        withContext(Dispatchers.Main.immediate) {
            if (token != generation) return@withContext false
            connection = dataSource
            true
        }

    private fun listOrNull(dataSource: SmbDataSource, path: String): List<SmbEntry>? = try {
        listFolder(dataSource, path)
    } catch (_: Exception) {
        null
    }

    private fun listFolder(dataSource: SmbDataSource, path: String): List<SmbEntry> =
        dataSource.list(path)
            .filter { it.isDirectory || VideoFiles.isVideo(it.name) }
            .sortedWith(compareBy<SmbEntry> { !it.isDirectory }.thenBy(VideoFiles.naturalOrder) { it.name })

    private fun takeConnection(): SmbDataSource? = connection.also { connection = null }

    private fun closeLater(dataSource: SmbDataSource) {
        closer.launch {
            try {
                dataSource.close()
            } catch (_: Exception) {
                // The connection is gone either way.
            }
        }
    }

    override fun onCleared() {
        ++generation
        takeConnection()?.let(::closeLater)
        super.onCleared()
    }
}
