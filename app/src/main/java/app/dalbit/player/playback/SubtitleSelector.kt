package app.dalbit.player.playback

/** Preferred subtitle language for files without a user-chosen subtitle; [mpvValue] feeds mpv's `slang`. */
enum class SubtitleLanguagePreference(val label: String, val mpvValue: String, val isoCode: String?) {
    Auto("파일 기본", "", null),
    Korean("한국어", "kor,ko", "ko"),
    Japanese("일본어", "jpn,ja", "ja"),
    English("영어", "eng,en", "en"),
    Off("끄기", "", null),
}

/** Automatic subtitle pick; [KeepDefault] leaves the file's own default selection alone. */
sealed interface SubtitleChoice {
    data object KeepDefault : SubtitleChoice
    data object Off : SubtitleChoice
    data class Track(val id: Long) : SubtitleChoice
}

/** Picks a subtitle track for [SubtitleLanguagePreference] without changing the saved per-file choice. */
object SubtitleSelector {
    /** Non-forced, external, text, default tracks first; equal ranks keep list order. */
    private val ranking = compareBy<MediaTrack> { it.forced }
        .thenBy { !it.external }
        .thenBy { it.isBitmapSubtitle() }
        .thenBy { !it.isDefault }

    /** A sidecar without a usable tag is likelier the intended one than an untagged embedded track. */
    private val unknownRanking = compareBy<MediaTrack> { !it.external }
        .thenBy { it.forced }
        .thenBy { it.isBitmapSubtitle() }
        .thenBy { !it.isDefault }

    fun select(tracks: List<MediaTrack>, preference: SubtitleLanguagePreference): SubtitleChoice {
        val isoCode = when (preference) {
            SubtitleLanguagePreference.Auto -> return SubtitleChoice.KeepDefault
            SubtitleLanguagePreference.Off -> return SubtitleChoice.Off
            else -> preference.isoCode ?: return SubtitleChoice.KeepDefault
        }
        val subs = tracks.filter { it.type == "sub" && !it.secondary }
        val matching = subs.filter { TrackLabels.normalizeCode(it.language) == isoCode }
        val unknown = subs.filter { TrackLabels.normalizeCode(it.language) == null }
        val pick = matching.minWithOrNull(ranking) ?: unknown.minWithOrNull(unknownRanking)
        return pick?.let { SubtitleChoice.Track(it.id) } ?: SubtitleChoice.KeepDefault
    }
}
