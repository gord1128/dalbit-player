package app.dalbit.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.dalbit.player.playback.MediaInfo
import app.dalbit.player.playback.computeUpscalePlan
import app.dalbit.player.ui.theme.DalbitTheme
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** One label/value line of the statistics panel. */
data class StatsRow(val label: String, val value: String)

/** Video bitrate: Mbps above one million, kbps below. */
fun formatStatsBitrate(bitsPerSecond: Double?): String? {
    val bits = bitsPerSecond?.takeIf { it.isFinite() && it > 0.0 } ?: return null
    return if (bits >= 1_000_000.0) {
        String.format(Locale.US, "%.1f Mbps", bits / 1_000_000.0)
    } else {
        String.format(Locale.US, "%.0f kbps", bits / 1_000.0)
    }
}

fun formatStatsSampleRate(hz: Int?): String? =
    hz?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f kHz", it / 1000.0) }

/** A/V offset in whole milliseconds, signed because ahead and behind both matter. */
fun formatStatsSync(seconds: Double?): String? {
    val value = seconds?.takeIf { it.isFinite() } ?: return null
    val ms = (value * 1000).roundToInt()
    return if (ms == 0) "0 ms" else String.format(Locale.US, "%+d ms", ms)
}

fun formatStatsSpeed(bytesPerSecond: Double?): String? =
    bytesPerSecond?.takeIf { it.isFinite() && it >= 0.0 }
        ?.let { String.format(Locale.US, "%.1f MB/s", it / 1_000_000.0) }

fun formatStatsCache(seconds: Double?): String? =
    seconds?.takeIf { it.isFinite() && it >= 0.0 }?.let { String.format(Locale.US, "%.1f초", it) }

fun formatStatsFps(fps: Double?): String? =
    fps?.takeIf { it.isFinite() && it > 0.0 }?.let { String.format(Locale.US, "%.3f fps", it) }

fun formatStatsDisplayFps(fps: Double?): String? =
    fps?.takeIf { it.isFinite() && it > 0.0 }?.let { String.format(Locale.US, "%.1f Hz", it) }

/** `1920×1080 → 2560×1440`, reusing the inspector's shader plan. */
fun formatStatsVideoLine(info: MediaInfo): String {
    val width = info.width?.takeIf { it > 0 }
    val height = info.height?.takeIf { it > 0 }
    if (width == null || height == null) return "—"
    val preset = info.shader
    val outputWidth = info.outputWidth
    val outputHeight = info.outputHeight
    if (preset == null || outputWidth == null || outputHeight == null) return "${width}×${height}"
    return computeUpscalePlan(preset, width, height, outputWidth, outputHeight).resolutionText
}

/** Every line of the panel, in display order; empty values are omitted. */
fun buildStatsRows(displayName: String?, info: MediaInfo?): List<StatsRow> {
    val rows = mutableListOf<StatsRow>()
    displayName?.takeIf { it.isNotBlank() }?.let { rows += StatsRow("파일", it) }
    if (info == null) return rows

    rows += StatsRow("영상", formatStatsVideoLine(info))

    val frame = listOfNotNull(formatStatsFps(info.fps), formatStatsDisplayFps(info.displayFps))
        .joinToString(" · ")
    if (frame.isNotBlank()) rows += StatsRow("프레임", frame)

    val codecName = info.videoFormat?.takeIf { it.isNotBlank() }?.let(::formatStatsCodec)
    val pixel = info.pixelFormat?.takeIf { it.isNotBlank() }?.let { "($it)" }
    val codec = listOfNotNull(codecName?.let { if (pixel != null) "$it $pixel" else it }, statsDecoder(info))
        .joinToString(" · ")
    if (codec.isNotBlank()) rows += StatsRow("코덱", codec)

    if (info.decoderDropCount != null || info.frameDropCount != null) {
        rows += StatsRow(
            "드롭",
            "디코더 ${info.decoderDropCount ?: 0} · VO ${info.frameDropCount ?: 0}",
        )
    }

    val audio = listOfNotNull(
        info.audioCodec?.takeIf { it.isNotBlank() }?.let(::formatStatsCodec),
        formatStatsSampleRate(info.audioSampleRate),
        info.audioChannelCount?.takeIf { it > 0 }?.let { "${it}ch" },
        info.audioOutput?.takeIf { it.isNotBlank() },
        "패스스루".takeIf { info.audioOutFormat?.startsWith("spdif") == true },
    ).joinToString(" · ")
    if (audio.isNotBlank()) rows += StatsRow("오디오", audio)

    formatStatsSync(info.avSyncSeconds)?.let { rows += StatsRow("싱크", it) }

    val bitrate = listOfNotNull(
        formatStatsBitrate(info.videoBitrate)?.let { "영상 $it" },
        formatStatsBitrate(info.audioBitrate)?.let { "오디오 $it" },
    ).joinToString(" · ")
    if (bitrate.isNotBlank()) rows += StatsRow("비트레이트", bitrate)

    val cache = listOfNotNull(formatStatsCache(info.cacheSeconds), formatStatsSpeed(info.cacheSpeed))
        .joinToString(" · ")
    if (cache.isNotBlank()) rows += StatsRow("캐시", cache)

    return rows
}

private fun statsDecoder(info: MediaInfo): String? = when {
    info.softwareDecoding -> "SW"
    info.decoder?.isNotBlank() == true -> "HW ${info.decoder}"
    else -> "HW"
}

private fun formatStatsCodec(raw: String): String = when (raw.trim().lowercase(Locale.US)) {
    "h264", "avc1" -> "H.264"
    "hevc", "h265" -> "HEVC"
    "av1" -> "AV1"
    "vp9" -> "VP9"
    "aac" -> "AAC"
    "ac3" -> "AC-3"
    "eac3" -> "E-AC-3"
    "dts" -> "DTS"
    "flac" -> "FLAC"
    "opus" -> "Opus"
    "mp3" -> "MP3"
    "truehd" -> "TrueHD"
    else -> raw.trim().uppercase(Locale.US)
}

private val StatsTextStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 11.sp,
    fontFeatureSettings = "tnum",
    lineHeight = 15.sp,
)

/**
 * Netflix-style statistics panel over the video, top left. Polls only while visible; a plain glass
 * plate with a 1 dp border and no shadow, per DESIGN.md.
 */
@Composable
fun PlaybackStatsOverlay(
    displayName: String?,
    mediaInfo: MediaInfo?,
    visible: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                onRefresh()
                delay(1000)
            }
        }
    }

    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .widthIn(max = 380.dp)
            .clip(shape)
            .background(DalbitTheme.colors.glassChip)
            .border(1.dp, DalbitTheme.colors.glassBorder, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val rows = buildStatsRows(displayName, mediaInfo)
        if (rows.isEmpty()) {
            Text("통계를 읽는 중…", color = DalbitTheme.colors.onGlassSecondary, style = StatsTextStyle)
        }
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = row.label,
                    color = DalbitTheme.colors.onGlassSecondary,
                    style = StatsTextStyle,
                    modifier = Modifier.width(60.dp),
                    maxLines = 1,
                )
                Text(
                    text = row.value,
                    color = DalbitTheme.colors.onGlassPrimary,
                    style = StatsTextStyle,
                    maxLines = 2,
                )
            }
        }
    }
}
