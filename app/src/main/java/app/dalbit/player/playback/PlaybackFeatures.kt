package app.dalbit.player.playback

import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Playback preferences and history, independent of Activity/Surface ownership. */
class PlaybackFeatures(
    private val controller: PlaybackController,
    private val library: PlaybackLibrary?,
) {
    private val mutableOptions = MutableStateFlow(PlayerOptions())
    private val mutableTracks = MutableStateFlow<List<MediaTrack>>(emptyList())
    private val mutableRecent = MutableStateFlow(library?.recent().orEmpty())
    private val mutableAppSettings = MutableStateFlow(library?.appSettings() ?: AppSettings())
    private val mutableMessage = MutableStateFlow<String?>(null)
    private val mutableResumeHint = MutableStateFlow(false)
    val options = mutableOptions.asStateFlow()
    val tracks = mutableTracks.asStateFlow()
    val recent = mutableRecent.asStateFlow()
    val appSettings = mutableAppSettings.asStateFlow()
    val message = mutableMessage.asStateFlow()
    val resumeHint = mutableResumeHint.asStateFlow()
    var current: RecentMedia? = null
        private set
    var previous: RecentMedia? = null
        private set
    private var restoring = false
    private var lastSave = 0L
    private var lastTracks = 0L
    private var hintExpires = 0L
    private val externalIds = mutableMapOf<Long, String>()

    fun prepare(uri: Uri, name: String, fingerprint: String?, persistent: Boolean, fromStart: Boolean) {
        current?.let { if (it.uri != uri.toString()) previous = it }
        val old = library?.find(uri.toString())
        val changed = old?.fingerprint != null && fingerprint != null && old.fingerprint != fingerprint
        current = if (old != null && !changed) old.copy(name = name, fingerprint = fingerprint ?: old.fingerprint,
            persistentAccess = persistent, updatedAt = System.currentTimeMillis(),
            positionSeconds = if (fromStart || old.completed) 0.0 else old.positionSeconds, completed = false)
        else RecentMedia(uri.toString(), name, fingerprint = fingerprint, persistentAccess = persistent)
        mutableOptions.value = PlayerOptions(fit = current!!.settings.fit,
            volume = mutableOptions.value.volume, brightness = mutableOptions.value.brightness,
            subtitleStyle = styleFor(current!!.settings.subtitle))
        mutableTracks.value = emptyList()
        mutableMessage.value = if (changed) "파일이 변경되어 처음부터 재생합니다" else null
        mutableResumeHint.value = false
        externalIds.clear()
        restoring = true
        lastSave = SystemClock.elapsedRealtime()
    }

    /** Called once native media is loaded, while deliberately paused for restoration. */
    fun restore(): Boolean {
        if (!restoring) return false
        restoring = false
        val record = current ?: return false
        controller.setOption("speed", "1.0")
        controller.setOption("loop-file", "no")
        controller.setOption("volume", mutableOptions.value.volume.toString())
        applyFit(record.settings.fit)
        applyStyle(mutableOptions.value.subtitleStyle)
        // Keep ASS authored layout intact; generic scale/position may not override ASS.
        controller.setOption("sub-ass-override", "no")
        val selectedUri = record.settings.subtitle.takeIf { it.startsWith("uri:") }?.removePrefix("uri:")
        val ordered = record.settings.externalSubtitles.sortedBy { it.uri == selectedUri }
        ordered.forEach { subtitle ->
            controller.setOption("sub-codepage", styleFor("uri:${subtitle.uri}").encoding.mpvValue)
            if (controller.addSubtitle(subtitle.uri)) {
                controller.tracks().firstOrNull { it.type == "sub" && it.selected && it.external }?.let { externalIds[it.id] = subtitle.uri }
            } else mutableMessage.value = "저장된 자막을 열 수 없습니다. 자막을 다시 선택해 주세요"
        }
        when {
            record.settings.subtitle == "off" -> controller.selectTrack("sub", null)
            record.settings.subtitle.startsWith("id:") -> record.settings.subtitle.removePrefix("id:").toLongOrNull()?.let { controller.selectTrack("sub", it) }
        }
        record.settings.audioId?.let { controller.selectTrack("audio", it) }
        applyStyle(mutableOptions.value.subtitleStyle)
        if (record.positionSeconds > 0.0) {
            if (controller.seekTo(record.positionSeconds)) {
                mutableResumeHint.value = true
                hintExpires = SystemClock.elapsedRealtime() + 7000
            } else mutableMessage.value = "이전 재생 위치로 이동하지 못했습니다"
        }
        refreshTracks()
        return true
    }

    fun tick(timeline: PlaybackTimeline, ended: Boolean) {
        if (restoring) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastTracks >= 1000) refreshTracks()
        if (mutableResumeHint.value && now >= hintExpires) mutableResumeHint.value = false
        current = current?.copy(positionSeconds = timeline.positionSeconds,
            durationSeconds = timeline.durationSeconds, completed = ended)
        if (ended || now - lastSave >= 5000) save()
    }

    fun save() {
        if (restoring) return
        current?.let { library?.save(it.copy(updatedAt = System.currentTimeMillis())) }
        lastSave = SystemClock.elapsedRealtime()
        mutableRecent.value = library?.recent().orEmpty()
    }

    fun refreshTracks() {
        mutableTracks.value = controller.tracks()
        lastTracks = SystemClock.elapsedRealtime()
    }

    fun addSubtitle(uri: Uri, name: String): Boolean {
        val record = current ?: return false
        val key = "uri:$uri"
        val style = styleFor(key)
        controller.setOption("sub-codepage", style.encoding.mpvValue)
        if (!controller.addSubtitle(uri.toString())) {
            mutableMessage.value = "자막을 열 수 없습니다. 기존 자막은 유지됩니다"
            return false
        }
        val external = record.settings.externalSubtitles.filterNot { it.uri == uri.toString() } + ExternalSubtitle(uri.toString(), name)
        current = record.copy(settings = record.settings.copy(externalSubtitles = external, subtitle = key))
        mutableOptions.value = mutableOptions.value.copy(subtitleStyle = style)
        applyStyle(style)
        refreshTracks()
        mutableTracks.value.firstOrNull { it.type == "sub" && it.selected && it.external }?.let { externalIds[it.id] = uri.toString() }
        mutableMessage.value = null
        save()
        return true
    }

    fun selectTrack(type: String, id: Long?) {
        if (!controller.selectTrack(type, id)) { mutableMessage.value = "트랙을 변경할 수 없습니다"; return }
        current?.let { record ->
            val settings = if (type == "audio") record.settings.copy(audioId = id) else {
                val key = if (id == null) "off" else externalIds[id]?.let { "uri:$it" } ?: "id:$id"
                val style = styleFor(key)
                mutableOptions.value = mutableOptions.value.copy(subtitleStyle = style)
                applyStyle(style)
                record.settings.copy(subtitle = key)
            }
            current = record.copy(settings = settings)
        }
        mutableMessage.value = null
        refreshTracks(); save()
    }

    fun setSpeed(value: Float) {
        if (!value.isFinite() || value !in 0.5f..2f) return
        if (controller.setOption("speed", value.toString())) mutableOptions.value = mutableOptions.value.copy(speed = value)
        else mutableMessage.value = "재생 속도를 변경할 수 없습니다"
    }
    fun setVolume(value: Float) {
        if (!value.isFinite()) return
        val volume = value.coerceIn(0f, 100f)
        if (controller.setOption("volume", volume.toString())) mutableOptions.value = mutableOptions.value.copy(volume = volume)
    }
    fun setBrightness(value: Float) {
        if (value.isFinite()) mutableOptions.value = mutableOptions.value.copy(brightness = value.coerceIn(0.02f, 1f))
    }
    fun setFit(value: VideoFit) {
        if (applyFit(value)) {
            mutableOptions.value = mutableOptions.value.copy(fit = value)
            current = current?.let { it.copy(settings = it.settings.copy(fit = value)) }; save()
        } else mutableMessage.value = "화면 비율을 변경할 수 없습니다"
    }
    private fun applyFit(value: VideoFit): Boolean {
        val aspect = controller.setOption("keepaspect", if (value == VideoFit.Stretch) "no" else "yes")
        val panscan = controller.setOption("panscan", if (value == VideoFit.Fill) "1" else "0")
        return aspect && panscan
    }
    fun setRepeat(value: Boolean) {
        if (controller.setOption("loop-file", if (value) "inf" else "no")) mutableOptions.value = mutableOptions.value.copy(repeat = value)
    }
    fun setLocked(value: Boolean) { mutableOptions.value = mutableOptions.value.copy(locked = value) }

    fun setSubtitleStyle(value: SubtitleStyle) {
        if (!value.scale.isFinite() || !value.delay.isFinite()) return
        val style = value.copy(scale = value.scale.coerceIn(0.5f, 3f), position = value.position.coerceIn(0, 100), delay = value.delay.coerceIn(-600.0, 600.0))
        val before = mutableOptions.value.subtitleStyle
        if (!applyStyle(style)) { mutableMessage.value = "자막 설정을 적용할 수 없습니다"; return }
        mutableOptions.value = mutableOptions.value.copy(subtitleStyle = style)
        current = current?.let { it.copy(settings = it.settings.copy(subtitleStyles = it.settings.subtitleStyles + (it.settings.subtitle to style))) }
        val selected = current?.settings?.subtitle
        if (before.encoding != style.encoding && selected?.startsWith("uri:") == true) {
            // sub-codepage applies on load. Re-add the selected file; retain old tracks if this fails.
            val uri = selected.removePrefix("uri:")
            if (!controller.addSubtitle(uri)) mutableMessage.value = "인코딩 변경 후 자막을 다시 열지 못했습니다"
            else { refreshTracks(); mutableTracks.value.firstOrNull { it.type == "sub" && it.external && it.selected }?.let { externalIds[it.id] = uri } }
        }
        save()
    }
    private fun styleFor(key: String): SubtitleStyle = current?.settings?.subtitleStyles?.get(key)
        ?: SubtitleStyle(scale = mutableAppSettings.value.subtitleScale, position = mutableAppSettings.value.subtitlePosition)
    private fun applyStyle(style: SubtitleStyle): Boolean {
        val results = listOf(controller.setOption("sub-scale", style.scale.toString()),
            controller.setOption("sub-pos", style.position.toString()), controller.setOption("sub-delay", style.delay.toString()),
            controller.setOption("sub-codepage", style.encoding.mpvValue))
        return results.all { it }
    }
    fun updateAppSettings(value: AppSettings) { mutableAppSettings.value = value; library?.saveAppSettings(value) }
    fun removeRecent(uri: String) { library?.remove(uri); mutableRecent.value = library?.recent().orEmpty() }
    fun clearRecent() { library?.clearHistory(); mutableRecent.value = library?.recent().orEmpty() }
    fun resetSettings(uri: String) {
        library?.resetMediaSettings(uri)
        if (current?.uri == uri) {
            current = current?.copy(settings = MediaSettings())
            setFit(VideoFit.Fit)
            setSubtitleStyle(SubtitleStyle(scale = mutableAppSettings.value.subtitleScale, position = mutableAppSettings.value.subtitlePosition))
            controller.setOption("sid", "auto")
        }
        mutableRecent.value = library?.recent().orEmpty()
    }
    fun dismissMessage() { mutableMessage.value = null }
    fun dismissResumeHint() { mutableResumeHint.value = false }
}
