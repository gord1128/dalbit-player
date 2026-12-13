package app.dalbit.player.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class LogRedactionTest {
    @Test
    fun `keeps scheme and host and masks the path`() {
        assertEquals(
            "open 'http://127.0.0.1:8920/<가림>' now",
            redactLogUrls("open 'http://127.0.0.1:8920/abc123token/file.mkv' now"),
        )
    }

    @Test
    fun `strips credentials from network folder URLs`() {
        assertEquals(
            "smb://nas.local/<가림>",
            redactLogUrls("smb://user:secret@nas.local/anime/[Group] Show - 01.mkv"),
        )
    }

    @Test
    fun `masks query strings and fragments`() {
        assertEquals(
            "https://cdn.example.com/<가림>",
            redactLogUrls("https://cdn.example.com/video?token=abc#t=12"),
        )
    }

    @Test
    fun `handles every supported scheme`() {
        assertEquals(
            "dav://host/<가림>\ndavs://host/<가림>\nhttp://host/<가림>\nhttps://host/<가림>",
            redactLogUrls("dav://host/a\ndavs://host/b\nhttp://host/c\nhttps://host/d"),
        )
    }

    @Test
    fun `leaves bare hosts and unrelated text alone`() {
        assertEquals(
            "ao: audiotrack current-ao: alsa\nhttp://host",
            redactLogUrls("ao: audiotrack current-ao: alsa\nhttp://host"),
        )
    }
}
