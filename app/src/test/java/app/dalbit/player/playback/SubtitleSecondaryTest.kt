package app.dalbit.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleSecondaryTest {
    @Test
    fun `bitmap subtitle codecs cannot be shown as a secondary`() {
        val bitmap = listOf("hdmv_pgs_subtitle", "dvd_subtitle", "dvb_subtitle", "xsub", "HDMV_PGS_SUBTITLE")
        bitmap.forEach { codec ->
            assertTrue(codec, MediaTrack(1, "sub", "PGS", "kor", false, external = false, codec = codec).isBitmapSubtitle())
        }
        val text = listOf("ass", "subrip", "smi", null)
        text.forEach { codec ->
            assertFalse(codec ?: "null", MediaTrack(1, "sub", "자막", "jpn", false, external = false, codec = codec).isBitmapSubtitle())
        }
    }

    @Test
    fun `subtitle scale is clamped to 50-200 percent and rounded to ten percent steps`() {
        assertEquals(1.0, normalizeSubtitleScale(1.0), 0.0)
        assertEquals(1.1, normalizeSubtitleScale(1.06), 0.0)
        assertEquals(0.9, normalizeSubtitleScale(1.0 - 0.1), 0.0)
        // A ±10% tap on the rounded value still lands on the next step (1.2 + 0.1 is 1.2999… in binary).
        assertEquals(1.3, normalizeSubtitleScale(1.2 + 0.1), 0.0)
        assertEquals(0.5, normalizeSubtitleScale(0.1), 0.0)
        assertEquals(2.0, normalizeSubtitleScale(3.0), 0.0)
    }
}
