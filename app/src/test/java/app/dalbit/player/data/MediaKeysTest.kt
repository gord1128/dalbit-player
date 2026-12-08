package app.dalbit.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaKeysTest {
    @Test
    fun `same file from MediaStore, document id and file path yields one key`() {
        val expected = "local:primary/Movies/VelaTest/ep02.mkv"
        assertEquals(expected, MediaKeys.fromMediaStore("external_primary", "Movies/VelaTest/", "ep02.mkv"))
        assertEquals(expected, MediaKeys.fromExternalStorageDocumentId("primary:Movies/VelaTest/ep02.mkv"))
        assertEquals(expected, MediaKeys.fromFilePath("/storage/emulated/0/Movies/VelaTest/ep02.mkv"))
    }

    @Test
    fun `removable volume ids match across sources regardless of case`() {
        val expected = "local:1234-ABCD/Video/a.mkv"
        assertEquals(expected, MediaKeys.fromMediaStore("1234-abcd", "Video", "a.mkv"))
        assertEquals(expected, MediaKeys.fromExternalStorageDocumentId("1234-ABCD:Video/a.mkv"))
        assertEquals(expected, MediaKeys.fromFilePath("/storage/1234-ABCD/Video/a.mkv"))
        assertEquals("local:1234-ABCD/x.mkv", MediaKeys.fromExternalStorageDocumentId("1234-abcd:x.mkv"))
    }

    @Test
    fun `empty relative path leaves the file at the volume root`() {
        assertEquals("local:primary/a.mkv", MediaKeys.fromMediaStore("external_primary", "", "a.mkv"))
        assertEquals("local:primary/a.mkv", MediaKeys.fromMediaStore("external_primary", null, "a.mkv"))
    }

    @Test
    fun `external alias maps to primary storage`() {
        assertEquals("local:primary/Movies/a.mkv", MediaKeys.fromMediaStore("external", "Movies/", "a.mkv"))
    }

    @Test
    fun `home documents land under Documents`() {
        assertEquals("local:primary/Documents/x/y.mkv", MediaKeys.fromExternalStorageDocumentId("home:x/y.mkv"))
    }

    @Test
    fun `sdcard and self paths belong to primary storage`() {
        assertEquals("local:primary/Movies/a.mkv", MediaKeys.fromFilePath("/sdcard/Movies/a.mkv"))
        assertEquals("local:primary/Movies/a.mkv", MediaKeys.fromFilePath("/storage/self/primary/Movies/a.mkv"))
    }

    @Test
    fun `unidentifiable sources yield null`() {
        assertNull(MediaKeys.fromFilePath("/storage/emulated/10/Movies/a.mkv"))
        assertNull(MediaKeys.fromFilePath("/data/local/tmp/a.mkv"))
        assertNull(MediaKeys.fromExternalStorageDocumentId("nocolon"))
        // A bare volume or folder root is not a file; one shared key would merge unrelated entries.
        assertNull(MediaKeys.fromExternalStorageDocumentId("primary:/"))
        assertNull(MediaKeys.fromExternalStorageDocumentId("home:/"))
        assertNull(MediaKeys.fromExternalStorageDocumentId(" :Movies/a.mkv"))
        assertNull(MediaKeys.fromFilePath("/storage/emulated/0/"))
        assertNull(MediaKeys.fromMediaStore("external_primary", "Movies", null))
    }
}
