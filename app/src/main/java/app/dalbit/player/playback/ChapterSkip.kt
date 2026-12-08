package app.dalbit.player.playback

/** A chapter range the user can jump past, e.g. an anime opening. */
data class SkipTarget(val label: String, val startSeconds: Double, val endSeconds: Double)

object ChapterSkip {
    private const val LABEL = "오프닝 건너뛰기"

    /** Titles that look like an opening must also last about as long as one. */
    private val OPENING_SECONDS = 30.0..180.0

    /** Untitled fallback: an opening of a TV episode starts early and runs about a minute and a half. */
    private const val FALLBACK_START_LIMIT_SECONDS = 300.0
    private val FALLBACK_SECONDS = 80.0..105.0
    private val EPISODE_SECONDS = 600.0..3600.0

    /** The chip is not offered right at the end, where skipping would overshoot the opening. */
    private const val ACTIVE_END_MARGIN_SECONDS = 2.0

    private val openingTitle = Regex(
        "(?i)(^|[\\s_\\-\\[(])(op\\d*|opening|intro|오프닝|オープニング)($|[\\s_\\-\\])])",
    )
    private val genericChapterTitle = Regex("^(chapter|챕터)\\s*\\d+$", RegexOption.IGNORE_CASE)
    private val timecodeTitle = Regex("^\\d{1,2}:\\d{2}(:\\d{2}(\\.\\d+)?)?$")

    /** The chapter to skip as an opening, or null when nothing is certain enough. */
    fun findOpening(chapters: List<MediaChapter>, durationSeconds: Double?): SkipTarget? {
        val spans = chapterSpans(chapters, durationSeconds)
        if (spans.isEmpty()) return null
        // A named chapter is trusted to be named on purpose; the fallback is only for nameless files.
        if (chapters.any { !isGenericTitle(it.title) }) {
            return spans.firstOrNull { span ->
                openingTitle.containsMatchIn(span.title) && span.length in OPENING_SECONDS
            }?.toTarget()
        }
        val duration = durationSeconds ?: return null
        if (duration !in EPISODE_SECONDS) return null
        // The first three minutes of an anime can hold both a cold open and the opening;
        // two matching candidates mean the file does not say which one is the opening.
        return spans
            .filter { it.startSeconds <= FALLBACK_START_LIMIT_SECONDS && it.length in FALLBACK_SECONDS }
            .singleOrNull()
            ?.toTarget()
    }

    /** [target] while [positionSeconds] is inside [start, end - 2), otherwise null. */
    fun activeAt(target: SkipTarget?, positionSeconds: Double): SkipTarget? =
        target?.takeIf {
            positionSeconds >= it.startSeconds &&
                positionSeconds < it.endSeconds - ACTIVE_END_MARGIN_SECONDS
        }

    /** mpv chapters have no end; each runs until the next chapter, the last one until the file ends. */
    private fun chapterSpans(chapters: List<MediaChapter>, durationSeconds: Double?): List<Span> =
        chapters.mapIndexedNotNull { index, chapter ->
            val end = if (index + 1 < chapters.size) chapters[index + 1].startSeconds else durationSeconds
            if (end == null || end <= chapter.startSeconds) null
            else Span(chapter.title, chapter.startSeconds, end)
        }

    private fun isGenericTitle(title: String): Boolean {
        val trimmed = title.trim()
        return trimmed.isEmpty() ||
            genericChapterTitle.matches(trimmed) ||
            timecodeTitle.matches(trimmed)
    }

    private data class Span(val title: String, val startSeconds: Double, val endSeconds: Double) {
        val length: Double get() = endSeconds - startSeconds

        fun toTarget(): SkipTarget = SkipTarget(LABEL, startSeconds, endSeconds)
    }
}
