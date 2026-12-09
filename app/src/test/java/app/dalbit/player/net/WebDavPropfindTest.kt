package app.dalbit.player.net

import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class WebDavPropfindTest {

    /** 시놀로지/wsgidav가 돌려주는 형태(ns0 접두사, 폴더는 404 propstat에 빈 getcontentlength). */
    private val ns0Listing = """
        <?xml version="1.0" encoding="utf-8" ?>
        <ns0:multistatus xmlns:ns0="DAV:">
        <ns0:response>
        <ns0:href>/webdav/Movies/</ns0:href>
        <ns0:propstat>
        <ns0:prop>
        <ns0:resourcetype>
        <ns0:collection />
        </ns0:resourcetype>
        <ns0:displayname>Movies</ns0:displayname>
        </ns0:prop>
        <ns0:status>HTTP/1.1 200 OK</ns0:status>
        </ns0:propstat>
        <ns0:propstat>
        <ns0:prop>
        <ns0:getcontentlength />
        </ns0:prop>
        <ns0:status>HTTP/1.1 404 Not Found</ns0:status>
        </ns0:propstat>
        </ns0:response>
        <ns0:response>
        <ns0:href>/webdav/Movies/Series/</ns0:href>
        <ns0:propstat>
        <ns0:prop>
        <ns0:resourcetype>
        <ns0:collection />
        </ns0:resourcetype>
        <ns0:displayname>Series</ns0:displayname>
        </ns0:prop>
        <ns0:status>HTTP/1.1 200 OK</ns0:status>
        </ns0:propstat>
        </ns0:response>
        <ns0:response>
        <ns0:href>/webdav/Movies/%EA%B8%B4%20%EC%98%81%EC%83%81%201080p.mkv</ns0:href>
        <ns0:propstat>
        <ns0:prop>
        <ns0:resourcetype />
        <ns0:getcontentlength>138601394</ns0:getcontentlength>
        <ns0:displayname>긴 영상 1080p.mkv</ns0:displayname>
        </ns0:prop>
        <ns0:status>HTTP/1.1 200 OK</ns0:status>
        </ns0:propstat>
        </ns0:response>
        </ns0:multistatus>
    """.trimIndent()

    /** 다른 서버 형태(D: 접두사, 자기 자신은 절대 URL, 나머지는 경로만). */
    private val dPrefixedListing = """
        <?xml version="1.0" encoding="utf-8"?>
        <d:multistatus xmlns:d="DAV:">
          <d:response>
            <d:href>http://nas.local:5006/video/anime/</d:href>
            <d:propstat>
              <d:prop>
                <d:resourcetype><d:collection/></d:resourcetype>
                <d:displayname>anime</d:displayname>
              </d:prop>
              <d:status>HTTP/1.1 200 OK</d:status>
            </d:propstat>
          </d:response>
          <d:response>
            <d:href>http://nas.local:5006/video/anime/My%20Show/</d:href>
            <d:propstat>
              <d:prop>
                <d:resourcetype><d:collection/></d:resourcetype>
                <d:displayname>My Show</d:displayname>
              </d:prop>
              <d:status>HTTP/1.1 200 OK</d:status>
            </d:propstat>
          </d:response>
          <d:response>
            <d:href>/video/anime/My%20Show/ep%2001%20-%20%ED%95%9C%EA%B8%80.mkv</d:href>
            <d:propstat>
              <d:prop>
                <d:resourcetype/>
                <d:getcontentlength>123456</d:getcontentlength>
                <d:displayname>ep 01 - 한글.mkv</d:displayname>
              </d:prop>
              <d:status>HTTP/1.1 200 OK</d:status>
            </d:propstat>
          </d:response>
        </d:multistatus>
    """.trimIndent()

    private val depthZeroFile = """
        <?xml version="1.0" encoding="utf-8" ?>
        <ns0:multistatus xmlns:ns0="DAV:"><ns0:response><ns0:href>/webdav/Movies/%EA%B8%B4%20%EC%98%81%EC%83%81%201080p.mkv</ns0:href><ns0:propstat><ns0:prop><ns0:resourcetype /><ns0:getcontentlength>138601394</ns0:getcontentlength><ns0:displayname>긴 영상 1080p.mkv</ns0:displayname></ns0:prop><ns0:status>HTTP/1.1 200 OK</ns0:status></ns0:propstat></ns0:response></ns0:multistatus>
    """.trimIndent()

    private val depthZeroDirectory = """
        <?xml version="1.0" encoding="utf-8" ?>
        <ns0:multistatus xmlns:ns0="DAV:"><ns0:response><ns0:href>/webdav/Movies/</ns0:href><ns0:propstat><ns0:prop><ns0:resourcetype><ns0:collection /></ns0:resourcetype><ns0:displayname>Movies</ns0:displayname></ns0:prop><ns0:status>HTTP/1.1 200 OK</ns0:status></ns0:propstat><ns0:propstat><ns0:prop><ns0:getcontentlength /></ns0:prop><ns0:status>HTTP/1.1 404 Not Found</ns0:status></ns0:propstat></ns0:response></ns0:multistatus>
    """.trimIndent()

    /** 잘못된 `%`, 404 propstat, `..`, 인코딩된 구분자가 섞인 목록. */
    private val quirkyListing = """
        <?xml version="1.0" encoding="utf-8" ?>
        <ns0:multistatus xmlns:ns0="DAV:">
        <ns0:response>
        <ns0:href>/dav/Movies/</ns0:href>
        <ns0:propstat>
        <ns0:prop><ns0:resourcetype><ns0:collection /></ns0:resourcetype></ns0:prop>
        <ns0:status>HTTP/1.1 200 OK</ns0:status>
        </ns0:propstat>
        </ns0:response>
        <ns0:response>
        <ns0:href>/dav/Movies/100%25%20%EA%B8%80.mkv</ns0:href>
        <ns0:propstat>
        <ns0:prop><ns0:resourcetype /><ns0:getcontentlength>603</ns0:getcontentlength></ns0:prop>
        <ns0:status>HTTP/1.1 200 OK</ns0:status>
        </ns0:propstat>
        <ns0:propstat>
        <ns0:prop><ns0:getcontentlength /></ns0:prop>
        <ns0:status>HTTP/1.1 404 Not Found</ns0:status>
        </ns0:propstat>
        </ns0:response>
        <ns0:response>
        <ns0:href>/dav/Movies/bad%zz%20name.mkv</ns0:href>
        <ns0:propstat>
        <ns0:prop><ns0:resourcetype /><ns0:getcontentlength>7</ns0:getcontentlength></ns0:prop>
        <ns0:status>HTTP/1.1 200 OK</ns0:status>
        </ns0:propstat>
        </ns0:response>
        <ns0:response>
        <ns0:href>/dav/Movies/..</ns0:href>
        <ns0:propstat>
        <ns0:prop><ns0:resourcetype /><ns0:getcontentlength>1</ns0:getcontentlength></ns0:prop>
        <ns0:status>HTTP/1.1 200 OK</ns0:status>
        </ns0:propstat>
        </ns0:response>
        <ns0:response>
        <ns0:href>/dav/Movies/%2E%2E</ns0:href>
        <ns0:propstat>
        <ns0:prop><ns0:resourcetype /><ns0:getcontentlength>2</ns0:getcontentlength></ns0:prop>
        <ns0:status>HTTP/1.1 200 OK</ns0:status>
        </ns0:propstat>
        </ns0:response>
        <ns0:response>
        <ns0:href>/dav/Movies/a%2Fb.mkv</ns0:href>
        <ns0:propstat>
        <ns0:prop><ns0:resourcetype /><ns0:getcontentlength>3</ns0:getcontentlength></ns0:prop>
        <ns0:status>HTTP/1.1 200 OK</ns0:status>
        </ns0:propstat>
        </ns0:response>
        <ns0:response>
        <ns0:href>/dav/Movies/Series/</ns0:href>
        <ns0:propstat>
        <ns0:prop><ns0:resourcetype><ns0:collection /></ns0:resourcetype></ns0:prop>
        <ns0:status>HTTP/1.1 200 OK</ns0:status>
        </ns0:propstat>
        <ns0:propstat>
        <ns0:prop><ns0:getcontentlength /></ns0:prop>
        <ns0:status>HTTP/1.1 404 Not Found</ns0:status>
        </ns0:propstat>
        </ns0:response>
        </ns0:multistatus>
    """.trimIndent()

    @Test
    fun `parses ns0 listing and skips the requested folder`() {
        val entries = WebDavPropfind.parse(ns0Listing, "/webdav/Movies/")

        assertEquals(
            listOf(
                SmbEntry("Series", isDirectory = true, size = 0),
                SmbEntry("긴 영상 1080p.mkv", isDirectory = false, size = 138601394),
            ),
            entries,
        )
    }

    @Test
    fun `parses D prefixed listing with absolute hrefs and decodes names`() {
        val entries = WebDavPropfind.parse(dPrefixedListing, "/video/anime")

        assertEquals(
            listOf(
                SmbEntry("My Show", isDirectory = true, size = 0),
                SmbEntry("ep 01 - 한글.mkv", isDirectory = false, size = 123456),
            ),
            entries,
        )
    }

    @Test
    fun `keeps the entry when no requested path is given`() {
        val entries = WebDavPropfind.parse(depthZeroFile, "")

        assertEquals(
            listOf(SmbEntry("긴 영상 1080p.mkv", isDirectory = false, size = 138601394)),
            entries,
        )
    }

    @Test
    fun `ignores 404 propstats and decodes stray percent signs`() {
        val entries = WebDavPropfind.parse(quirkyListing, "/dav/Movies/")

        assertEquals(
            listOf(
                SmbEntry("100% 글.mkv", isDirectory = false, size = 603),
                SmbEntry("bad%zz name.mkv", isDirectory = false, size = 7),
                SmbEntry("Series", isDirectory = true, size = 0),
            ),
            entries,
        )
    }

    @Test
    fun `path segments reject parent references`() {
        assertThrows(IOException::class.java) { WebDavPaths.segments("video/anime", "../secret") }
        assertThrows(IOException::class.java) { WebDavPaths.segments("video/../anime", "ep.mkv") }

        assertEquals(
            listOf("video", "anime", "ep 01.mkv"),
            WebDavPaths.segments("/video/anime/", "/ep 01.mkv"),
        )
    }

    @Test
    fun `a plain 200 answer is not a webdav folder`() {
        withStubServer(status = 200, body = "<html>DSM web UI</html>") { port ->
            WebDavClient(config(port)).use { client ->
                val error = assertThrows(IOException::class.java) { client.list("") }

                assertEquals("Not a WebDAV folder (HTTP 200)", error.message)
            }
        }
    }

    @Test
    fun `getFileSize rejects a folder and accepts a file`() {
        withStubServer(status = 207, body = depthZeroDirectory) { port ->
            WebDavClient(config(port)).use { client ->
                assertThrows(IOException::class.java) { client.getFileSize("Movies") }
            }
        }
        withStubServer(status = 207, body = depthZeroFile) { port ->
            WebDavClient(config(port)).use { client ->
                assertEquals(138601394L, client.getFileSize("Movies/긴 영상 1080p.mkv"))
            }
        }
    }

    private fun config(port: Int) = WebDavConfig(
        secure = false,
        host = "127.0.0.1",
        port = port,
        basePath = "webdav",
        username = "dalbit",
        password = "test-pass-1".toCharArray(),
        pinnedSha256 = "",
    )

    private fun withStubServer(status: Int, body: String, block: (port: Int) -> Unit) {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        server.createContext("/") { exchange ->
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/xml; charset=utf-8")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            block(server.address.port)
        } finally {
            server.stop(0)
        }
    }
}
