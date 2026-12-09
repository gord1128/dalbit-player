package app.dalbit.player.ui

import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import app.dalbit.player.data.CredentialRepository
import app.dalbit.player.data.FolderProtocol
import app.dalbit.player.data.SmbServer
import app.dalbit.player.data.SmbServerStore
import app.dalbit.player.net.SmbDataSource
import app.dalbit.player.net.SmbEntry
import app.dalbit.player.net.SmbReader
import app.dalbit.player.net.UntrustedCertificateException
import app.dalbit.player.net.WebDavAuthException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class NasViewModelTest {
    private lateinit var viewModel: NasViewModel

    @Test
    fun `editing without a password keeps the stored one`() {
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        viewModel = NasViewModel(store, credentials) { _, _ -> error("no connection expected") }
        val server = SmbServer(id = "nas", name = "NAS", host = "nas", share = "Storage", username = "user")

        viewModel.saveServer(server, "secret".toCharArray())
        viewModel.saveServer(server.copy(name = "거실 NAS"), null)

        assertEquals("secret", credentials.getPassword("smb:nas")?.concatToString())
    }

    @Test
    fun `removing a server forgets its password`() {
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        viewModel = NasViewModel(store, credentials) { _, _ -> error("no connection expected") }
        val server = SmbServer(id = "nas", name = "NAS", host = "nas", share = "Storage", username = "user")

        viewModel.saveServer(server, "secret".toCharArray())
        viewModel.removeServer("nas")

        assertNull(store.find("nas"))
        assertNull(credentials.getPassword("smb:nas"))
    }

    @Test
    fun `a server without a stored password reports it instead of connecting`() {
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        var connections = 0
        viewModel = NasViewModel(store, credentials) { _, password ->
            connections++
            FakeDataSource(emptyMap(), password)
        }
        viewModel.saveServer(
            SmbServer(id = "nas", name = "NAS", host = "nas", share = "Storage", username = "user"),
            null,
        )

        viewModel.openServer("nas")

        val state = awaitBrowser()
        assertEquals("비밀번호를 입력하세요", state.error)
        assertEquals(0, connections)
    }

    @Test
    fun `folders come first and only videos follow in natural order`() {
        val entries = listOf(
            SmbEntry(name = "Episode 10.mkv", isDirectory = false, size = 10),
            SmbEntry(name = "Episode 2.mkv", isDirectory = false, size = 10),
            SmbEntry(name = "Season 10", isDirectory = true, size = 0),
            SmbEntry(name = "Season 2", isDirectory = true, size = 0),
            SmbEntry(name = "readme.txt", isDirectory = false, size = 10),
        )
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        credentials.savePassword("smb:nas", "secret".toCharArray())
        var connected: FakeDataSource? = null
        viewModel = NasViewModel(store, credentials) { _, password ->
            FakeDataSource(mapOf("" to entries), password).also { connected = it }
        }
        viewModel.saveServer(
            SmbServer(id = "nas", name = "NAS", host = "nas", share = "Storage", username = "user"),
            null,
        )

        viewModel.openServer("nas")

        val state = awaitBrowser()
        assertNull(state.error)
        assertEquals(
            listOf("Season 2", "Season 10", "Episode 2.mkv", "Episode 10.mkv"),
            state.entries.map { it.name },
        )
        assertEquals("secret", connected?.password)
    }

    @Test
    fun `browser resumes the last folder`() {
        val dataSource = FakeDataSource(
            mapOf(
                "Season 1" to listOf(SmbEntry(name = "ep1.mkv", isDirectory = false, size = 10)),
                "" to listOf(SmbEntry(name = "Season 1", isDirectory = true, size = 0)),
            ),
        )
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        credentials.savePassword("smb:nas", "secret".toCharArray())
        viewModel = NasViewModel(store, credentials) { _, _ -> dataSource }
        viewModel.saveServer(
            SmbServer(
                id = "nas",
                name = "NAS",
                host = "nas",
                share = "Storage",
                username = "user",
                lastPath = "Season 1",
            ),
            null,
        )

        viewModel.openServer("nas")

        val state = awaitBrowser()
        assertNull(state.error)
        assertEquals("Season 1", state.path)
        assertEquals(listOf("ep1.mkv"), state.entries.map { it.name })
    }

    @Test
    fun `a missing last folder falls back to the share root`() {
        val dataSource = FakeDataSource(
            mapOf("" to listOf(SmbEntry(name = "movie.mkv", isDirectory = false, size = 10))),
        )
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        credentials.savePassword("smb:nas", "secret".toCharArray())
        viewModel = NasViewModel(store, credentials) { _, _ -> dataSource }
        viewModel.saveServer(
            SmbServer(
                id = "nas",
                name = "NAS",
                host = "nas",
                share = "Storage",
                username = "user",
                lastPath = "Deleted",
            ),
            null,
        )

        viewModel.openServer("nas")

        val state = awaitBrowser()
        assertNull(state.error)
        assertEquals("", state.path)
        assertEquals(listOf("movie.mkv"), state.entries.map { it.name })
    }

    @Test
    fun `closing the browser closes its connection`() {
        val dataSource = FakeDataSource(
            mapOf("" to listOf(SmbEntry(name = "movie.mkv", isDirectory = false, size = 10))),
        )
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        credentials.savePassword("smb:nas", "secret".toCharArray())
        viewModel = NasViewModel(store, credentials) { _, _ -> dataSource }
        viewModel.saveServer(
            SmbServer(id = "nas", name = "NAS", host = "nas", share = "Storage", username = "user"),
            null,
        )

        viewModel.openServer("nas")
        awaitBrowser()

        viewModel.closeBrowser()

        assertNull(viewModel.browser.value)
        awaitClosed(dataSource)
        assertTrue(dataSource.closed)
    }

    @Test
    fun `browser video uri points into the open folder`() {
        val dataSource = FakeDataSource(
            mapOf(
                "Season 1" to listOf(
                    SmbEntry(name = "Episode 1.mkv", isDirectory = false, size = 10),
                ),
            ),
        )
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        credentials.savePassword("smb:nas", "secret".toCharArray())
        viewModel = NasViewModel(store, credentials) { _, _ -> dataSource }
        viewModel.saveServer(
            SmbServer(
                id = "nas",
                name = "NAS",
                host = "nas",
                share = "Storage",
                username = "user",
                lastPath = "Season 1",
            ),
            null,
        )

        viewModel.openServer("nas")
        awaitBrowser()

        val uri = viewModel.videoUri(SmbEntry(name = "Episode 1.mkv", isDirectory = false, size = 10))
        assertEquals("smb", uri.scheme)
        assertEquals("nas", uri.host)
        assertEquals(listOf("Storage", "Season 1", "Episode 1.mkv"), uri.pathSegments)
    }

    @Test
    fun `closing while connecting closes the late connection and keeps the browser closed`() {
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        val entered = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val created = AtomicReference<FakeDataSource>()
        viewModel = NasViewModel(store, credentials) { _, password ->
            entered.countDown()
            gate.await()
            FakeDataSource(emptyMap(), password).also { created.set(it) }
        }
        viewModel.saveServer(
            SmbServer(id = "nas", name = "NAS", host = "nas", share = "Storage", username = "user"),
            "secret".toCharArray(),
        )

        viewModel.openServer("nas")
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        viewModel.closeBrowser()
        assertNull(viewModel.browser.value)

        gate.countDown()
        val deadline = System.currentTimeMillis() + 5_000
        while ((created.get()?.closed != true) && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }

        assertTrue(created.get()?.closed == true)
        assertNull(viewModel.browser.value)
    }

    @Test
    fun `saving an edited server keeps the remembered folder`() {
        val dataSource = FakeDataSource(
            mapOf(
                "" to listOf(SmbEntry(name = "Season 1", isDirectory = true, size = 0)),
                "Season 1" to listOf(SmbEntry(name = "ep1.mkv", isDirectory = false, size = 10)),
            ),
        )
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        credentials.savePassword("smb:nas", "secret".toCharArray())
        viewModel = NasViewModel(store, credentials) { _, _ -> dataSource }
        val server = SmbServer(id = "nas", name = "NAS", host = "nas", share = "Storage", username = "user")
        viewModel.saveServer(server, null)

        viewModel.openServer("nas")
        awaitBrowser()
        viewModel.openFolder("Season 1")
        awaitBrowser { it.path == "Season 1" && !it.loading }

        assertEquals("Season 1", viewModel.servers.value.single().lastPath)
        // The dialog's snapshot still carries the old folder.
        viewModel.saveServer(server.copy(name = "거실 NAS"), null)

        assertEquals("Season 1", store.find("nas")?.lastPath)
        assertEquals("거실 NAS", viewModel.servers.value.single().name)
    }

    @Test
    fun `a webdav folder is tried before it is saved`() {
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        viewModel = NasViewModel(store, credentials) { _, password ->
            FakeDataSource(mapOf("" to emptyList()), password)
        }
        val server = SmbServer(
            id = "dav", name = "WebDAV", host = "nas", port = 5006, share = "", username = "user",
            protocol = FolderProtocol.WEBDAV,
        )

        viewModel.saveServer(server, "secret".toCharArray())

        await("save") { viewModel.saveVersion.value == 1L }
        assertEquals(FolderProtocol.WEBDAV, store.find("dav")?.protocol)
        assertEquals("secret", credentials.getPassword("smb:dav")?.concatToString())
    }

    @Test
    fun `an untrusted webdav certificate is not saved before it is trusted`() {
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        var testedCert = ""
        var testedPassword = ""
        viewModel = NasViewModel(store, credentials) { server, password ->
            testedCert = server.certSha256
            testedPassword = String(password)
            if (server.certSha256.isEmpty()) {
                FailingDataSource(
                    UntrustedCertificateException(
                        sha256 = "AABB",
                        subject = "CN=nas",
                        notAfter = 1_800_000_000_000,
                        pinMismatch = false,
                    ),
                    password,
                )
            } else {
                FakeDataSource(mapOf("" to emptyList()), password)
            }
        }
        val server = SmbServer(
            id = "dav", name = "WebDAV", host = "nas", port = 5006, share = "", username = "user",
            protocol = FolderProtocol.WEBDAV,
        )

        viewModel.saveServer(server, "secret".toCharArray())

        val prompt = awaitTrust()
        assertNull(store.find("dav"))
        assertEquals("AABB", prompt.sha256)
        assertEquals("CN=nas", prompt.subject)
        assertEquals(1_800_000_000_000, prompt.notAfter)
        assertTrue(!prompt.pinMismatch)
        assertEquals("", testedCert)

        viewModel.trustCertificate()

        await("save") { store.find("dav") != null }
        assertEquals("AABB", store.find("dav")?.certSha256)
        assertEquals("AABB", testedCert)
        // The retry after trusting must still see the password, not an array wiped before the async test ran.
        assertEquals("secret", testedPassword)
        assertNull(viewModel.trustPrompt.value)
    }

    @Test
    fun `a webdav login failure is reported and not saved`() {
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        viewModel = NasViewModel(store, credentials) { _, password ->
            FailingDataSource(WebDavAuthException(), password)
        }
        val server = SmbServer(
            id = "dav", name = "WebDAV", host = "nas", port = 5006, share = "", username = "user",
            protocol = FolderProtocol.WEBDAV,
        )

        viewModel.saveServer(server, "secret".toCharArray())

        await("error") { viewModel.saveError.value != null }
        assertEquals("로그인에 실패했습니다", viewModel.saveError.value)
        assertNull(store.find("dav"))
        assertTrue(!viewModel.saving.value)
    }

    @Test
    fun `a webdav save normalizes the address before testing it`() {
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        val seen = AtomicReference<SmbServer>()
        viewModel = NasViewModel(store, credentials) { server, password ->
            seen.set(server)
            FakeDataSource(mapOf("" to emptyList()), password)
        }
        val server = SmbServer(
            id = "dav", name = "", host = " nas ", port = 5006, share = "/video/", username = "user",
            protocol = FolderProtocol.WEBDAV,
        )

        viewModel.saveServer(server, "secret".toCharArray())

        await("save") { viewModel.saveVersion.value == 1L }
        assertEquals("nas", seen.get()?.host)
        assertEquals("video", seen.get()?.share)
        assertEquals("nas", seen.get()?.name)
        assertEquals("nas", store.find("dav")?.host)
        assertEquals("video", store.find("dav")?.share)
    }

    @Test
    fun `a second save is ignored while the first one is being tested`() {
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        val entered = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val opens = AtomicInteger()
        viewModel = NasViewModel(store, credentials) { _, password ->
            opens.incrementAndGet()
            entered.countDown()
            gate.await()
            FakeDataSource(mapOf("" to emptyList()), password)
        }
        val first = SmbServer(
            id = "dav-a", name = "A", host = "nas", port = 5006, share = "", username = "user",
            protocol = FolderProtocol.WEBDAV,
        )
        val second = SmbServer(
            id = "dav-b", name = "B", host = "nas", port = 5006, share = "", username = "user",
            protocol = FolderProtocol.WEBDAV,
        )

        viewModel.saveServer(first, "one".toCharArray())
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        viewModel.saveServer(second, "two".toCharArray())
        gate.countDown()

        await("save") { viewModel.saveVersion.value == 1L }
        assertEquals(1, opens.get())
        assertNull(store.find("dav-b"))
    }

    private fun awaitTrust(): TrustPrompt {
        await("trust prompt") { viewModel.trustPrompt.value != null }
        return viewModel.trustPrompt.value ?: throw AssertionError("no trust prompt")
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(5)
        }
        throw AssertionError("$what never reached the expected state")
    }

    /** The browser fills in on IO; the Robolectric main looper has to keep running meanwhile. */
    private fun awaitBrowser(predicate: (NasBrowserState) -> Boolean = { !it.loading }): NasBrowserState {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            val state = viewModel.browser.value
            if (state != null && predicate(state)) return state
            Thread.sleep(5)
        }
        throw AssertionError("browser never reached the expected state: ${viewModel.browser.value}")
    }

    private fun awaitClosed(dataSource: FakeDataSource) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!dataSource.closed && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }
}

private class FakeCredentials : CredentialRepository {
    private val stored = mutableMapOf<String, CharArray>()

    override fun getPassword(key: String): CharArray? = stored[key]?.copyOf()

    override fun savePassword(key: String, password: CharArray) {
        stored[key] = password.copyOf()
    }

    override fun removePassword(key: String) {
        stored.remove(key)
    }
}

private class FailingDataSource(
    private val failure: Exception,
    password: CharArray? = null,
) : SmbDataSource {
    val password: String? = password?.concatToString()

    override fun getFileSize(path: String): Long = throw failure

    override fun readRange(path: String, start: Long, length: Long): ByteArray = throw failure

    override fun readFile(path: String, limit: Long): ByteArray = throw failure

    override fun list(directory: String): List<SmbEntry> = throw failure

    override fun openReader(path: String): SmbReader = throw failure

    override fun close() = Unit
}

private class FakeDataSource(
    private val listings: Map<String, List<SmbEntry>>,
    password: CharArray? = null,
) : SmbDataSource {
    /** The password the browser handed to the client, kept as the client would. */
    val password: String? = password?.concatToString()

    @Volatile
    var closed = false

    override fun getFileSize(path: String): Long = 0

    override fun readRange(path: String, start: Long, length: Long): ByteArray = ByteArray(0)

    override fun readFile(path: String, limit: Long): ByteArray = ByteArray(0)

    override fun list(directory: String): List<SmbEntry> =
        listings[directory] ?: throw java.io.IOException("no folder $directory")

    override fun openReader(path: String): SmbReader = throw UnsupportedOperationException("listing only")

    override fun close() {
        closed = true
    }
}
