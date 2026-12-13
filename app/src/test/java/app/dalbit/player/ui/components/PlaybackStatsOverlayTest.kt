package app.dalbit.player.ui.components

import app.dalbit.player.playback.MediaInfo
import app.dalbit.player.playback.ShaderPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStatsOverlayTest {

    private val info = MediaInfo(
        decoder = "mediacodec-copy",
        softwareDecoding = false,
        videoFormat = "hevc",
        width = 1920,
        height = 1080,
        fps = 23.976,
        pixelFormat = "yuv420p10",
        source = "로컬",
        cacheSeconds = 12.4,
        shader = ShaderPreset.FSR,
        outputWidth = 2560,
        outputHeight = 1440,
        displayFps = 120.0,
        decoderDropCount = 0,
        frameDropCount = 2,
        audioCodec = "ac3",
        audioSampleRate = 48000,
        audioChannelCount = 2,
        audioOutput = "audiotrack",
        audioOutFormat = "spdif-ac3",
        avSyncSeconds = 0.012,
        videoBitrate = 8_400_000.0,
        audioBitrate = 640_000.0,
        cacheSpeed = 8_200_000.0,
    )

    @Test
    fun `rows carry the file, video chain, decoder and drops`() {
        val rows = buildStatsRows("ep01.mkv", info)
        assertEquals(listOf("파일", "영상", "프레임", "코덱", "드롭", "오디오", "싱크", "비트레이트", "캐시"), rows.map { it.label })

        assertEquals("ep01.mkv", rows.first { it.label == "파일" }.value)
        // FSR upscales the luma to the output size: source -> output, one arrow.
        assertEquals("1920×1080 → 2560×1440", rows.first { it.label == "영상" }.value)
        assertEquals("23.976 fps · 120.0 Hz", rows.first { it.label == "프레임" }.value)
        assertEquals("HEVC (yuv420p10) · HW mediacodec-copy", rows.first { it.label == "코덱" }.value)
        assertEquals("디코더 0 · VO 2", rows.first { it.label == "드롭" }.value)
    }

    @Test
    fun `audio row names the codec, rate, channels, output and passthrough`() {
        val audio = buildStatsRows("ep01.mkv", info).first { it.label == "오디오" }.value
        assertEquals("AC-3 · 48.0 kHz · 2ch · audiotrack · 패스스루", audio)
    }

    @Test
    fun `sync, bitrate and cache use the compact units`() {
        val rows = buildStatsRows("ep01.mkv", info)
        assertEquals("+12 ms", rows.first { it.label == "싱크" }.value)
        assertEquals("영상 8.4 Mbps · 오디오 640 kbps", rows.first { it.label == "비트레이트" }.value)
        assertEquals("12.4초 · 8.2 MB/s", rows.first { it.label == "캐시" }.value)
    }

    @Test
    fun `software decoding is named without a hwdec value`() {
        val sw = info.copy(decoder = null, softwareDecoding = true)
        val codec = buildStatsRows("ep01.mkv", sw).first { it.label == "코덱" }.value
        assertTrue(codec.endsWith("SW"))
    }

    @Test
    fun `missing facts drop their rows instead of showing placeholders`() {
        val minimal = MediaInfo(
            decoder = null,
            softwareDecoding = false,
            videoFormat = null,
            width = null,
            height = null,
            fps = null,
            pixelFormat = null,
            source = "로컬",
            cacheSeconds = null,
        )
        val rows = buildStatsRows(null, minimal)
        assertEquals(listOf("영상", "코덱"), rows.map { it.label })
        assertEquals("—", rows.first { it.label == "영상" }.value)
        assertEquals("HW", rows.first { it.label == "코덱" }.value)
        assertTrue(buildStatsRows(null, null).isEmpty())
    }

    @Test
    fun `formatters reject missing or nonsensical values`() {
        assertNull(formatStatsBitrate(null))
        assertNull(formatStatsBitrate(-1.0))
        assertNull(formatStatsSampleRate(0))
        assertNull(formatStatsSpeed(Double.NaN))
        assertNull(formatStatsSync(null))
        assertEquals("0 ms", formatStatsSync(0.0))
        assertEquals("-25 ms", formatStatsSync(-0.025))
    }
}
