package app.dalbit.player.net

import android.content.Context
import android.net.Uri
import app.dalbit.player.data.CredentialRepository
import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMBApiException
import app.dalbit.player.data.FolderProtocol
import app.dalbit.player.data.SmbServer
import app.dalbit.player.data.SmbServerStore
import app.dalbit.player.data.uriFor
import app.dalbit.player.subtitles.SidecarCache
import java.io.File
import java.io.IOException
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class SmbPlaybackManagerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private lateinit var servers: SmbServerStore
    private lateinit var credentials: CredentialRepository
    private lateinit var cache: SidecarCache
    private lateinit var fontsDirectory: File

    @Before
    fun setUp() {
        servers = SmbServerStore(context)
        servers.all().forEach { servers.remove(it.id) }
        credentials = MemoryCredentials()
        val cacheDir = tempFolder.newFolder("cache")
        fontsDirectory = File(cacheDir, "fonts")
        cache = SidecarCache(File(cacheDir, "subtitles"), fontsDirectory)
    }

    private fun saveServer(host: String = "nas", port: Int = 445, share: String = "Storage"): SmbServer {
        val server = SmbServer(
            id = "s1",
            name = "NAS",
            host = host,
            port = port,
            share = share,
            username = "user",
        )
        servers.save(server)
        return server
    }

    private fun givePassword(server: SmbServer, password: String = "pw") {
        credentials.savePassword("smb:${server.id}", password.toCharArray())
    }

    private fun saveWebDavServer(
        id: String = "w1",
        share: String = "video/anime",
        port: Int = 5006,
        secure: Boolean = true,
    ): SmbServer {
        val server = SmbServer(
            id = id,
            name = "WebDAV",
            host = "nas",
            port = port,
            share = share,
            username = "user",
            protocol = FolderProtocol.WEBDAV,
            secure = secure,
        )
        servers.save(server)
        return server
    }

    private fun stagingDirs(): List<File> =
        fontsDirectory.parentFile?.listFiles().orEmpty().filter { it.name.startsWith(fontsDirectory.name + ".staging") }

    private fun manager(factory: RemoteClientFactory): SmbPlaybackManager =
        SmbPlaybackManager(servers, credentials, cache, serverPort = 0, clientFactory = factory)

    @Test
    fun `missing server settings fail with a setup message`() = runBlocking {
        val manager = manager { _, _ -> FakeSmbDataSource(emptyMap()) }
        try {
            val error = runCatching {
                manager.prepareSmbStream(Uri.parse("smb://nas/Storage/movie.mkv"), { null })
            }.exceptionOrNull()
            assertEquals("네트워크 폴더 설정이 없습니다", (error as SmbSetupException).message)
        } finally {
            manager.release()
        }
    }

    @Test
    fun `missing password fails with a setup message`() = runBlocking {
        saveServer()
        val manager = manager { _, _ -> FakeSmbDataSource(mapOf("movie.mkv" to ByteArray(4))) }
        try {
            val error = runCatching {
                manager.prepareSmbStream(Uri.parse("smb://nas/Storage/movie.mkv"), { null })
            }.exceptionOrNull()
            assertEquals("네트워크 폴더 비밀번호가 없습니다", (error as SmbSetupException).message)
        } finally {
            manager.release()
        }
    }

    @Test
    fun `uri without a port matches the 445 server and the password is cleared`() = runBlocking {
        val server = saveServer(port = 445)
        givePassword(server)
        var seenServer: SmbServer? = null
        var seenPassword: CharArray? = null
        val manager = manager { server, password ->
            seenServer = server
            seenPassword = password
            FakeSmbDataSource(mapOf("Anime/ep01.mkv" to ByteArray(4)), setOf("Anime"))
        }
        try {
            val result = manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            assertEquals("nas", seenServer?.host)
            assertEquals(445, seenServer?.port)
            assertTrue("password array not cleared", seenPassword!!.all { it == '\u0000' })
            assertTrue(result.streamUri.toString().startsWith("http://127.0.0.1:"))
        } finally {
            manager.release()
        }
    }

    @Test
    fun `korean subtitles come first and other folders do not collide`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val files = mapOf(
            "Anime/ep01.mkv" to ByteArray(4),
            "Anime/ep01.ko.srt" to "한국어".toByteArray(Charsets.UTF_8),
            "Anime/ep01.en.srt" to "English".toByteArray(Charsets.UTF_8),
            "Other/ep01.mkv" to ByteArray(4),
            "Other/ep01.srt" to "다른 폴더".toByteArray(Charsets.UTF_8),
        )
        val manager = manager { _, _ -> FakeSmbDataSource(files, setOf("Anime", "Other")) }
        try {
            val anime = manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            assertEquals(listOf("ep01.ko.srt", "ep01.en.srt"), anime.subtitles.map { it.file.name })
            assertEquals("한국어", anime.subtitles.first().file.readText())

            val other = manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Other/ep01.mkv"), { null })
            assertEquals(listOf("ep01.srt"), other.subtitles.map { it.file.name })
            assertEquals("다른 폴더", other.subtitles.single().file.readText())
            assertNotEquals(anime.subtitles.first().file.parentFile, other.subtitles.single().file.parentFile)
            assertEquals("smb://nas/Storage/Other/ep01.srt", other.subtitles.single().readUri?.toString())
        } finally {
            manager.release()
        }
    }

    @Test
    fun `cp949 subtitle reencodes through the prepared connection`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val sami = "<SAMI><BODY><SYNC Start=1000><P Class=KRCC>테스트 자막</BODY></SAMI>"
        val files = mapOf(
            "Anime/ep01.mkv" to ByteArray(4),
            "Anime/ep01.smi" to sami.toByteArray(Charset.forName("MS949")),
        )
        val manager = manager { _, _ -> FakeSmbDataSource(files, setOf("Anime")) }
        try {
            // Forced as UTF-8 the CP949 text comes out garbled; detection then restores it.
            val forced = manager.prepareSmbStream(
                Uri.parse("smb://nas/Storage/Anime/ep01.mkv"),
                { StandardCharsets.UTF_8 },
            )
            val subtitle = forced.subtitles.single()
            assertFalse(subtitle.file.readText().contains("테스트 자막"))
            assertTrue(manager.reencode(subtitle, null))
            assertTrue(subtitle.file.readText().contains("테스트 자막"))
        } finally {
            manager.release()
        }
    }

    @Test
    fun `fonts from the folder and its fonts child are staged`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val files = mapOf(
            "Anime/ep01.mkv" to ByteArray(4),
            "Anime/Main.otf" to "font-one".toByteArray(),
            "Anime/fonts/Sub.ttf" to "font-two".toByteArray(),
            "Other/plain.mkv" to ByteArray(4),
        )
        val manager = manager { _, _ -> FakeSmbDataSource(files, setOf("Anime", "Anime/fonts", "Other")) }
        try {
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            assertEquals(setOf("Main.otf", "Sub.ttf"), fontsDirectory.listFiles().orEmpty().map { it.name }.toSet())
            assertEquals("font-two", File(fontsDirectory, "Sub.ttf").readText())
            assertTrue(stagingDirs().isEmpty())

            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Other/plain.mkv"), { null })
            assertTrue(fontsDirectory.listFiles().orEmpty().isEmpty())
        } finally {
            manager.release()
        }
    }

    @Test
    fun `videos in the prepared folder are listed naturally`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val files = mapOf(
            "Anime/ep10.mkv" to ByteArray(4),
            "Anime/ep2.mkv" to ByteArray(4),
            "Anime/ep1.mkv" to ByteArray(4),
            "Anime/notes.txt" to "text".toByteArray(),
        )
        val manager = manager { _, _ -> FakeSmbDataSource(files, setOf("Anime")) }
        try {
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep10.mkv"), { null })
            val episodes = manager.listVideos(Uri.parse("smb://nas/Storage/Anime/ep10.mkv"))
            assertEquals(listOf("ep1.mkv", "ep2.mkv", "ep10.mkv"), episodes.map { it.name })
            assertEquals("smb://nas/Storage/Anime/ep2.mkv", episodes[1].uri.toString())
        } finally {
            manager.release()
        }
    }

    @Test
    fun `the same server reuses one connection`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val created = AtomicInteger()
        val files = mapOf(
            "Anime/ep01.mkv" to ByteArray(4),
            "Anime/ep02.mkv" to ByteArray(4),
        )
        val manager = manager { _, _ ->
            created.incrementAndGet()
            FakeSmbDataSource(files, setOf("Anime"))
        }
        try {
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep02.mkv"), { null })
            assertEquals(1, created.get())
        } finally {
            manager.release()
        }
    }

    @Test
    fun `an edited password reconnects instead of reusing the old session`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val created = AtomicInteger()
        val files = mapOf(
            "Anime/ep01.mkv" to ByteArray(4),
            "Anime/ep02.mkv" to ByteArray(4),
        )
        val manager = manager { _, _ ->
            created.incrementAndGet()
            FakeSmbDataSource(files, setOf("Anime"))
        }
        try {
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            givePassword(server, "changed")
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep02.mkv"), { null })
            assertEquals(2, created.get())
        } finally {
            manager.release()
        }
    }

    @Test
    fun `a dead reused session reconnects once with the current settings`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val created = AtomicInteger()
        val files = mapOf("Anime/ep01.mkv" to ByteArray(4))
        val manager = manager { _, _ ->
            val fake = FakeSmbDataSource(files, setOf("Anime"))
            if (created.incrementAndGet() == 1) {
                var authCalls = 0
                fake.beforeGetFileSize = {
                    if (++authCalls > 1) throw IllegalStateException("session died")
                }
            }
            fake
        }
        try {
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            assertEquals(2, created.get())
        } finally {
            manager.release()
        }
    }

    @Test
    fun `overlapping preparations cannot authenticate concurrently`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        val secondAuth = CountDownLatch(1)
        val created = AtomicInteger()
        val files = mapOf("Anime/ep01.mkv" to ByteArray(4))
        val manager = manager { _, _ ->
            val index = created.incrementAndGet()
            FakeSmbDataSource(files, setOf("Anime")).also { fake ->
                fake.beforeGetFileSize = {
                    if (index == 1) {
                        entered.countDown()
                        check(unblock.await(5, TimeUnit.SECONDS))
                    } else {
                        secondAuth.countDown()
                    }
                }
            }
        }
        val first = async(Dispatchers.IO) {
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
        }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val second = async(Dispatchers.IO) {
                manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            }
            assertFalse(
                "second preparation authenticated while the first was blocked",
                secondAuth.await(300, TimeUnit.MILLISECONDS),
            )
            unblock.countDown()
            first.await()
            second.await()
            Unit
        } finally {
            unblock.countDown()
            manager.release()
        }
    }

    @Test
    fun `smb stream urls keep the original token authority share format`() = runBlocking {
        val defaultPort = SmbServer(
            id = "s1", name = "NAS", host = "nas", port = 445, share = "Storage", username = "user",
        )
        val customPort = SmbServer(
            id = "s2", name = "NAS2", host = "nas", port = 1445, share = "Storage", username = "user",
        )
        servers.save(defaultPort)
        servers.save(customPort)
        givePassword(defaultPort)
        givePassword(customPort)
        val manager = manager { _, _ -> FakeSmbDataSource(mapOf("Anime/ep01.mkv" to ByteArray(4))) }
        try {
            val plain = manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            assertEquals(
                "http://127.0.0.1:${plain.streamUri.port}/${servers.streamToken()}/nas/Storage/Anime/ep01.mkv",
                plain.streamUri.toString(),
            )

            val custom = manager.prepareSmbStream(Uri.parse("smb://nas:1445/Storage/Anime/ep01.mkv"), { null })
            assertEquals(
                "http://127.0.0.1:${custom.streamUri.port}/${servers.streamToken()}/nas%3A1445/Storage/Anime/ep01.mkv",
                custom.streamUri.toString(),
            )
        } finally {
            manager.release()
        }
    }

    @Test
    fun `a webdav uri connects with the start path as the client root`() = runBlocking {
        val server = saveWebDavServer(share = "video/anime")
        givePassword(server)
        var seen: SmbServer? = null
        val files = mapOf(
            "ep01.mkv" to ByteArray(4),
            "ep01.ko.srt" to "한국어".toByteArray(Charsets.UTF_8),
        )
        val manager = manager { opened, _ ->
            seen = opened
            FakeSmbDataSource(files)
        }
        try {
            val result = manager.prepareSmbStream(Uri.parse("davs://nas:5006/video/anime/ep01.mkv"), { null })
            assertEquals(server, seen)
            assertEquals(listOf("ep01.ko.srt"), result.subtitles.map { it.file.name })
            assertEquals("davs://nas:5006/video/anime/ep01.ko.srt", result.subtitles.single().readUri?.toString())
            assertEquals(
                "http://127.0.0.1:${result.streamUri.port}/${servers.streamToken()}/davs/nas%3A5006/video/anime/ep01.mkv",
                result.streamUri.toString(),
            )

            val episodes = manager.listVideos(Uri.parse("davs://nas:5006/video/anime/ep01.mkv"))
            assertEquals(listOf("ep01.mkv"), episodes.map { it.name })
            assertEquals("davs://nas:5006/video/anime/ep01.mkv", episodes.single().uri.toString())
        } finally {
            manager.release()
        }
    }

    @Test
    fun `a webdav start path differing only by case is a different session`() = runBlocking {
        val lower = saveWebDavServer(id = "w-lower", share = "video/anime")
        val upper = saveWebDavServer(id = "w-upper", share = "Video/anime")
        givePassword(lower)
        givePassword(upper)
        val created = AtomicInteger()
        val manager = manager { _, _ ->
            created.incrementAndGet()
            FakeSmbDataSource(mapOf("ep01.mkv" to ByteArray(4)))
        }
        try {
            manager.prepareSmbStream(Uri.parse("davs://nas:5006/video/anime/ep01.mkv"), { null })
            manager.prepareSmbStream(Uri.parse("davs://nas:5006/Video/anime/ep01.mkv"), { null })
            assertEquals(2, created.get())
        } finally {
            manager.release()
        }
    }

    @Test
    fun `webdav certificate and authentication failures become setup messages`() = runBlocking {
        val server = saveWebDavServer()
        givePassword(server)
        val cases = listOf(
            UntrustedCertificateException("AB12", "CN=nas", 0L, pinMismatch = false) to
                "서버 인증서를 확인해야 합니다. 네트워크 폴더를 편집해 확인하세요",
            UntrustedCertificateException("AB12", "CN=nas", 0L, pinMismatch = true) to
                "서버 인증서가 바뀌었습니다. 네트워크 폴더를 편집해 다시 확인하세요",
            WebDavAuthException() to "네트워크 폴더 로그인에 실패했습니다",
        )
        for ((failure, message) in cases) {
            val manager = manager { _, _ ->
                FakeSmbDataSource(emptyMap()).also { fake ->
                    fake.beforeGetFileSize = { throw java.io.IOException("tls", failure) }
                }
            }
            try {
                val error = runCatching {
                    manager.prepareSmbStream(Uri.parse("davs://nas:5006/video/anime/ep01.mkv"), { null })
                }.exceptionOrNull()
                assertEquals(message, (error as SmbSetupException).message)
            } finally {
                manager.release()
            }
        }
    }

    @Test
    fun `a renamed file is found through the share listing and the stream follows it`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val newPath = "01_Anime_Series/mono (2025) [tvdbid-447925]/Season 01/mono (2025) - S01E01.mkv"
        val oldPath = "01_Anime_Series/mono/S01E01.mkv"
        val files = mapOf(newPath to ByteArray(4))
        val directories = setOf(
            "01_Anime_Series",
            "01_Anime_Series/mono (2025) [tvdbid-447925]",
            "01_Anime_Series/mono (2025) [tvdbid-447925]/Season 01",
        )
        val manager = manager { _, _ ->
            FakeSmbDataSource(files, directories).also { fake ->
                fake.beforeGetFileSize = { path ->
                    if (path == oldPath) throw java.io.FileNotFoundException(path)
                }
            }
        }
        try {
            val result = manager.prepareSmbStream(Uri.parse("smb://nas/Storage/$oldPath"), { null })
            assertEquals(server.uriFor(newPath), result.resolvedUri)
            assertEquals("mono (2025) - S01E01.mkv", result.streamUri.lastPathSegment)
            assertTrue(result.streamUri.toString().contains("Season%2001"))
            assertFalse(result.streamUri.toString().contains("/mono/S01E01.mkv"))
        } finally {
            manager.release()
        }
    }

    @Test
    fun `a missing file without a match reports the nearest folder`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val oldPath = "01_Anime_Series/mono/S01E01.mkv"
        val files = mapOf("01_Anime_Series/other/Season 01/other - S01E01.mkv" to ByteArray(4))
        val directories = setOf(
            "01_Anime_Series",
            "01_Anime_Series/other",
            "01_Anime_Series/other/Season 01",
        )
        val manager = manager { _, _ ->
            FakeSmbDataSource(files, directories).also { fake ->
                fake.beforeGetFileSize = { path ->
                    if (path == oldPath) throw java.io.FileNotFoundException(path)
                }
            }
        }
        try {
            val error = runCatching {
                manager.prepareSmbStream(Uri.parse("smb://nas/Storage/$oldPath"), { null })
            }.exceptionOrNull()
            val missing = error as SmbMissingFileException
            assertEquals("s1", missing.serverId)
            assertEquals("01_Anime_Series", missing.nearestPath)
            assertFalse(missing.ambiguous)
            assertEquals("파일을 찾을 수 없습니다", missing.message)
        } finally {
            manager.release()
        }
    }

    @Test
    fun `authentication failures never search the share`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val fake = FakeSmbDataSource(mapOf("Anime/ep01.mkv" to ByteArray(4)), setOf("Anime"))
        fake.beforeGetFileSize = { throw java.io.IOException("tls", WebDavAuthException()) }
        val manager = manager { _, _ -> fake }
        try {
            val error = runCatching {
                manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            }.exceptionOrNull()
            assertEquals("네트워크 폴더 로그인에 실패했습니다", (error as SmbSetupException).message)
            assertEquals(0, fake.listCalls)
        } finally {
            manager.release()
        }
    }

    @Test
    fun `a missing file keeps the authenticated session for the next try`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val created = AtomicInteger()
        val files = mapOf("Anime/ep01.mkv" to ByteArray(4))
        val fakes = mutableListOf<FakeSmbDataSource>()
        val manager = manager { _, _ ->
            created.incrementAndGet()
            FakeSmbDataSource(files, setOf("Anime")).also { fake ->
                fake.beforeGetFileSize = { path ->
                    if (path == "Anime/gone.mkv") throw java.io.FileNotFoundException(path)
                }
                fakes += fake
            }
        }
        try {
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            val error = runCatching {
                manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/gone.mkv"), { null })
            }.exceptionOrNull()
            assertEquals("Anime", (error as SmbMissingFileException).nearestPath)
            assertEquals(1, created.get())
            assertFalse(fakes.single().closed)

            val again = manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            assertEquals(1, created.get())
            assertFalse("the healthy session was closed after a missing file", fakes.single().closed)
            assertTrue(again.streamUri.toString().contains("Anime/ep01.mkv"))
        } finally {
            manager.release()
        }
    }

    @Test
    fun `smb authentication and missing share failures become setup messages`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val cases = listOf(
            NtStatus.STATUS_LOGON_FAILURE to "네트워크 폴더 로그인에 실패했습니다",
            NtStatus.STATUS_BAD_NETWORK_NAME to "공유 폴더를 찾을 수 없습니다",
        )
        for ((status, message) in cases) {
            val fake = FakeSmbDataSource(emptyMap())
            fake.beforeGetFileSize = {
                throw SMBApiException(status.value, SMB2MessageCommandCode.SMB2_READ, RuntimeException("auth"))
            }
            val manager = manager { _, _ -> fake }
            try {
                val error = runCatching {
                    manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
                }.exceptionOrNull()
                assertEquals(message, (error as SmbSetupException).message)
            } finally {
                manager.release()
            }
        }
    }

    @Test
    fun `an aborted relocation closes the session so the next preparation reconnects`() = runBlocking {
        val server = saveServer()
        givePassword(server)
        val created = AtomicInteger()
        val files = mapOf("Anime/ep01.mkv" to ByteArray(4))
        val fakes = mutableListOf<FakeSmbDataSource>()
        val manager = manager { _, _ ->
            created.incrementAndGet()
            FakeSmbDataSource(files, setOf("Anime")).also { fake ->
                fake.beforeGetFileSize = { path ->
                    if (path == "Anime/gone.mkv") throw java.io.FileNotFoundException(path)
                }
                fakes += fake
            }
        }
        try {
            manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            fakes.single().listFailure = IOException("connection reset")
            val error = runCatching {
                manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/gone.mkv"), { null })
            }.exceptionOrNull()
            assertTrue(error is IOException)
            assertTrue("the broken session stayed open", fakes.single().closed)

            val again = manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            assertEquals(2, created.get())
            assertTrue(again.streamUri.toString().contains("Anime/ep01.mkv"))
        } finally {
            manager.release()
        }
    }

    private class MemoryCredentials : CredentialRepository {
        private val passwords = mutableMapOf<String, CharArray>()

        override fun getPassword(key: String): CharArray? = passwords[key]?.copyOf()

        override fun savePassword(key: String, password: CharArray) {
            passwords[key] = password.copyOf()
        }

        override fun removePassword(key: String) {
            passwords.remove(key)
        }
    }

    private class FakeSmbDataSource(
        private val files: Map<String, ByteArray>,
        private val directories: Set<String> = emptySet(),
    ) : SmbDataSource {
        var beforeGetFileSize: ((String) -> Unit)? = null
        var listFailure: Throwable? = null
        var listCalls = 0
        var closed = false
            private set

        override fun getFileSize(path: String): Long {
            check(!closed) { "closed client used" }
            beforeGetFileSize?.invoke(path)
            return files[path]?.size?.toLong() ?: throw IllegalArgumentException("missing file: $path")
        }

        override fun readRange(path: String, start: Long, length: Long): ByteArray {
            check(!closed) { "closed client used" }
            val bytes = files.getValue(path)
            val from = start.toInt().coerceIn(0, bytes.size)
            val to = (from.toLong() + length).coerceAtMost(bytes.size.toLong()).toInt()
            return bytes.copyOfRange(from, to)
        }

        override fun list(directory: String): List<SmbEntry> {
            check(!closed) { "closed client used" }
            listFailure?.let { throw it }
            val exists = directory.isEmpty() ||
                directory in directories ||
                files.keys.any { it.startsWith("$directory/") } ||
                directories.any { it.startsWith("$directory/") }
            // The real client reports a vanished folder as not-found, which the relocation search relies on.
            if (!exists) throw java.io.FileNotFoundException("missing directory: $directory")
            listCalls++
            val prefix = if (directory.isEmpty()) "" else "$directory/"
            val entries = mutableListOf<SmbEntry>()
            files.forEach { (path, bytes) ->
                if (!path.startsWith(prefix)) return@forEach
                val rest = path.removePrefix(prefix)
                if ('/' !in rest) entries += SmbEntry(rest, false, bytes.size.toLong())
            }
            directories.forEach { path ->
                if (path == directory || !path.startsWith(prefix)) return@forEach
                val rest = path.removePrefix(prefix)
                if ('/' !in rest) entries += SmbEntry(rest, true, 0L)
            }
            return entries
        }

        override fun readFile(path: String, limit: Long): ByteArray {
            check(!closed) { "closed client used" }
            val bytes = files.getValue(path)
            require(bytes.size <= limit) { "file too large: $path" }
            return bytes
        }

        override fun openReader(path: String): SmbReader {
            check(!closed) { "closed client used" }
            val bytes = files.getValue(path)
            return object : SmbReader {
                override val size: Long get() = bytes.size.toLong()

                override fun read(offset: Long, buffer: ByteArray, length: Int): Int {
                    if (offset >= bytes.size) return -1
                    val count = minOf(length.toLong(), bytes.size - offset).toInt()
                    System.arraycopy(bytes, offset.toInt(), buffer, 0, count)
                    return count
                }

                override fun close() {}
            }
        }

        override fun close() {
            closed = true
        }
    }
}
