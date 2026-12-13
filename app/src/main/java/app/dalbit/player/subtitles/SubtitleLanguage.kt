package app.dalbit.player.subtitles

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Guesses an external subtitle's language from its dialogue text when neither mpv nor the file
 * name carries one. Sidecars reach mpv as normalized UTF-8 copies in [SidecarCache], so reading the
 * copy is cheap and charset-safe.
 */
internal object SubtitleLanguage {
    /** Enough dialogue to decide; a whole episode's subtitle is usually well under this. */
    private const val READ_LIMIT = 256 * 1024

    /** path → (lastModified, guess); a re-encode rewrites the file and so invalidates its entry. */
    private val guesses = ConcurrentHashMap<String, Pair<Long, String?>>()

    /** ISO 639-1 code, or null when the file is unreadable or the text is not clearly one language. */
    fun guess(path: String?): String? {
        val file = path?.let(::File)?.takeIf { it.isFile } ?: return null
        val modified = file.lastModified()
        guesses[file.path]?.let { (stamp, guess) -> if (stamp == modified) return guess }
        val text = runCatching {
            // InputStream.readNBytes needs API 33; minSdk is 31.
            file.inputStream().use { input ->
                val buffer = ByteArray(READ_LIMIT)
                var length = 0
                while (length < buffer.size) {
                    val read = input.read(buffer, length, buffer.size - length)
                    if (read < 0) break
                    length += read
                }
                String(buffer, 0, length, Charsets.UTF_8)
            }
        }.getOrNull() ?: return null
        val guess = fromText(dialogue(text, SubtitleNormalizer.detectFormat(file.name)))
        guesses[file.path] = modified to guess
        return guess
    }

    /** The spoken lines only: headers, styles, timestamps and markup would skew the count to Latin. */
    fun dialogue(text: String, format: String): String = when (format) {
        "ass", "ssa" -> text.lineSequence()
            .filter { it.startsWith("Dialogue:", ignoreCase = true) }
            // Text is the tenth field; earlier fields never contain commas.
            .map { line -> line.split(',', limit = 10).getOrElse(9) { "" } }
            .joinToString("\n")
            .replace(Regex("""\{[^}]*}"""), " ")
            .replace("\\N", " ").replace("\\n", " ")
        "sami" -> text
            .replace(Regex("""(?is)<style.*?</style>|<head.*?</head>|<!--.*?-->"""), " ")
            .replace(Regex("""<[^>]*>"""), " ")
            .replace(Regex("""&[a-zA-Z]+;"""), " ")
        else -> text.lineSequence()
            .filterNot { line -> line.isBlank() || line.trim().all(Char::isDigit) || "-->" in line }
            .joinToString("\n")
            .replace(Regex("""<[^>]*>|\{[^}]*}"""), " ")
    }

    private val englishWords = setOf(
        "the", "you", "i", "to", "a", "and", "is", "it", "that", "of", "what", "in", "me", "this",
        "my", "we", "your", "don't", "i'm", "it's", "be", "do", "are", "have", "no", "not", "for",
    )

    /**
     * Korean wins whenever Hangul is a real share of the letters (bilingual Korean/English SMI is
     * common); kana marks Japanese; Han alone marks Chinese; Latin counts as English only with
     * common English words, so French or Spanish stay unknown.
     */
    fun fromText(text: String): String? {
        var hangul = 0
        var kana = 0
        var han = 0
        var latin = 0
        for (char in text) {
            when (char) {
                in '\uAC00'..'\uD7A3', in '\u1100'..'\u11FF', in '\u3130'..'\u318F' -> hangul++
                in '\u3040'..'\u30FF' -> kana++
                in '\u4E00'..'\u9FFF' -> han++
                in 'a'..'z', in 'A'..'Z' -> latin++
            }
        }
        val letters = hangul + kana + han + latin
        if (letters < 20) return null
        return when {
            hangul >= letters * 0.15 -> "ko"
            kana >= letters * 0.10 -> "ja"
            han >= letters * 0.30 -> "zh"
            latin >= letters * 0.60 && isEnglish(text) -> "en"
            else -> null
        }
    }

    private fun isEnglish(text: String): Boolean {
        val words = Regex("""[A-Za-z']+""").findAll(text).map { it.value.lowercase() }.toList()
        if (words.isEmpty()) return false
        return words.count { it in englishWords } >= words.size * 0.08
    }
}
