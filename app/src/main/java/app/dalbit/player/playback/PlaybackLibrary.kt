package app.dalbit.player.playback

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Stores metadata only, keyed by [RecentMedia.key]. Removing history never touches media files. */
class PlaybackLibrary(context: Context) {
    private companion object {
        const val MAX_RECORDS = 300
    }
    private val preferences = context.applicationContext.getSharedPreferences("playback-library-v1", Context.MODE_PRIVATE)
    private val records = linkedMapOf<String, RecentMedia>()
    private val hidden = preferences.getStringSet("hidden-history", emptySet()).orEmpty().toMutableSet()

    init {
        runCatching { JSONArray(preferences.getString("media", "[]")) }.getOrNull()?.let { array ->
            for (index in 0 until array.length()) {
                runCatching { decodeMedia(array.getJSONObject(index)) }.getOrNull()?.let { records[it.key] = it }
            }
        }
    }

    @Synchronized
    fun recent(): List<RecentMedia> = records.values.filter { it.key !in hidden }.sortedByDescending { it.updatedAt }.take(100)
    @Synchronized
    fun find(key: String): RecentMedia? = records[key]

    /**
     * Applies [change] to the latest record of [key] (a new one from [uri] and [name] if missing) and marks it
     * recently used. Writers change only their own fields, so several owners never overwrite each other.
     */
    @Synchronized
    fun update(key: String, uri: String, name: String, change: (RecentMedia) -> RecentMedia = { it }) {
        val current = records[key] ?: RecentMedia(key, uri, name)
        save(change(current).copy(key = key, updatedAt = System.currentTimeMillis()))
    }

    @Synchronized
    fun save(media: RecentMedia) {
        records[media.key] = media
        hidden.remove(media.key)
        while (records.size > MAX_RECORDS) {
            val oldest = records.values.minByOrNull { it.updatedAt } ?: break
            records.remove(oldest.key)
            hidden.remove(oldest.key)
        }
        persist()
    }

    /**
     * Moves the history entry of [oldKey] to [newKey] after the file was renamed (new URI and name).
     * Progress, settings and thumbnail follow; an existing [newKey] entry with progress is kept as is.
     */
    @Synchronized
    fun migrateKey(
        oldKey: String,
        newKey: String,
        newUri: String,
        newName: String,
        thumbnailPath: String? = null,
    ) {
        val old = records.remove(oldKey) ?: return
        hidden.remove(oldKey)
        hidden.remove(newKey)
        val existing = records[newKey]
        records[newKey] = if (existing != null && (existing.positionSeconds > 0 || existing.completed)) {
            existing.copy(thumbnailPath = existing.thumbnailPath ?: thumbnailPath ?: old.thumbnailPath)
        } else {
            old.copy(
                key = newKey,
                uri = newUri,
                name = newName,
                updatedAt = System.currentTimeMillis(),
                thumbnailPath = thumbnailPath ?: old.thumbnailPath,
            )
        }
        while (records.size > MAX_RECORDS) {
            val oldest = records.values.minByOrNull { it.updatedAt } ?: break
            records.remove(oldest.key)
            hidden.remove(oldest.key)
        }
        persist()
    }

    /** Hides [key] from [recent]; its settings stay until the next opening shows it again. */
    @Synchronized
    fun remove(key: String) { hidden.add(key); persist() }

    /** Restores a previously hidden [key] back into [recent] (for undo). */
    @Synchronized
    fun restore(key: String) { if (hidden.remove(key)) persist() }

    /**
     * Records a captured thumbnail for an existing entry without touching its order or visibility,
     * so a capture finishing late never reorders the list or revives a removed entry.
     */
    @Synchronized
    fun setThumbnail(key: String, path: String): Boolean {
        val current = records[key] ?: return false
        records[key] = current.copy(thumbnailPath = path)
        persist()
        return true
    }

    /** Forgets every thumbnail path (the files were deleted) without reordering the list. */
    @Synchronized
    fun clearThumbnails() {
        records.replaceAll { _, media -> media.copy(thumbnailPath = null) }
        persist()
    }

    private fun persist() {
        val array = JSONArray()
        records.values.forEach { array.put(encodeMedia(it)) }
        preferences.edit().putString("media", array.toString()).putStringSet("hidden-history", hidden.toSet()).apply()
    }
    private fun encodeMedia(value: RecentMedia): JSONObject = JSONObject()
        .put("key", value.key).put("uri", value.uri).put("name", value.name).put("position", value.positionSeconds)
        .put("duration", value.durationSeconds).put("completed", value.completed).put("updated", value.updatedAt)
        .put("persistent", value.persistentAccess)
        .put("thumb", value.thumbnailPath)
        .put("settings", encodeSettings(value.settings))

    private fun decodeMedia(value: JSONObject): RecentMedia {
        val uri = value.getString("uri")
        require(uri.isNotBlank())
        return RecentMedia(
            key = value.optString("key").ifBlank { uri }, uri = uri, name = value.optString("name", "선택한 영상"),
            positionSeconds = value.optDouble("position", 0.0).takeIf { it.isFinite() && it >= 0 } ?: 0.0,
            durationSeconds = value.optDouble("duration").takeIf { it.isFinite() && it > 0 },
            completed = value.optBoolean("completed"), updatedAt = value.optLong("updated"),
            persistentAccess = value.optBoolean("persistent"),
            thumbnailPath = value.optString("thumb").takeIf { it.isNotBlank() },
            settings = decodeSettings(value.optJSONObject("settings") ?: JSONObject()),
        )
    }
    private fun encodeSettings(value: MediaSettings): JSONObject {
        val subtitles = JSONArray()
        value.externalSubtitles.forEach { subtitles.put(JSONObject().put("uri", it.uri).put("name", it.name)) }
        val styles = JSONObject()
        value.subtitleStyles.forEach { (key, style) ->
            styles.put(key, JSONObject().put("delay", style.delay).put("encoding", style.encoding.name))
        }
        return JSONObject()
            .put("subtitle", value.subtitle).put("secondarySubtitle", value.secondarySubtitle)
            .put("external", subtitles).put("styles", styles)
            // Absent means "follow the app-wide default"; only an explicit choice is stored, under a key
            // the old builds never wrote so an explicit "Fit" survives.
            .apply { value.fit?.let { put("fitChoice", it.name) } }
    }
    /** fitChoice is explicit; the legacy "fit" key always held a value, where "Fit" was just the old default. */
    private fun decodeFit(value: JSONObject): VideoFit? {
        if (value.has("fitChoice")) return runCatching { VideoFit.valueOf(value.optString("fitChoice")) }.getOrNull()
        return runCatching { VideoFit.valueOf(value.optString("fit")) }.getOrNull()?.takeIf { it != VideoFit.Fit }
    }

    private fun decodeSettings(value: JSONObject): MediaSettings {
        val external = value.optJSONArray("external") ?: JSONArray()
        val subtitles = (0 until external.length()).mapNotNull { index ->
            external.optJSONObject(index)?.let { entry ->
                entry.optString("uri").takeIf { it.isNotBlank() }?.let { ExternalSubtitle(it, entry.optString("name", "자막")) }
            }
        }
        val styles = mutableMapOf<String, SubtitleStyle>()
        val data = value.optJSONObject("styles") ?: JSONObject()
        data.keys().forEach { key -> data.optJSONObject(key)?.let { style ->
            styles[key] = SubtitleStyle(
                delay = style.optDouble("delay", 0.0).takeIf { it.isFinite() }?.coerceIn(-600.0, 600.0) ?: 0.0,
                encoding = runCatching { SubtitleEncoding.valueOf(style.optString("encoding")) }.getOrDefault(SubtitleEncoding.Auto),
            )
        } }
        return MediaSettings(
            fit = decodeFit(value),
            subtitle = value.optString("subtitle", "auto").ifBlank { "auto" },
            secondarySubtitle = value.optString("secondarySubtitle", "off").ifBlank { "off" },
            externalSubtitles = subtitles,
            subtitleStyles = styles,
        )
    }
}
