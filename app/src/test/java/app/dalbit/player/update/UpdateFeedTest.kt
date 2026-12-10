package app.dalbit.player.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class UpdateFeedTest {
    @Test
    fun `parses a published release`() {
        val parsed = UpdateFeed.parse(
            """
            {
              "tag_name": "v0.2.0",
              "html_url": "https://github.com/gord1128/dalbit-player/releases/tag/v0.2.0",
              "body": "변경 사항",
              "assets": [
                {"name": "checksums.txt", "browser_download_url": "https://example.com/checksums.txt", "size": 10},
                {"name": "dalbit.apk", "browser_download_url": "https://example.com/dalbit.apk", "size": 12345678}
              ]
            }
            """
        )
        val release = (parsed as UpdateFeed.Parsed.Release).info
        assertEquals("0.2.0", release.version)
        assertEquals("https://example.com/dalbit.apk", release.apkUrl)
        assertEquals(12345678L, release.apkBytes)
        assertEquals("변경 사항", release.notes)
        assertEquals("https://github.com/gord1128/dalbit-player/releases/tag/v0.2.0", release.pageUrl)
    }

    @Test
    fun `missing apk asset is reported`() {
        val parsed = UpdateFeed.parse(
            """
            {"tag_name": "v0.2.0", "html_url": "https://example.com", "body": "",
             "assets": [{"name": "dalbit.zip", "browser_download_url": "https://example.com/dalbit.zip", "size": 1}]}
            """
        )
        assertEquals(UpdateFeed.Parsed.NoApk, parsed)
    }

    @Test
    fun `null body becomes empty notes`() {
        val parsed = UpdateFeed.parse(
            """
            {"tag_name": "v0.2.0", "html_url": "https://example.com", "body": null,
             "assets": [{"name": "dalbit.apk", "browser_download_url": "https://example.com/dalbit.apk", "size": 1}]}
            """
        )
        val release = (parsed as UpdateFeed.Parsed.Release).info
        assertEquals("", release.notes)
    }

    @Test
    fun `newer tag is available`() {
        assertTrue(UpdateFeed.isNewer(parts("0.2.0"), parts("0.1.0")))
        assertTrue(UpdateFeed.isNewer(parts("1.0.0"), parts("0.9.9")))
    }

    @Test
    fun `equal versions are up to date`() {
        assertFalse(UpdateFeed.isNewer(parts("0.1.0"), parts("0.1.0")))
        assertEquals("0.1.0", UpdateFeed.normalizeTag("v0.1.0"))
    }

    @Test
    fun `missing parts count as zero`() {
        assertFalse(UpdateFeed.isNewer(parts("0.1"), parts("0.1.0")))
        assertTrue(UpdateFeed.isNewer(parts("0.1.1"), parts("0.1")))
    }

    @Test
    fun `debug suffix is stripped from the installed version`() {
        assertEquals("0.1.0", UpdateFeed.stripBuildSuffix("0.1.0-debug"))
        assertFalse(UpdateFeed.isNewer(parts("0.1.0"), parts(UpdateFeed.stripBuildSuffix("0.1.0-debug"))))
    }

    @Test
    fun `pre-release tag is unparseable`() {
        assertNull(UpdateFeed.parts(UpdateFeed.normalizeTag("v1.0.0-beta")))
    }

    private fun parts(version: String): List<Int> = requireNotNull(UpdateFeed.parts(version))
}
