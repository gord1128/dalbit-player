package app.dalbit.player.playback

import android.net.Uri
import app.dalbit.player.subtitles.SidecarFile
import app.dalbit.player.subtitles.SubtitleNormalizer
import java.nio.charset.Charset
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Inspector state for the selected subtitle. */
data class SubtitleControls(
    val delaySeconds: Double = 0.0,
    val encoding: SubtitleEncoding = SubtitleEncoding.Auto,
    val delayEnabled: Boolean = false,
    val encodingEnabled: Boolean = false,
)

/**
 * External subtitles, per-video subtitle memory (PlaybackLibrary), delay and encoding of one media.
 * Main thread only. Selection keys: "auto", "off", "id:<embedded id>", "uri:<source>".
 */
internal class SubtitleSession(
    private val controller: PlaybackController,
    private val library: PlaybackLibrary?,
) {
    /** Library key, reopen URI and display name of the current media. */
    private var media: Triple<String, Uri, String>? = null
    private var settings = MediaSettings()
    /** Loaded external subtitles by cache path (mpv's external-filename). */
    private val externals = mutableMapOf<String, SidecarFile>()
    private var pending = emptyList<Pair<SidecarFile, Boolean>>()
    private val rememberedPicks = mutableSetOf<String>()
    private var bestInitial: SidecarFile? = null
    private var initialReady = false
    private var selectionToApply: String? = null
    /** Set once the user chose a track or file; later automatic results must not change it. */
    private var userOverrode = false
    /** Selection key shown before the last CC toggle turned subtitles off. */
    private var toggledOffKey: String? = null

    private val mutableTracks = MutableStateFlow<List<MediaTrack>>(emptyList())
    private val mutableControls = MutableStateFlow(SubtitleControls())
    val tracks: StateFlow<List<MediaTrack>> = mutableTracks.asStateFlow()
    val controls: StateFlow<SubtitleControls> = mutableControls.asStateFlow()

    val rememberedPicked: List<ExternalSubtitle> get() = settings.externalSubtitles

    fun reset(key: String, uri: Uri, displayName: String) {
        media = Triple(key, uri, displayName)
        settings = library?.find(key)?.settings ?: MediaSettings()
        externals.clear()
        pending = emptyList()
        rememberedPicks.clear()
        bestInitial = null
        initialReady = false
        selectionToApply = settings.subtitle
        userOverrode = false
        toggledOffKey = null
        mutableTracks.value = emptyList()
        mutableControls.value = SubtitleControls()
    }

    /** Re-reads the track list, e.g. after an audio track change. */
    fun refreshTracks() {
        mutableTracks.value = controller.tracks()
    }

    /** CC button: hides the shown subtitle, or shows the one hidden last (else the first). False if impossible. */
    fun toggle(): Boolean {
        val subs = mutableTracks.value.filter { it.type == "sub" }
        if (subs.any { it.selected }) {
            val key = effectiveKey()
            if (!select(null)) return false
            toggledOffKey = key
            return true
        }
        val target = toggledOffKey?.let(::trackForKey) ?: subs.firstOrNull() ?: return false
        return select(target.id)
    }

    /** Immutable charset lookup for IO workers; [settings] itself is main-thread only. */
    fun charsetSnapshot(): (String) -> Charset? {
        val encodings = settings.subtitleStyles.mapValues { it.value.encoding }
        return { source -> encodings["uri:$source"]?.charset() }
    }

    fun charsetFor(source: String): Charset? = settings.subtitleStyles["uri:$source"]?.encoding?.charset()

    /** First automatic batch (sidecars plus remembered picked files); may be empty. */
    fun offerInitial(files: List<SidecarFile>) {
        // Only a never-customized video shows the best sidecar right away; a remembered choice is applied afterwards.
        val showBest = settings.subtitle == "auto" && !userOverrode
        pending = pending + files.mapIndexed { index, file -> file to (showBest && index == 0) }
        bestInitial = files.firstOrNull()
        initialReady = true
    }

    /** Sidecars found again after a folder grant; fills an empty default or a remembered sidecar choice. */
    fun offerRescan(files: List<SidecarFile>) {
        val known = externals.values.map { it.source }.toSet() + pending.map { it.first.source }
        val fresh = files.filter { it.source !in known }
        val noExternalShown = mutableTracks.value.none { it.type == "sub" && it.selected && it.external }
        val showBest = settings.subtitle == "auto" && !userOverrode && noExternalShown
        pending = pending + fresh.mapIndexed { index, file ->
            // A remembered sidecar that was unreachable before the grant is shown now.
            val remembered = !userOverrode && settings.subtitle == "uri:${file.source}"
            file to (remembered || (showBest && index == 0))
        }
    }

    /** A file the user picked: shown now and remembered for this video. */
    fun offerPicked(file: SidecarFile, playable: Boolean): Boolean {
        userOverrode = true
        val track = externals.values.firstOrNull { it.source == file.source }?.let(::trackFor)
        if (track != null && playable) return select(track.id)
        rememberedPicks += file.source
        pending = pending.filterNot { it.first.source == file.source } + (file to true)
        return true
    }

    /** Applies queued subtitles and the remembered selection; call whenever media is playable. */
    fun onPlayable(becamePlayable: Boolean): Boolean {
        var failed = false
        val added = pending.isNotEmpty()
        pending.forEach { (file, select) ->
            if (controller.addSubtitle(file.file.absolutePath, select)) externals[file.file.absolutePath] = file
            else failed = true
        }
        pending = emptyList()
        val key = selectionToApply
        // "off" and embedded choices do not depend on the external batch (added unselected), so they
        // apply at once and avoid a flash; external choices wait for the batch.
        val applyNow = key != null && (initialReady || key == "off" || key.startsWith("id:"))
        if (!becamePlayable && !added && !applyNow) return !failed
        mutableTracks.value = controller.tracks()
        if (applyNow) {
            if (!userOverrode) applyRemembered(key!!)
            selectionToApply = null
        }
        rememberNewPicks()
        applyDelay(effectiveKey())
        return !failed
    }

    fun select(id: Long?): Boolean {
        if (!controller.selectTrack("sub", id)) return false
        userOverrode = true
        mutableTracks.value = controller.tracks()
        val key = effectiveKey()
        settings = settings.copy(subtitle = key)
        save()
        applyDelay(key)
        return true
    }

    fun setDelay(seconds: Double): Boolean {
        val key = effectiveKey()
        if (key == "off" || !seconds.isFinite()) return false
        val delay = seconds.coerceIn(-600.0, 600.0).let { if (it == 0.0) 0.0 else it }
        if (!controller.setOption("sub-delay", formatDelay(delay))) return false
        storeStyle(key) { it.copy(delay = delay) }
        publishControls(key)
        return true
    }

    /** The selected external subtitle that can be re-decoded, or null. */
    fun reencodeTarget(): SidecarFile? {
        val track = mutableTracks.value.firstOrNull { it.type == "sub" && it.selected && it.external } ?: return null
        return externals[track.externalFilename]?.takeIf { it.readUri != null }
    }

    /** After [file]'s cache was rewritten with [encoding]: reload it in mpv and remember the choice. */
    fun onReencoded(file: SidecarFile, encoding: SubtitleEncoding): Boolean {
        // Re-query by cache path: the user may have switched tracks while the file was rewritten.
        val track = trackFor(file)
        val reloaded = track != null && controller.reloadSubtitle(track.id)
        // sub-reload replaces the track (new id, still selected); a failed reload may have removed it.
        mutableTracks.value = controller.tracks()
        if (!reloaded) {
            // If mpv dropped the track, forget it so the same file can be added again.
            if (trackFor(file) == null) externals.remove(file.file.absolutePath)
            publishControls(effectiveKey())
            return false
        }
        storeStyle("uri:${file.source}") { it.copy(encoding = encoding) }
        publishControls(effectiveKey())
        return true
    }

    private fun applyRemembered(key: String) {
        when {
            key == "auto" -> Unit
            key == "off" -> controller.selectTrack("sub", null)
            key.startsWith("id:") -> key.removePrefix("id:").toLongOrNull()?.let { id ->
                if (mutableTracks.value.any { it.type == "sub" && it.id == id }) controller.selectTrack("sub", id)
            }
            key.startsWith("uri:") -> {
                val source = key.removePrefix("uri:")
                val file = externals.values.firstOrNull { it.source == source } ?: bestInitial
                file?.let(::trackFor)?.let { controller.selectTrack("sub", it.id) }
            }
        }
        mutableTracks.value = controller.tracks()
    }

    private fun rememberNewPicks() {
        if (rememberedPicks.isEmpty()) return
        val loaded = externals.values.filter { it.source in rememberedPicks }
        if (loaded.isEmpty()) return
        val picked = settings.externalSubtitles.filterNot { old -> loaded.any { it.source == old.uri } } +
            loaded.map { ExternalSubtitle(it.source, it.file.name) }
        rememberedPicks.removeAll(loaded.map { it.source }.toSet())
        settings = settings.copy(externalSubtitles = picked, subtitle = effectiveKey())
        save()
    }

    private fun trackFor(file: SidecarFile): MediaTrack? =
        mutableTracks.value.firstOrNull { it.type == "sub" && it.externalFilename == file.file.absolutePath }

    private fun effectiveKey(): String {
        val track = mutableTracks.value.firstOrNull { it.type == "sub" && it.selected } ?: return "off"
        val source = if (track.external) externals[track.externalFilename]?.source else null
        return if (source != null) "uri:$source" else "id:${track.id}"
    }

    private fun applyDelay(key: String) {
        val delay = if (key == "off") 0.0 else settings.subtitleStyles[key]?.delay ?: 0.0
        controller.setOption("sub-delay", formatDelay(delay))
        publishControls(key)
    }

    private fun publishControls(key: String) {
        val style = settings.subtitleStyles[key] ?: SubtitleStyle()
        mutableControls.value = SubtitleControls(
            delaySeconds = if (key == "off") 0.0 else style.delay,
            encoding = style.encoding,
            delayEnabled = key != "off",
            encodingEnabled = reencodeTarget() != null,
        )
    }

    private fun storeStyle(key: String, change: (SubtitleStyle) -> SubtitleStyle) {
        val style = change(settings.subtitleStyles[key] ?: SubtitleStyle())
        settings = settings.copy(subtitleStyles = settings.subtitleStyles + (key to style))
        save()
    }

    private fun trackForKey(key: String): MediaTrack? = when {
        key.startsWith("id:") -> key.removePrefix("id:").toLongOrNull()?.let { id ->
            mutableTracks.value.firstOrNull { it.type == "sub" && it.id == id }
        }
        key.startsWith("uri:") -> externals.values.firstOrNull { it.source == key.removePrefix("uri:") }?.let(::trackFor)
        else -> null
    }

    /** Stores only the subtitle fields; other owners keep theirs in the same record. */
    private fun save() {
        val (key, uri, name) = media ?: return
        val library = library ?: return
        val subtitle = settings
        library.update(key, uri.toString(), name) { record ->
            record.copy(settings = record.settings.copy(
                subtitle = subtitle.subtitle,
                externalSubtitles = subtitle.externalSubtitles,
                subtitleStyles = subtitle.subtitleStyles,
            ))
        }
    }

    private fun formatDelay(seconds: Double): String =
        String.format(Locale.US, "%.2f", if (seconds == 0.0) 0.0 else seconds)
}

internal fun SubtitleEncoding.charset(): Charset? = when (this) {
    SubtitleEncoding.Auto -> null
    SubtitleEncoding.Utf8 -> Charsets.UTF_8
    SubtitleEncoding.Korean -> SubtitleNormalizer.CP949
}
