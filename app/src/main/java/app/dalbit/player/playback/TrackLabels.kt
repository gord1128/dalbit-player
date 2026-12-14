package app.dalbit.player.playback

import java.util.Locale

/** Human labels for mpv track metadata: language names, codec names and channel layouts. */
internal object TrackLabels {
    /** ISO 639-2/B and /T codes carried by Matroska/mpv; [Locale] resolves the ISO 639-1 form. */
    private val ISO_639_2 = mapOf(
        "jpn" to "ja", "kor" to "ko", "eng" to "en", "chi" to "zh", "zho" to "zh",
        "ger" to "de", "deu" to "de", "fre" to "fr", "fra" to "fr", "spa" to "es",
        "ita" to "it", "por" to "pt", "rus" to "ru", "ara" to "ar", "hin" to "hi",
        "tha" to "th", "vie" to "vi", "ind" to "id", "may" to "ms", "msa" to "ms",
        "tur" to "tr", "pol" to "pl", "dut" to "nl", "nld" to "nl", "swe" to "sv",
        "nor" to "no", "dan" to "da", "fin" to "fi", "cze" to "cs", "ces" to "cs",
        "hun" to "hu", "rum" to "ro", "ron" to "ro", "ukr" to "uk", "heb" to "he",
        "gre" to "el", "ell" to "el", "per" to "fa", "fas" to "fa", "tam" to "ta",
        "tel" to "te", "mal" to "ml", "ben" to "bn", "urd" to "ur",
    )

    /** Two-letter codes plus the three-letter aliases above; anything else is not a language suffix. */
    private val knownCodes: Set<String> by lazy { Locale.getISOLanguages().toSet() + ISO_639_2.keys }

    /** Release-scene aliases that are not ISO codes; `.kr` would otherwise resolve to Kanuri. */
    private val aliases = mapOf(
        "kr" to "ko", "kor" to "ko", "korean" to "ko",
        "jp" to "ja", "jpn" to "ja", "japanese" to "ja",
        "eng" to "en", "english" to "en",
        "chs" to "zh", "cht" to "zh", "cn" to "zh",
    )

    /** Flags that follow the language token in sidecar names (`ep01.kr.forced.ass`). */
    private val modifierTokens = setOf("forced", "sdh", "cc", "hi", "default", "signs", "songs", "full")

    private const val UNKNOWN = "und"

    /** Normalized ISO 639-1 code for a track or filename language; null when unknown. */
    fun normalizeCode(code: String?): String? {
        val raw = code?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val primary = primary(raw)
        if (primary.isEmpty() || primary == UNKNOWN || primary == "mul" || primary == "zxx") return null
        return aliases[primary] ?: ISO_639_2[primary] ?: primary.takeIf { it in knownCodes }
    }

    /** Korean name for an mpv `lang` code; null for unknown, raw code when Locale has no name for it. */
    fun koreanName(code: String?): String? {
        val raw = code?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val primary = primary(raw)
        if (primary == UNKNOWN || primary == "mul" || primary == "zxx") return null
        // Release aliases (`kr`) name the same language as their ISO code (`ko`).
        val tag = aliases[primary] ?: ISO_639_2[primary] ?: primary
        val display = runCatching { Locale.forLanguageTag(tag).getDisplayLanguage(Locale.KOREAN) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && !it.equals(tag, ignoreCase = true) }
        return display ?: raw
    }

    /** Language suffix before the extension of an external subtitle (`name.ko.srt`, `name.kor.smi`). */
    fun languageFromFilename(filename: String?): String? {
        val name = filename?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // A cache path carries folder names that are not language tags.
        val base = name.substringAfterLast('/')
        val withoutExtension = base.substringBeforeLast('.', missingDelimiterValue = base)
        val segments = withoutExtension.split('.').toMutableList()
        while (segments.size > 1 && segments.last().trim().lowercase(Locale.US) in modifierTokens) {
            segments.removeAt(segments.lastIndex)
        }
        val suffix = segments.last().trim()
        aliases[suffix.lowercase(Locale.US)]?.let { return it }
        // `_xx` / `-xx` is a release tag, not an ISO suffix: only alias-map entries count there.
        val parts = suffix.split('_', '-').map { it.lowercase(Locale.US) }.filter { it.isNotEmpty() }
        parts.lastOrNull { it !in modifierTokens }?.let { aliases[it] }?.let { return it }
        // Without a dot-separated suffix the name's own words (`No_Game_No_Life`) are not language codes.
        if (segments.size == 1 || !looksLikeLanguageCode(suffix)) return null
        val primary = primary(suffix)
        if (primary.isEmpty() || primary == UNKNOWN || primary == "mul" || primary == "zxx" ||
            primary !in knownCodes) return null
        return ISO_639_2[primary] ?: primary
    }

    private val languageTag = Regex("^([a-z]{2,3})(?:[-_]([a-z0-9]{2,4}))?$", RegexOption.IGNORE_CASE)

    /** `pt-BR`-shaped suffix only: a region is 2 letters or 2–4 digits, a script 4 letters (`No-Sub` is a word). */
    private fun looksLikeLanguageCode(suffix: String): Boolean {
        val subtag = languageTag.matchEntire(suffix)?.groupValues?.get(2) ?: return false
        return subtag.isEmpty() || subtag.all { it.isDigit() } || subtag.length == 2 || subtag.length == 4
    }

    /** Friendly codec name (AAC, FLAC, Opus, AC-3, ASS, SRT, PGS …); raw name when unmapped. */
    fun codecName(codec: String?): String? {
        val raw = codec?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when (val code = raw.lowercase(Locale.US)) {
            "aac" -> "AAC"
            "flac" -> "FLAC"
            "opus" -> "Opus"
            "ac3" -> "AC-3"
            "eac3" -> "E-AC-3"
            "dts" -> "DTS"
            "dts-hd", "dtshd" -> "DTS-HD"
            "truehd" -> "TrueHD"
            "mp3" -> "MP3"
            "vorbis" -> "Vorbis"
            "ass", "ssa" -> "ASS"
            "subrip", "srt" -> "SRT"
            "smi", "sami" -> "SMI"
            "hdmv_pgs_subtitle", "pgssub", "pgs" -> "PGS"
            "dvd_subtitle" -> "DVD"
            "dvb_subtitle" -> "DVB"
            "webvtt", "vtt" -> "WebVTT"
            "mov_text" -> "MOV 텍스트"
            "text" -> "텍스트"
            else -> if (code.startsWith("pcm_")) "PCM" else raw.uppercase(Locale.US)
        }
    }

    /** Channel layout as mpv users read it: 2.0ch, 5.1ch, 7.1ch … */
    fun channelsLabel(channels: Int?): String? {
        val count = channels?.takeIf { it > 0 } ?: return null
        val layout = when {
            count == 1 -> "1.0"
            count == 2 -> "2.0"
            count >= 6 -> "${count - 1}.1"
            else -> "$count.0"
        }
        return "${layout}ch"
    }

    /** Supporting line of a track row: language · codec · channels · 기본 · 강제 · 외부 파일. */
    fun trackDetail(track: MediaTrack): String? {
        val language = koreanName(track.language)?.takeIf { it != track.displayTitle() }
        val parts = buildList {
            if (language != null) add(language)
            codecName(track.codec)?.let(::add)
            if (track.type == "audio") channelsLabel(track.channels)?.let(::add)
            if (track.isDefault) add("기본")
            if (track.forced) add("강제")
            if (track.external) add("외부 파일")
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    private fun primary(code: String): String =
        code.substringBefore('-').substringBefore('_').lowercase(Locale.US)
}
