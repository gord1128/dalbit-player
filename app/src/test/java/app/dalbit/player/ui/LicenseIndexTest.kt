package app.dalbit.player.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class LicenseIndexTest {

    // Unit tests run with the module directory (app/) as working directory.
    private val licensesDir: File get() = File("src/main/assets/licenses")

    @Test
    fun `bundled index parses and every referenced file exists`() {
        val index = parseLicenseIndex(File(licensesDir, "index.json").readText())

        val app = requireNotNull(index.app) { "index.json has no app block" }
        assertEquals("GPL-3.0-or-later", app.license)
        assertTrue(app.sourceUrl.startsWith("https://"))
        val appLicenseFile = requireNotNull(app.licenseFile) { "app licenseFile missing" }
        assertTrue("missing app license file: $appLicenseFile", File(licensesDir, appLicenseFile).isFile)

        assertTrue(index.components.isNotEmpty())
        for (component in index.components) {
            assertTrue("component ${component.id} has no files", component.files.isNotEmpty())
            for (file in component.files) {
                assertTrue("missing license file: $file (${component.id})", File(licensesDir, file).isFile)
            }
        }
    }

    @Test
    fun `dot and dot-dot paths are dropped`() {
        val json = """
            {
              "app": {
                "name": "달빛 (Dalbit)",
                "license": "GPL-3.0-or-later",
                "sourceUrl": "https://example.com/source",
                "licenseFile": "../secret.txt"
              },
              "components": [
                {
                  "id": "sample",
                  "name": "Sample",
                  "version": "1.0",
                  "license": "MIT",
                  "url": "https://example.com",
                  "files": ["./ok.txt", "../bad.txt", "ok/../../bad.txt", "..", "/abs.txt", "ok.txt"]
                }
              ]
            }
        """.trimIndent()

        val index = parseLicenseIndex(json)

        assertNull(index.app?.licenseFile)
        assertEquals(listOf("ok.txt"), index.components.single().files)
    }
}
