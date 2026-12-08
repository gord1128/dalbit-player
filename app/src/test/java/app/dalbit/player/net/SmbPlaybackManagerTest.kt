package app.dalbit.player.net

import android.content.Context
import android.net.Uri
import app.dalbit.player.data.CredentialRepository
import app.dalbit.player.data.SmbServer
import app.dalbit.player.data.SmbServerStore
import app.dalbit.player.subtitles.SidecarCache
import java.io.File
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

    private fun stagingDirs(): List<File> =
        fontsDirectory.parentFile?.listFiles().orEmpty().filter { it.name.startsWith(fontsDirectory.name + ".staging") }

    private fun manager(factory: (SmbConfig) -> SmbDataSource): SmbPlaybackManager =
        SmbPlaybackManager(servers, credentials, cache, serverPort = 0, clientFactory = factory)

    @Test
    fun `missing server settings fail with a setup message`() = runBlocking {
        val manager = manager { FakeSmbDataSource(emptyMap()) }
        try {
            val error = runCatching {
                manager.prepareSmbStream(Uri.parse("smb://nas/Storage/movie.mkv"), { null })
            }.exceptionOrNull()
            assertEquals("NAS 설정이 없습니다", (error as SmbSetupException).message)
        } finally {
            manager.release()
        }
    }

    @Test
    fun `missing password fails with a setup message`() = runBlocking {
        saveServer()
        val manager = manager { FakeSmbDataSource(mapOf("movie.mkv" to ByteArray(4))) }
        try {
            val error = runCatching {
                manager.prepareSmbStream(Uri.parse("smb://nas/Storage/movie.mkv"), { null })
            }.exceptionOrNull()
            assertEquals("NAS 비밀번호가 없습니다", (error as SmbSetupException).message)
        } finally {
            manager.release()
        }
    }

    @Test
    fun `uri without a port matches the 445 server and the password is cleared`() = runBlocking {
        val server = saveServer(port = 445)
        givePassword(server)
        var seen: SmbConfig? = null
        val manager = manager { config ->
            seen = config
            FakeSmbDataSource(mapOf("Anime/ep01.mkv" to ByteArray(4)), setOf("Anime"))
        }
        try {
            val result = manager.prepareSmbStream(Uri.parse("smb://nas/Storage/Anime/ep01.mkv"), { null })
            assertEquals("nas", seen?.host)
            assertEquals(445, seen?.port)
            assertTrue("password array not cleared", seen!!.password.all { it == '\u0000' })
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
        val manager = manager { FakeSmbDataSource(files, setOf("Anime", "Other")) }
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
        val manager = manager { FakeSmbDataSource(files, setOf("Anime")) }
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
        val manager = manager { FakeSmbDataSource(files, setOf("Anime", "Anime/fonts", "Other")) }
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
        val manager = manager { FakeSmbDataSource(files, setOf("Anime")) }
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
        val manager = manager {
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
        val manager = manager {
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
        val manager = manager {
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
        val manager = manager {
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

        override fun getFileSize(path: String): Long {
            beforeGetFileSize?.invoke(path)
            return files[path]?.size?.toLong() ?: throw IllegalArgumentException("missing file: $path")
        }

        override fun readRange(path: String, start: Long, length: Long): ByteArray {
            val bytes = files.getValue(path)
            val from = start.toInt().coerceIn(0, bytes.size)
            val to = (from.toLong() + length).coerceAtMost(bytes.size.toLong()).toInt()
            return bytes.copyOfRange(from, to)
        }

        override fun list(directory: String): List<SmbEntry> {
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
            val bytes = files.getValue(path)
            require(bytes.size <= limit) { "file too large: $path" }
            return bytes
        }

        override fun openReader(path: String): SmbReader {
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

        override fun close() {}
    }
}
