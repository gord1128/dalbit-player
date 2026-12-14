package app.dalbit.player.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dalbit.player.data.CredentialRepository
import app.dalbit.player.data.FolderPin
import app.dalbit.player.data.FolderProtocol
import app.dalbit.player.data.SmbServer
import app.dalbit.player.data.SmbServerStore
import app.dalbit.player.data.uriFor
import app.dalbit.player.net.RemoteClientFactory
import app.dalbit.player.net.SmbDataSource
import app.dalbit.player.net.SmbEntry
import app.dalbit.player.net.UntrustedCertificateException
import app.dalbit.player.net.WebDavAuthException
import app.dalbit.player.playback.VideoFiles
import app.dalbit.player.subtitles.SubtitleMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CREDENTIAL_PREFIX = "smb:"
private const val CONNECT_FAILED = "네트워크 폴더에 연결할 수 없습니다"
private const val LOGIN_FAILED = "네트워크 폴더 로그인에 실패했습니다"
private const val SAVE_LOGIN_FAILED = "로그인에 실패했습니다"
private const val CERT_CHANGED = "서버 인증서가 바뀌었습니다. 네트워크 폴더를 편집해 다시 확인하세요"
private const val CERT_UNKNOWN = "서버 인증서를 확인해야 합니다. 네트워크 폴더를 편집해 확인하세요"
private const val FOLDER_FAILED = "폴더를 열 수 없습니다"
private const val NO_PASSWORD = "비밀번호를 입력하세요"

/** One folder listing while browsing a network folder; [path] is relative to the share (WebDAV: the start path). */
data class NasBrowserState(
    val server: SmbServer,
    val path: String,
    val entries: List<SmbEntry>,
    val loading: Boolean,
    val error: String?,
)

/** A WebDAV certificate waiting for the user's decision; the password stays inside the view model. */
data class TrustPrompt(
    val server: SmbServer,
    val sha256: String,
    val subject: String,
    val notAfter: Long,
    val pinMismatch: Boolean,
)

class NasViewModel(
    private val store: SmbServerStore,
    private val credentials: CredentialRepository,
    private val clients: RemoteClientFactory,
) : ViewModel() {
    private val mutableServers = MutableStateFlow(store.all())
    val servers: StateFlow<List<SmbServer>> = mutableServers.asStateFlow()

    /** Sidebar pins, in the order they were pinned. */
    private val mutablePins = MutableStateFlow(store.pins())
    val pins: StateFlow<List<FolderPin>> = mutablePins.asStateFlow()

    private val mutableBrowser = MutableStateFlow<NasBrowserState?>(null)
    val browser: StateFlow<NasBrowserState?> = mutableBrowser.asStateFlow()

    /** True while a WebDAV folder is tried before saving. */
    private val mutableSaving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = mutableSaving.asStateFlow()

    /** Set when the server presented a certificate the user must accept before it can be saved. */
    private val mutableTrust = MutableStateFlow<TrustPrompt?>(null)
    val trustPrompt: StateFlow<TrustPrompt?> = mutableTrust.asStateFlow()

    private val mutableSaveError = MutableStateFlow<String?>(null)
    val saveError: StateFlow<String?> = mutableSaveError.asStateFlow()

    /** Bumped after every successful save, so the dialog can close once the folder is really stored. */
    private val mutableSaveVersion = MutableStateFlow(0L)
    val saveVersion: StateFlow<Long> = mutableSaveVersion.asStateFlow()

    /**
     * Browser connection; separate from playback and open only while the browser is.
     * Written on the main thread only, used by network calls on IO.
     */
    private var connection: SmbDataSource? = null

    /** Closes connections off the main thread and outlives viewModelScope, so onCleared cannot cancel a close. */
    private val closer = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Main-thread counter: a background result is applied only while its token is still current. */
    private var generation = 0L

    /** The password of the pending certificate prompt, kept off [TrustPrompt] so the UI never holds plaintext. */
    private var trustPassword: CharArray? = null

    fun saveServer(server: SmbServer, password: CharArray?) {
        if (mutableSaving.value) return
        if (server.protocol == FolderProtocol.SMB) {
            save(server, password)
            return
        }
        // WebDAV is tried once before saving, so a bad address, login or certificate never lands in the list.
        val storedPath = store.find(server.id)?.lastPath
        val target = server.copy(lastPath = storedPath ?: server.lastPath).normalized()
        val secret = password ?: credentials.getPassword(CREDENTIAL_PREFIX + server.id) ?: CharArray(0)
        mutableSaving.value = true
        mutableSaveError.value = null
        viewModelScope.launch {
            try {
                val failure = withContext(Dispatchers.IO) { probe(target, secret) }
                withContext(Dispatchers.Main.immediate) { mutableSaving.value = false }
                val untrusted = failure?.untrusted()
                when {
                    failure == null -> save(target, secret)
                    untrusted != null -> {
                        clearTrust()
                        trustPassword = secret.copyOf()
                        mutableTrust.value = TrustPrompt(
                            server = target,
                            sha256 = untrusted.sha256,
                            subject = untrusted.subject,
                            notAfter = untrusted.notAfter,
                            pinMismatch = untrusted.pinMismatch,
                        )
                    }
                    failure.isAuthFailure() -> mutableSaveError.value = SAVE_LOGIN_FAILED
                    else -> mutableSaveError.value = CONNECT_FAILED
                }
            } finally {
                secret.fill('\u0000')
            }
        }
    }

    /** Accepts the certificate shown in [trustPrompt] and saves the folder after a second connection test. */
    fun trustCertificate() {
        val prompt = mutableTrust.value ?: return
        val secret = trustPassword
        if (secret == null) {
            clearTrust()
            return
        }
        mutableTrust.value = null
        trustPassword = null
        if (mutableSaving.value) {
            secret.fill('\u0000')
            return
        }
        // saveServer tests the connection asynchronously and wipes [secret] once it is done with it.
        saveServer(prompt.server.copy(certSha256 = prompt.sha256), secret)
    }

    fun dismissTrust() {
        clearTrust()
    }

    private fun clearTrust() {
        trustPassword?.fill('\u0000')
        trustPassword = null
        mutableTrust.value = null
    }

    fun dismissSaveError() {
        mutableSaveError.value = null
    }

    fun removeServer(id: String) {
        store.remove(id)
        credentials.removePassword(CREDENTIAL_PREFIX + id)
        mutableServers.value = store.all()
        mutablePins.value = store.pins()
        if (mutableBrowser.value?.server?.id == id) closeBrowser()
    }

    fun openServer(id: String) {
        val server = store.find(id) ?: return
        open(server, server.lastPath)
    }

    /**
     * Opens [id] at [path] (relative to the share, "" for the root) instead of its remembered folder.
     * A path that no longer lists falls back to the root, the same way a server open does.
     */
    fun openServerAt(id: String, path: String) {
        val server = store.find(id) ?: return
        open(server, path.trim('/'))
    }

    /** Moves the open browser to an ancestor path (breadcrumb); a failed connection reopens the server there. */
    fun openPath(path: String) {
        val state = mutableBrowser.value ?: return
        if (state.loading) return
        val target = path.trim('/')
        if (target == state.path) return
        if (connection == null) {
            openServerAt(state.server.id, target)
        } else {
            navigate(state.server, target)
        }
    }

    /** Pins or unpins the folder the browser is showing (server + relative path). */
    fun togglePin() {
        val state = mutableBrowser.value ?: return
        val pin = FolderPin(state.server.id, state.path)
        if (pin in mutablePins.value) {
            store.removePin(pin.serverId, pin.path)
        } else {
            store.addPin(pin.serverId, pin.path)
        }
        mutablePins.value = store.pins()
    }

    fun addPin(serverId: String, path: String) {
        store.addPin(serverId, path)
        mutablePins.value = store.pins()
    }

    fun removePin(serverId: String, path: String) {
        store.removePin(serverId, path)
        mutablePins.value = store.pins()
    }

    private fun open(server: SmbServer, requestedPath: String) {
        val token = ++generation
        takeConnection()?.let(::closeLater)
        mutableBrowser.value = NasBrowserState(server, requestedPath, emptyList(), loading = true, error = null)
        viewModelScope.launch(Dispatchers.IO) {
            val password = credentials.getPassword(CREDENTIAL_PREFIX + server.id)
            if (password == null) {
                publish(token) { it?.copy(loading = false, error = NO_PASSWORD) }
                return@launch
            }
            var failure: Exception? = null
            val dataSource = try {
                clients.open(server, password)
            } catch (e: Exception) {
                failure = e
                null
            } finally {
                password.fill('\u0000')
            }
            if (dataSource == null) {
                publish(token) { it?.copy(loading = false, error = failure?.describe() ?: CONNECT_FAILED) }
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
            var path = requestedPath
            var listed = listResult(dataSource, path)
            if (listed.isFailure && path.isNotEmpty()) {
                path = ""
                listed = listResult(dataSource, path)
            }
            publish(token) { state ->
                state?.copy(
                    path = path,
                    entries = listed.getOrNull().orEmpty(),
                    loading = false,
                    error = listed.exceptionOrNull()?.describe(),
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

    /** Retries the folder the browser is showing after a failed connection or listing. */
    fun retry() {
        val state = mutableBrowser.value ?: return
        if (state.loading) return
        val dataSource = connection
        if (dataSource != null && state.error != null) {
            navigate(state.server, state.path)
        } else {
            // A failed connection has no data source left; opening the server again also retries
            // the folder it last remembered (which is the folder that failed to connect).
            openServer(state.server.id)
        }
    }

    fun closeBrowser() {
        ++generation
        mutableBrowser.value = null
        val dataSource = takeConnection() ?: return
        closeLater(dataSource)
    }

    fun videoUri(entry: SmbEntry): Uri {
        val state = checkNotNull(mutableBrowser.value) { "no open network folder browser" }
        return state.server.uriFor(if (state.path.isEmpty()) entry.name else "${state.path}/${entry.name}")
    }

    private fun save(server: SmbServer, password: CharArray?) {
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
        mutableSaveVersion.value += 1
    }

    /** The same rules [SmbServerStore] applies on save, so the test connection reaches the stored address. */
    private fun SmbServer.normalized(): SmbServer {
        val trimmedHost = host.trim().removePrefix("[").removeSuffix("]")
        return copy(
            name = name.trim().ifEmpty { trimmedHost },
            host = trimmedHost,
            share = share.trim().trim('/', '\\'),
        )
    }

    /** Lists the start path of [server] and closes the test connection; returns the failure, or null on success. */
    private fun probe(server: SmbServer, password: CharArray): Exception? {
        val dataSource = try {
            clients.open(server, password)
        } catch (e: Exception) {
            return e
        }
        return try {
            dataSource.list("")
            null
        } catch (e: Exception) {
            e
        } finally {
            try {
                dataSource.close()
            } catch (_: Exception) {
                // The test connection is gone either way.
            }
        }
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

    private fun listResult(dataSource: SmbDataSource, path: String): Result<List<SmbEntry>> =
        runCatching { listFolder(dataSource, path) }

    private fun listOrNull(dataSource: SmbDataSource, path: String): List<SmbEntry>? =
        listResult(dataSource, path).getOrNull()

    /** Folders, videos and subtitles; the browser folds each subtitle into its video's row. */
    private fun listFolder(dataSource: SmbDataSource, path: String): List<SmbEntry> =
        dataSource.list(path)
            .filter {
                it.isDirectory || VideoFiles.isVideo(it.name) ||
                    it.name.substringAfterLast('.', "").lowercase() in SubtitleMatcher.SUBTITLE_EXTENSIONS
            }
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
        dismissTrust()
        super.onCleared()
    }
}

private fun Throwable.untrusted(): UntrustedCertificateException? =
    generateSequence(this) { it.cause }.filterIsInstance<UntrustedCertificateException>().firstOrNull()

private fun Throwable.isAuthFailure(): Boolean =
    generateSequence(this) { it.cause }.any { it is WebDavAuthException }

private fun Throwable.describe(): String = when {
    untrusted()?.pinMismatch == true -> CERT_CHANGED
    untrusted() != null -> CERT_UNKNOWN
    isAuthFailure() -> LOGIN_FAILED
    else -> CONNECT_FAILED
}
