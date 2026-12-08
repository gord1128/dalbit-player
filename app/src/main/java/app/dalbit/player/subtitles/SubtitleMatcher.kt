package app.dalbit.player.subtitles

object SubtitleMatcher {

    val SUBTITLE_EXTENSIONS: Set<String> = setOf("smi", "sami", "srt", "ass", "ssa", "vtt")

    private val KOREAN_TAG_TOKENS = setOf("ko", "kor", "kr", "korean")
    private val TAG_SEPARATORS = Regex("""[._-]""")

    /** Returns the subset of siblingNames that are subtitles for videoName, best first. */
    fun match(videoName: String, siblingNames: List<String>): List<String> {
        val videoBase = baseName(videoName)
        val korean = mutableListOf<String>()
        val exact = mutableListOf<String>()
        val other = mutableListOf<String>()

        for (name in siblingNames) {
            if (name.equals(videoName, ignoreCase = true)) continue
            val extension = extensionOf(name) ?: continue
            if (extension !in SUBTITLE_EXTENSIONS) continue

            val stem = name.substring(0, name.length - extension.length - 1)
            if (stem.equals(videoBase, ignoreCase = true)) {
                exact += name
                continue
            }
            if (!stem.startsWith("$videoBase.", ignoreCase = true)) continue

            val tag = stem.substring(videoBase.length + 1)
            val tokens = tag.split(TAG_SEPARATORS)
            if (tokens.any { it.lowercase() in KOREAN_TAG_TOKENS }) {
                korean += name
            } else {
                other += name
            }
        }

        return korean + exact + other
    }

    /** File name without its last extension; the whole name when there is none. */
    private fun baseName(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    /** Lowercase last extension, or null when the name has none. */
    private fun extensionOf(name: String): String? {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return null
        return name.substring(dot + 1).lowercase()
    }
}
