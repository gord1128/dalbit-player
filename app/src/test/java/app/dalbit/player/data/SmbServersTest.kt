package app.dalbit.player.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class SmbServersTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val store: SmbServerStore get() = SmbServerStore(context)

    private fun server(
        id: String,
        name: String,
        host: String = "nas.local",
        share: String = "Storage",
        port: Int = 445,
    ) = SmbServer(
        id = id,
        name = name,
        host = host,
        port = port,
        share = share,
        username = "user",
    )

    @Test
    fun `saves replaces removes and sorts by name`() {
        store.save(server("b", "zeta"))
        store.save(server("a", "Alpha"))
        store.save(server("c", "beta"))

        assertEquals(listOf("a", "c", "b"), store.all().map { it.id })

        store.save(server("b", "zeta").copy(port = 1445))
        assertEquals(1445, store.find("b")!!.port)
        assertEquals(3, store.all().size)

        store.remove("a")
        assertEquals(listOf("c", "b"), store.all().map { it.id })
        assertNull(store.find("a"))
    }

    @Test
    fun `find ignores host and share case`() {
        store.save(server("a", "NAS", host = "NAS.Local", share = "Storage"))

        assertNotNull(store.find("nas.local", 445, "storage"))
        assertNull(store.find("nas.local", 1445, "storage"))
        assertNull(store.find("nas.local", 445, "Other"))
    }

    @Test
    fun `save trims host and share and falls back to host for a blank name`() {
        store.save(server("a", "", host = " nas.local ", share = " /Storage/ "))
        store.save(server("b", "backslash", share = "\\Video\\"))

        val saved = store.find("a")!!
        assertEquals("nas.local", saved.host)
        assertEquals("Storage", saved.share)
        assertEquals("nas.local", saved.name)
        assertEquals("Video", store.find("b")!!.share)
    }

    @Test
    fun `stream token is stable 32 character hex`() {
        val token = store.streamToken()

        assertTrue(token.matches(Regex("[0-9a-f]{32}")))
        assertEquals(token, SmbServerStore(context).streamToken())
    }

    @Test
    fun `uriFor omits the default port and keeps path segments intact`() {
        val plain = server("a", "NAS").uriFor("Movies/My Film #1.mkv")

        assertEquals("smb", plain.scheme)
        assertEquals("nas.local", plain.host)
        assertEquals(-1, plain.port)
        assertEquals(listOf("Storage", "Movies", "My Film #1.mkv"), plain.pathSegments)
        assertFalse(plain.toString().contains(" "))

        val custom = server("a", "NAS", port = 1445).uriFor("영화/1화.mkv")

        assertEquals(1445, custom.port)
        assertEquals(listOf("Storage", "영화", "1화.mkv"), custom.pathSegments)
        assertTrue(custom.toString().startsWith("smb://nas.local:1445/Storage/"))
    }

    @Test
    fun `ipv6 host is stored bare and found with or without brackets`() {
        store.save(server("a", "NAS", host = "[fd7a::1]"))

        assertEquals("fd7a::1", store.find("a")!!.host)
        assertNotNull(store.find("[fd7a::1]", 445, "Storage"))
        assertNotNull(store.find("fd7a::1", 445, "Storage"))
        assertNull(store.find("[fd7a::2]", 445, "Storage"))

        val plain = store.find("a")!!.uriFor("Movies/a.mkv")

        assertTrue(plain.toString().startsWith("smb://[fd7a::1]/Storage/"))
        assertFalse(plain.toString().contains("[["))
        assertEquals("[fd7a::1]", plain.host)
        assertEquals(-1, plain.port)

        val custom = store.find("a")!!.copy(port = 1445).uriFor("")

        assertTrue(custom.toString().startsWith("smb://[fd7a::1]:1445/Storage"))
        assertEquals(1445, custom.port)
    }

    @Test
    fun `servers saved without protocol fields load as SMB`() {
        context.getSharedPreferences("smb-servers", Context.MODE_PRIVATE).edit()
            .putString(
                "servers",
                """[{"id":"a","name":"NAS","host":"nas.local","port":445,"share":"Storage","username":"user"}]""",
            )
            .commit()

        val server = store.find("a")!!
        assertEquals(FolderProtocol.SMB, server.protocol)
        assertTrue(server.secure)
        assertEquals("", server.certSha256)
        assertNotNull(store.find("nas.local", 445, "Storage"))
    }

    @Test
    fun `webdav settings round-trip through the store`() {
        val server = SmbServer(
            id = "w",
            name = "WebDAV",
            host = "nas.local",
            port = 5006,
            share = "video/anime",
            username = "user",
            protocol = FolderProtocol.WEBDAV,
            secure = false,
            certSha256 = "AB12CD",
        )
        store.save(server)

        assertEquals(server, store.find("w"))
        assertNull(store.find("nas.local", 5006, "video/anime"))
    }

    @Test
    fun `findWebDav matches the longest leading start path`() {
        fun webdav(
            id: String,
            share: String,
            port: Int = 5006,
            secure: Boolean = true,
        ) = SmbServer(
            id = id,
            name = id,
            host = "nas.local",
            port = port,
            share = share,
            username = "user",
            protocol = FolderProtocol.WEBDAV,
            secure = secure,
        )

        store.save(webdav("root", ""))
        store.save(webdav("video", "video"))
        store.save(webdav("anime", "video/anime"))
        store.save(webdav("plain", "video/anime", port = 5005, secure = false))
        store.save(webdav("korean", "영상/애니"))

        assertEquals("korean", store.findWebDav("nas.local", 5006, true, "영상/애니/1화 (1).mkv")?.id)
        assertEquals("anime", store.findWebDav("NAS.LOCAL", 5006, true, "video/anime/영화/1화.mkv")?.id)
        assertEquals("video", store.findWebDav("nas.local", 5006, true, "video/other.mkv")?.id)
        assertEquals("root", store.findWebDav("nas.local", 5006, true, "기타/ep01.mkv")?.id)
        assertEquals("plain", store.findWebDav("nas.local", 5005, false, "video/anime/ep01.mkv")?.id)

        store.save(webdav("slashes", "드라마//시즌1"))
        assertEquals("slashes", store.findWebDav("nas.local", 5006, true, "드라마/시즌1/1화.mkv")?.id)
        assertEquals("root", store.findWebDav("nas.local", 5006, true, "드라마/시즌2/1화.mkv")?.id)
        assertNull(store.findWebDav("nas.local", 5006, false, "video/anime/ep01.mkv"))
        assertNull(store.findWebDav("nas.local", 5005, true, "video/anime/ep01.mkv"))
    }

    @Test
    fun `webdav uriFor always keeps the port and encodes the start path`() {
        val server = SmbServer(
            id = "w",
            name = "WebDAV",
            host = "nas.local",
            port = 5006,
            share = "video/anime",
            username = "user",
            protocol = FolderProtocol.WEBDAV,
        )

        val secure = server.uriFor("영화/1화 (1).mkv")
        assertEquals("davs", secure.scheme)
        assertEquals("nas.local", secure.host)
        assertEquals(5006, secure.port)
        assertEquals(listOf("video", "anime", "영화", "1화 (1).mkv"), secure.pathSegments)
        assertTrue(secure.toString().startsWith("davs://nas.local:5006/video/anime/"))
        assertFalse(secure.toString().contains(" "))

        val plain = server.copy(secure = false, port = 5005).uriFor("ep01.mkv")
        assertEquals("dav", plain.scheme)
        assertEquals(5005, plain.port)
        assertEquals(listOf("video", "anime", "ep01.mkv"), plain.pathSegments)

        assertEquals(listOf("ep01.mkv"), server.copy(share = "").uriFor("ep01.mkv").pathSegments)
    }

    @Test
    fun `default ports follow the protocol and the secure flag`() {
        assertEquals(445, server("a", "NAS").defaultPort())
        assertEquals(5006, server("w", "WebDAV").copy(protocol = FolderProtocol.WEBDAV).defaultPort())
        assertEquals(5005, server("w", "WebDAV").copy(protocol = FolderProtocol.WEBDAV, secure = false).defaultPort())
    }

    @Test
    fun `save rejects out of range ports`() {
        assertThrows(IllegalArgumentException::class.java) {
            store.save(server("a", "NAS", port = 0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.save(server("b", "NAS", port = 70000))
        }
        assertTrue(store.all().isEmpty())
    }
}
