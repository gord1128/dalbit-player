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
