package app.dalbit.player.subtitles

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

data class NormalizedSubtitle(
    val cleanText: String,
    val targetEncoding: Charset,
    val format: String
)

object SubtitleNormalizer {

    val CP949: Charset by lazy {
        try {
            Charset.forName("MS949")
        } catch (_: Exception) {
            try {
                Charset.forName("CP949")
            } catch (_: Exception) {
                Charset.forName("EUC-KR")
            }
        }
    }

    fun normalize(
        rawBytes: ByteArray,
        filename: String,
        forcedCharset: Charset? = null
    ): NormalizedSubtitle {
        val format = detectFormat(filename)
        val (decodedText, encoding) = if (forcedCharset != null) {
            decodeWithForcedCharset(rawBytes, forcedCharset)
        } else {
            decodeBytes(rawBytes)
        }

        val cleanText = if (format == "sami") {
            cleanSami(decodedText)
        } else {
            decodedText
        }

        return NormalizedSubtitle(
            cleanText = cleanText,
            targetEncoding = encoding,
            format = format
        )
    }

    fun detectFormat(filename: String): String {
        val lower = filename.lowercase()
        return when {
            lower.endsWith(".smi") || lower.endsWith(".sami") -> "sami"
            lower.endsWith(".srt") -> "srt"
            lower.endsWith(".ass") -> "ass"
            lower.endsWith(".ssa") -> "ssa"
            lower.endsWith(".vtt") -> "vtt"
            else -> "unknown"
        }
    }

    private fun decodeWithForcedCharset(bytes: ByteArray, charset: Charset): Pair<String, Charset> {
        val hasUtf8Bom = bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        val text = if (hasUtf8Bom && charset == StandardCharsets.UTF_8) {
            String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        } else {
            // Malformed input is replaced, not reported.
            String(bytes, charset)
        }
        return text to charset
    }

    private fun decodeBytes(bytes: ByteArray): Pair<String, Charset> {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8) to StandardCharsets.UTF_8
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE) to StandardCharsets.UTF_16LE
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE) to StandardCharsets.UTF_16BE
        }

        try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val charBuffer = decoder.decode(ByteBuffer.wrap(bytes))
            return charBuffer.toString() to StandardCharsets.UTF_8
        } catch (_: CharacterCodingException) {
            // Fall through to CP949
        }

        return try {
            val text = String(bytes, CP949)
            text to CP949
        } catch (_: Exception) {
            String(bytes, StandardCharsets.UTF_8) to StandardCharsets.UTF_8
        }
    }

    fun cleanSami(rawText: String): String {
        // <font> tags stay: FFmpeg's SAMI decoder turns them into colors, including unclosed or
        // upper-case ones. It does not decode entities, so those are decoded here; non-ASCII text
        // such as <기억상실> is then shown literally rather than parsed as a tag.
        return rawText.replace(Regex("""(?i)&nbsp;"""), " ")
            .replace(Regex("""(?i)&quot;"""), "\"")
            .replace(Regex("""(?i)&amp;"""), "&")
            .replace(Regex("""(?i)&lt;"""), "<")
            .replace(Regex("""(?i)&gt;"""), ">")
    }
}
