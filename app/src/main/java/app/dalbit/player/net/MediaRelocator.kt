package app.dalbit.player.net

import app.dalbit.player.playback.VideoFiles
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** How far a relocation may search: the number of parent steps and of directory listings. */
data class RelocationBudget(val maxUpwardSteps: Int = 3, val maxListCalls: Int = 12)

sealed interface RelocationOutcome {
    data class Found(val path: String) : RelocationOutcome
    data class NotFound(val nearestDir: String?) : RelocationOutcome
    data class Ambiguous(val dir: String) : RelocationOutcome
    data class Aborted(val error: Throwable) : RelocationOutcome
}

/**
 * Finds where a moved or renamed network file went, using only the share listing. The search is
 * deliberately exact: normalized folder names must be equal and the episode token must match, so a
 * renamed file is never replaced by a different episode.
 */
object MediaRelocator {

    suspend fun relocate(
        originalPath: String,
        list: (String) -> List<SmbEntry>,
        budget: RelocationBudget = RelocationBudget(),
    ): RelocationOutcome {
        val segments = originalPath.trim('/').split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return RelocationOutcome.NotFound(null)
        val fileName = segments.last()
        val lister = Lister(list, budget.maxListCalls)

        try {
            var nearestDir = segments.dropLast(1).joinToString("/")
            var steps = 0
            while (true) {
                if (lister.exhausted) return RelocationOutcome.NotFound(null)
                if (lister.entries(nearestDir) != null) break
                if (nearestDir.isEmpty() || steps >= budget.maxUpwardSteps) {
                    return RelocationOutcome.NotFound(null)
                }
                nearestDir = parentOf(nearestDir)
                steps++
            }

            val nearestSegments = if (nearestDir.isEmpty()) emptyList() else nearestDir.split('/')
            val missingFolders = segments.subList(nearestSegments.size, segments.lastIndex)
            val nearestIsSeason = parseSeasonFolder(nearestSegments.lastOrNull().orEmpty())
            val seriesSegment = missingFolders.firstOrNull { parseSeasonFolder(it) == null }
            val missingSeason = missingFolders.mapNotNull { parseSeasonFolder(it) }.firstOrNull()
            val originalSeason = missingSeason ?: nearestIsSeason ?: extractEpisodeToken(fileName, null)?.first

            val seriesDirs = ArrayList<SeriesDir>()
            if (seriesSegment != null) {
                val target = normalizeFolderName(seriesSegment)
                // An empty normalized name would match every folder that also normalizes to nothing.
                if (target.isNotEmpty()) {
                    for (entry in lister.entries(nearestDir) ?: emptyList()) {
                        if (!entry.isDirectory || normalizeFolderName(entry.name) != target) continue
                        val candidate = join(nearestDir, entry.name)
                        if (seriesDirs.none { it.path == candidate }) seriesDirs += SeriesDir(candidate, null)
                        if (seriesDirs.size >= MAX_SERIES_CANDIDATES) break
                    }
                }
            } else {
                val parent = parentOf(nearestDir)
                if (nearestIsSeason != null && parent != nearestDir) {
                    // The nearest surviving folder is a season folder: search its series folder so
                    // the season number still comes from the season folder's name.
                    seriesDirs += SeriesDir(parent, null)
                } else {
                    seriesDirs += SeriesDir(nearestDir, nearestIsSeason)
                }
            }

            val candidates = ArrayList<Candidate>()
            for (seriesDir in seriesDirs) {
                val entries = lister.entries(seriesDir.path) ?: continue
                val seasonDirs = entries.asSequence()
                    .filter { it.isDirectory }
                    .mapNotNull { entry ->
                        parseSeasonFolder(entry.name)?.let { SeasonDir(entry.name, it) }
                    }
                    .sortedWith(compareBy<SeasonDir>({ if (it.number == originalSeason) 0 else 1 }, { it.number }, { it.name }))
                    .toList()
                for (entry in entries) {
                    if (!entry.isDirectory && VideoFiles.isVideo(entry.name)) {
                        candidates += Candidate(
                            path = join(seriesDir.path, entry.name),
                            name = entry.name,
                            season = seriesDir.rootSeason,
                            inSeriesRoot = true,
                            seriesHasSeasonDirs = seasonDirs.isNotEmpty(),
                        )
                    }
                }
                for (season in seasonDirs) {
                    val seasonDir = join(seriesDir.path, season.name)
                    val files = lister.entries(seasonDir) ?: continue
                    for (entry in files) {
                        if (!entry.isDirectory && VideoFiles.isVideo(entry.name)) {
                            candidates += Candidate(
                                path = join(seasonDir, entry.name),
                                name = entry.name,
                                season = season.number,
                                inSeriesRoot = false,
                                seriesHasSeasonDirs = true,
                            )
                        }
                    }
                }
            }

            val originalToken = extractEpisodeToken(fileName, originalSeason)
            val originalStem = if (originalToken == null) normalizeFileStem(fileName) else ""
            val survivors = candidates.distinctBy { it.path }.filter { candidate ->
                if (originalToken != null) {
                    val token = extractEpisodeToken(candidate.name, candidate.season) ?: return@filter false
                    if (token.second != originalToken.second) return@filter false
                    val originalSeasonNumber = originalToken.first
                    // A season-less candidate would silently match any season; only a single-season
                    // series folder root is allowed to stand in for an explicit season.
                    if (originalSeasonNumber != null && token.first == null &&
                        !(candidate.inSeriesRoot && !candidate.seriesHasSeasonDirs)
                    ) return@filter false
                    token.first == null || originalSeasonNumber == null || token.first == originalSeasonNumber
                } else {
                    originalStem.isNotEmpty() && normalizeFileStem(candidate.name) == originalStem
                }
            }

            if (survivors.isEmpty()) return RelocationOutcome.NotFound(nearestDir)
            if (survivors.size == 1) return RelocationOutcome.Found(survivors[0].path)
            val exact = survivors.filter { it.name == fileName }
            if (exact.size == 1) return RelocationOutcome.Found(exact[0].path)
            if (exact.size > 1) return RelocationOutcome.Ambiguous(parentOf(exact[0].path))
            val extension = extensionOf(fileName)
            val sameExtension = survivors.filter { extensionOf(it.name).equals(extension, ignoreCase = true) }
            if (sameExtension.size == 1) return RelocationOutcome.Found(sameExtension[0].path)
            val best = if (sameExtension.size > 1) sameExtension else survivors
            return RelocationOutcome.Ambiguous(parentOf(best[0].path))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return RelocationOutcome.Aborted(e)
        }
    }
}

private data class Candidate(
    val path: String,
    val name: String,
    val season: Int?,
    /** True for a file listed directly in the series folder rather than in a season subfolder. */
    val inSeriesRoot: Boolean,
    val seriesHasSeasonDirs: Boolean,
)
private data class SeriesDir(val path: String, val rootSeason: Int?)
private data class SeasonDir(val name: String, val number: Int)

/**
 * Counts and caches directory listings so the budget bounds the real calls; a missing directory
 * returns null while every other failure propagates.
 */
private class Lister(
    private val source: (String) -> List<SmbEntry>,
    private val maxCalls: Int,
) {
    private val cache = HashMap<String, List<SmbEntry>>()
    private var calls = 0

    val exhausted: Boolean get() = calls >= maxCalls

    suspend fun entries(dir: String): List<SmbEntry>? {
        cache[dir]?.let { return it }
        if (exhausted) return null
        coroutineContext.ensureActive()
        calls++
        val entries = try {
            source(dir)
        } catch (e: Exception) {
            if (isRemoteNotFound(e)) return null else throw e
        }
        cache[dir] = entries
        return entries
    }
}

private fun parentOf(path: String): String = path.substringBeforeLast('/', "")

private fun join(dir: String, name: String): String = if (dir.isEmpty()) name else "$dir/$name"

private fun extensionOf(name: String): String = name.substringAfterLast('.', "")

private val BRACKET_ID_TAG = Regex("""\[(?:tvdbid|tmdbid|imdbid|anidbid|malid)[-=][^\]]*\]""", RegexOption.IGNORE_CASE)
private val BRACE_ID_TAG = Regex("""\{(?:tvdb|tmdb)-[^}]*\}""", RegexOption.IGNORE_CASE)
private val TRAILING_YEAR = Regex("""\(\s*(?:19|20)\d{2}\s*\)\s*$""")
private val PUNCTUATION = Regex("""[._\-:·~]""")
private val WHITESPACE = Regex("""\s+""")
private val ANY_BRACKET_TAG = Regex("""\[[^\]]*\]""")
private val RESOLUTION_TAG = Regex(
    """\b(?:480p|720p|1080p|2160p|4k|8k|uhd|hevc|x264|x265|h264|h265|av1|10bit|hdr|dv)\b""",
    RegexOption.IGNORE_CASE
)

internal fun normalizeFolderName(name: String): String {
    val stripped = name
        .replace(BRACKET_ID_TAG, " ")
        .replace(BRACE_ID_TAG, " ")
        .replace(TRAILING_YEAR, " ")
    return Normalizer.normalize(stripped, Normalizer.Form.NFKC)
        .replace(PUNCTUATION, " ")
        .replace(WHITESPACE, " ")
        .trim()
        .lowercase(Locale.ROOT)
}

internal fun normalizeFileStem(fileName: String): String {
    val stem = fileName.substringBeforeLast('.', fileName)
    return normalizeFolderName(
        stem.replace(ANY_BRACKET_TAG, " ").replace(RESOLUTION_TAG, " ")
    )
}

private val SEASON_FOLDER = Regex(
    """^(?:(?:season|시즌)\s*(\d{1,3})|s(\d{1,2}))\s*(?:\(\s*\d{4}\s*\))?$""",
    RegexOption.IGNORE_CASE
)
private val SPECIALS_FOLDER = Regex("""^(?:special|specials)\s*(?:\(\s*\d{4}\s*\))?$""", RegexOption.IGNORE_CASE)

internal fun parseSeasonFolder(name: String): Int? {
    val text = name.trim()
    if (SPECIALS_FOLDER.matches(text)) return 0
    val match = SEASON_FOLDER.matchEntire(text) ?: return null
    return match.groupValues[1].ifEmpty { match.groupValues[2] }.toIntOrNull()
}

private val SEASON_EPISODE = Regex("""S(\d{1,2})\s*E(\d{1,3})""", RegexOption.IGNORE_CASE)
private val CROSS_SEASON = Regex("""\b(\d{1,2})x(\d{2,3})\b""", RegexOption.IGNORE_CASE)
private val EPISODE_ONLY = Regex("""\bEP?\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE)
private val KOREAN_EPISODE = Regex("""(\d{1,3})화""")
private val DASH_EPISODE = Regex(""" - (\d{1,3})(?=$|[\s.\[(/])""")
private val WHOLE_NUMBER = Regex("""^\d{1,3}$""")

/** Returns (season, episode); the season stays null when neither the name nor the folder knows it. */
internal fun extractEpisodeToken(fileName: String, folderSeason: Int?): Pair<Int?, Int>? {
    val stem = fileName.substringBeforeLast('.', fileName)
    SEASON_EPISODE.find(stem)?.let { return it.groupValues[1].toInt() to it.groupValues[2].toInt() }
    CROSS_SEASON.find(stem)?.let { return it.groupValues[1].toInt() to it.groupValues[2].toInt() }
    val episodeOnly = EPISODE_ONLY.find(stem) ?: KOREAN_EPISODE.find(stem) ?: DASH_EPISODE.find(stem)
    if (episodeOnly != null) return folderSeason to episodeOnly.groupValues[1].toInt()
    val trimmed = stem.trim()
    if (WHOLE_NUMBER.matches(trimmed)) return folderSeason to trimmed.toInt()
    return null
}

private const val MAX_SERIES_CANDIDATES = 3
