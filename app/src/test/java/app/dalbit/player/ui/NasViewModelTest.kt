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
import app.dalbit.player.data.SmbServer
import app.dalbit.player.data.SmbServerStore
import app.dalbit.player.net.SmbConfig
import app.dalbit.player.net.SmbDataSource
import app.dalbit.player.net.SmbEntry
import app.dalbit.player.net.SmbReader
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class NasViewModelTest {
    private lateinit var viewModel: NasViewModel

    @Test
    fun `editing without a password keeps the stored one`() {
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        viewModel = NasViewModel(store, credentials) { error("no connection expected") }
        val server = SmbServer(id = "nas", name = "NAS", host = "nas", share = "Storage", username = "user")

        viewModel.saveServer(server, "secret".toCharArray())
        viewModel.saveServer(server.copy(name = "거실 NAS"), null)

        assertEquals("secret", credentials.getPassword("smb:nas")?.concatToString())
    }

    @Test
    fun `removing a server forgets its password`() {
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        viewModel = NasViewModel(store, credentials) { error("no connection expected") }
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
        viewModel = NasViewModel(store, credentials) {
            connections++
            FakeDataSource(emptyMap(), it)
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
        viewModel = NasViewModel(store, credentials) { config ->
            FakeDataSource(mapOf("" to entries), config).also { connected = it }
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
            config = null,
        )
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        credentials.savePassword("smb:nas", "secret".toCharArray())
        viewModel = NasViewModel(store, credentials) { dataSource }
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
            config = null,
        )
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        credentials.savePassword("smb:nas", "secret".toCharArray())
        viewModel = NasViewModel(store, credentials) { dataSource }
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
            config = null,
        )
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        credentials.savePassword("smb:nas", "secret".toCharArray())
        viewModel = NasViewModel(store, credentials) { dataSource }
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
            config = null,
        )
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        credentials.savePassword("smb:nas", "secret".toCharArray())
        viewModel = NasViewModel(store, credentials) { dataSource }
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
        viewModel = NasViewModel(store, credentials) { config ->
            entered.countDown()
            gate.await()
            FakeDataSource(emptyMap(), config).also { created.set(it) }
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
            config = null,
        )
        val store = SmbServerStore(RuntimeEnvironment.getApplication())
        val credentials = FakeCredentials()
        credentials.savePassword("smb:nas", "secret".toCharArray())
        viewModel = NasViewModel(store, credentials) { dataSource }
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

private class FakeDataSource(
    private val listings: Map<String, List<SmbEntry>>,
    config: SmbConfig?,
) : SmbDataSource {
    /** The password the browser handed to the client, kept as the client would. */
    val password: String? = config?.password?.concatToString()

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
