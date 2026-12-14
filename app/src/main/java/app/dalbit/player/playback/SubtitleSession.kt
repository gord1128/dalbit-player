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
    /** App-wide subtitle language preference; read once per load so a change applies from the next file. */
    private val preferredLanguage: () -> SubtitleLanguagePreference = { SubtitleLanguagePreference.Auto },
) {
    /** Library key, reopen URI and display name of the current media. */
    private var media: Triple<String, Uri, String>? = null
    private var preference = SubtitleLanguagePreference.Auto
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
    /** Secondary subtitle key hidden by the last CC toggle. */
    private var toggledSecondaryKey: String? = null
    /** The remembered secondary was applied (or found impossible) for this media. */
    private var secondaryRestored = false
    /** The preference picked a track for this media (or sidecar batch); never saved as the file's choice. */
    private var preferenceApplied = false

    private val mutableTracks = MutableStateFlow<List<MediaTrack>>(emptyList())
    private val mutableControls = MutableStateFlow(SubtitleControls())
    private val mutableSecondary = MutableStateFlow<Long?>(null)
    val tracks: StateFlow<List<MediaTrack>> = mutableTracks.asStateFlow()
    val controls: StateFlow<SubtitleControls> = mutableControls.asStateFlow()
    /** Track id shown as the secondary subtitle, or null. */
    val secondary: StateFlow<Long?> = mutableSecondary.asStateFlow()

    val rememberedPicked: List<ExternalSubtitle> get() = settings.externalSubtitles

    fun reset(key: String, uri: Uri, displayName: String) {
        media = Triple(key, uri, displayName)
        settings = library?.find(key)?.settings ?: MediaSettings()
        preference = preferredLanguage()
        externals.clear()
        pending = emptyList()
        rememberedPicks.clear()
        bestInitial = null
        initialReady = false
        selectionToApply = settings.subtitle
        userOverrode = false
        toggledOffKey = null
        toggledSecondaryKey = null
        secondaryRestored = false
        preferenceApplied = false
        mutableTracks.value = emptyList()
        mutableControls.value = SubtitleControls()
        mutableSecondary.value = null
    }

    /** Re-reads the track list, e.g. after an audio track change. */
    fun refreshTracks() {
        mutableTracks.value = controller.tracks()
    }

    /** CC button: hides the shown subtitles (primary and secondary), or shows what was hidden last (else the first). */
    fun toggle(): Boolean {
        val subs = mutableTracks.value.filter { it.type == "sub" }
        val secondaryId = shownSecondaryId()
        if (subs.any { it.selected } || secondaryId != null) {
            val key = effectiveKey()
            val secondaryKey = secondaryId?.let { id -> mutableTracks.value.firstOrNull { it.id == id } }?.let(::keyForTrack)
            if (!select(null)) return false
            if (secondaryId != null && !selectSecondary(null)) return false
            toggledOffKey = key
            toggledSecondaryKey = secondaryKey
            return true
        }
        val secondaryTarget = toggledSecondaryKey?.let(::trackForKey)?.takeUnless { it.isBitmapSubtitle() }
        toggledSecondaryKey = null
        val target = when {
            toggledOffKey == "off" -> null
            else -> toggledOffKey?.let(::trackForKey) ?: subs.firstOrNull()
        }
        if (target != null && target.id != secondaryTarget?.id && !select(target.id)) return false
        if (secondaryTarget != null) selectSecondary(secondaryTarget.id)
        return true
    }

    /** Shows [id] as the secondary subtitle above the primary, or clears it with null. */
    fun selectSecondary(id: Long?): Boolean {
        if (id == null) {
            if (shownSecondaryId() == null) return true
            if (!controller.selectSecondarySubtitle(null)) return false
            mutableSecondary.value = null
            settings = settings.copy(secondarySubtitle = "off")
            save()
            mutableTracks.value = controller.tracks()
            return true
        }
        val track = mutableTracks.value.firstOrNull { it.type == "sub" && it.id == id } ?: return false
        // mpv renders only text/ASS subtitles as a secondary; bitmap ones (PGS/VobSub/DVB) would show nothing.
        if (track.isBitmapSubtitle()) return false
        if (mutableTracks.value.any { it.type == "sub" && it.selected && it.id == id }) return false
        if (!controller.selectSecondarySubtitle(id)) return false
        userOverrode = true
        mutableTracks.value = controller.tracks()
        mutableSecondary.value = id
        settings = settings.copy(secondarySubtitle = keyForTrack(track))
        save()
        return true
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
        // With a language preference the batch goes in unselected and the preference picks the track.
        val showBest = settings.subtitle == "auto" && !userOverrode &&
            preference == SubtitleLanguagePreference.Auto
        pending = pending + files.mapIndexed { index, file -> file to (showBest && index == 0) }
        bestInitial = files.firstOrNull()
        initialReady = true
    }

    /** Sidecars found again after a folder grant; fills an empty default or a remembered sidecar choice. */
    fun offerRescan(files: List<SidecarFile>) {
        val known = externals.values.map { it.source }.toSet() + pending.map { it.first.source }
        val fresh = files.filter { it.source !in known }
        val noExternalShown = mutableTracks.value.none { it.type == "sub" && it.selected && it.external }
        val showBest = settings.subtitle == "auto" && !userOverrode && noExternalShown &&
            preference == SubtitleLanguagePreference.Auto
        // A fresh sidecar may outrank the automatic pick: let the preference choose again.
        if (fresh.isNotEmpty()) {
            preferenceApplied = false
            // A late grant with no earlier batch leaves the preference without a pick.
            if (bestInitial == null) bestInitial = fresh.first()
        }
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
        // The secondary is restored only once the primary choice is settled, so it never lands on that track.
        val secondaryPending = key == null && !userOverrode && !secondaryRestored
        val preferencePending = settings.subtitle == "auto" && !userOverrode && !preferenceApplied &&
            initialReady && preference != SubtitleLanguagePreference.Auto
        // A local file's sidecars arrive asynchronously: Off must hide the embedded track on the first
        // playable tick already; applyPreference still finalizes once the batch is in.
        val earlyOff = !initialReady && !userOverrode && !preferenceApplied &&
            preference == SubtitleLanguagePreference.Off && settings.subtitle == "auto"
        if (!becamePlayable && !added && !applyNow && !secondaryPending && !preferencePending &&
            !earlyOff) return !failed
        mutableTracks.value = controller.tracks()
        if (earlyOff) {
            controller.selectTrack("sub", null)
            mutableTracks.value = controller.tracks()
        }
        if (applyNow) {
            if (!userOverrode) applyRemembered(key!!)
            selectionToApply = null
        }
        if (preferencePending) applyPreference()
        if (selectionToApply == null && !userOverrode && !secondaryRestored) {
            secondaryRestored = applySecondary(settings.secondarySubtitle)
        }
        rememberNewPicks()
        applyDelay(effectiveKey())
        return !failed
    }

    fun select(id: Long?): Boolean {
        // The same track cannot be both: it leaves the secondary slot before becoming the primary.
        if (id != null && shownSecondaryId() == id && !selectSecondary(null)) return false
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

    /**
     * The app-wide preference's pick: shown once the batch is in, never stored as the file's choice and
     * never counted as a user choice, so a rescan can still replace it.
     */
    private fun applyPreference() {
        preferenceApplied = true
        val target: Long? = when (val choice = SubtitleSelector.select(mutableTracks.value, preference)) {
            SubtitleChoice.Off -> null
            is SubtitleChoice.Track -> choice.id
            // Same as Auto: show the best sidecar, else leave the file's default selection alone.
            SubtitleChoice.KeepDefault -> bestInitial?.let(::trackFor)?.id ?: return
        }
        if (mutableTracks.value.firstOrNull { it.type == "sub" && it.selected }?.id == target) return
        // One track cannot be both: it leaves the secondary slot before becoming the primary.
        if (target != null && shownSecondaryId() == target) {
            controller.selectSecondarySubtitle(null)
            mutableSecondary.value = null
        }
        if (controller.selectTrack("sub", target)) mutableTracks.value = controller.tracks()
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
                val file = externals.values.firstOrNull { it.source == source }
                if (file == null && preference != SubtitleLanguagePreference.Auto) {
                    // The remembered file is gone: fall back to the language preference, not any sidecar.
                    applyPreference()
                } else {
                    (file ?: bestInitial)?.let(::trackFor)?.let { controller.selectTrack("sub", it.id) }
                }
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

    /** The secondary the engine reports (mpv's main-selection), falling back to the one this session set. */
    private fun shownSecondaryId(): Long? =
        mutableTracks.value.firstOrNull { it.type == "sub" && it.secondary }?.id ?: mutableSecondary.value

    /**
     * Restores a remembered secondary selection once its track exists; true when nothing is left to retry.
     * An external secondary waits for the batch that adds it (its id changes every load).
     */
    private fun applySecondary(key: String): Boolean {
        if (key == "off" || key == "auto") return true
        val track = trackForKey(key)
        // After the first batch is added a missing track will not appear (file gone): stop retrying.
        if (track == null) return initialReady
        if (track.type != "sub" || track.isBitmapSubtitle()) return true
        if (mutableTracks.value.any { it.type == "sub" && it.selected && it.id == track.id }) return true
        // A refused selection is not retried: mpv will refuse it again.
        if (!controller.selectSecondarySubtitle(track.id)) return true
        mutableTracks.value = controller.tracks()
        mutableSecondary.value = track.id
        return true
    }

    private fun effectiveKey(): String {
        val track = mutableTracks.value.firstOrNull { it.type == "sub" && it.selected } ?: return "off"
        return keyForTrack(track)
    }

    /** Selection key of [track]: its remembered source for external files, else its mpv id. */
    private fun keyForTrack(track: MediaTrack): String {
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
                secondarySubtitle = subtitle.secondarySubtitle,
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

/** mpv renders only text/ASS subtitles as a secondary; bitmap codecs would show nothing. */
internal fun MediaTrack.isBitmapSubtitle(): Boolean = when (codec?.lowercase(Locale.US)) {
    "hdmv_pgs_subtitle", "dvd_subtitle", "dvb_subtitle", "xsub" -> true
    else -> false
}
