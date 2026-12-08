package app.dalbit.player.playback

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Stores metadata only. Removing history or settings never touches media files. */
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
                runCatching { decodeMedia(array.getJSONObject(index)) }.getOrNull()?.let { records[it.uri] = it }
            }
        }
    }

    @Synchronized
    fun recent(): List<RecentMedia> = records.values.filter { it.uri !in hidden }.sortedByDescending { it.updatedAt }.take(100)
    @Synchronized
    fun find(uri: String): RecentMedia? = records[uri]
    @Synchronized
    fun save(media: RecentMedia) {
        records[media.uri] = media
        hidden.remove(media.uri)
        while (records.size > MAX_RECORDS) {
            val oldest = records.values.minByOrNull { it.updatedAt } ?: break
            records.remove(oldest.uri)
            hidden.remove(oldest.uri)
        }
        persist()
    }
    @Synchronized
    fun remove(uri: String) { hidden.add(uri); persist() }
    @Synchronized
    fun clearHistory() { hidden.addAll(records.keys); persist() }
    @Synchronized
    fun resetMediaSettings(uri: String) {
        records[uri]?.let { records[uri] = it.copy(settings = MediaSettings()); persist() }
    }

    @Synchronized
    fun appSettings(): AppSettings {
        val value = runCatching { JSONObject(preferences.getString("app", "{}")) }.getOrElse { JSONObject() }
        return AppSettings(
            subtitleScale = value.optDouble("scale", 1.0).toFloat().coerceIn(0.5f, 3f),
            subtitlePosition = value.optInt("position", 100).coerceIn(0, 100),
            doubleTapSeek = value.optBoolean("doubleTap", true),
            swipeSeek = value.optBoolean("seek", true),
            swipeBrightness = value.optBoolean("brightness", true),
            swipeVolume = value.optBoolean("volume", true),
        )
    }
    @Synchronized
    fun saveAppSettings(value: AppSettings) {
        preferences.edit().putString("app", JSONObject().put("scale", value.subtitleScale)
            .put("position", value.subtitlePosition).put("doubleTap", value.doubleTapSeek)
            .put("seek", value.swipeSeek).put("brightness", value.swipeBrightness)
            .put("volume", value.swipeVolume).toString()).apply()
    }

    private fun persist() {
        val array = JSONArray()
        records.values.forEach { array.put(encodeMedia(it)) }
        preferences.edit().putString("media", array.toString()).putStringSet("hidden-history", hidden.toSet()).apply()
    }
    private fun encodeMedia(value: RecentMedia): JSONObject = JSONObject()
        .put("uri", value.uri).put("name", value.name).put("position", value.positionSeconds)
        .put("duration", value.durationSeconds).put("completed", value.completed).put("updated", value.updatedAt)
        .put("fingerprint", value.fingerprint).put("persistent", value.persistentAccess)
        .put("settings", encodeSettings(value.settings))

    private fun decodeMedia(value: JSONObject): RecentMedia {
        val uri = value.getString("uri")
        require(uri.isNotBlank())
        return RecentMedia(
            uri = uri, name = value.optString("name", "선택한 영상"),
            positionSeconds = value.optDouble("position", 0.0).takeIf { it.isFinite() && it >= 0 } ?: 0.0,
            durationSeconds = value.optDouble("duration").takeIf { it.isFinite() && it > 0 },
            completed = value.optBoolean("completed"), updatedAt = value.optLong("updated"),
            fingerprint = value.optString("fingerprint").takeIf { it.isNotBlank() && it != "null" },
            persistentAccess = value.optBoolean("persistent"),
            settings = decodeSettings(value.optJSONObject("settings") ?: JSONObject()),
        )
    }
    private fun encodeSettings(value: MediaSettings): JSONObject {
        val subtitles = JSONArray()
        value.externalSubtitles.forEach { subtitles.put(JSONObject().put("uri", it.uri).put("name", it.name)) }
        val styles = JSONObject()
        value.subtitleStyles.forEach { (key, style) ->
            styles.put(key, JSONObject().put("scale", style.scale).put("position", style.position)
                .put("delay", style.delay).put("encoding", style.encoding.name))
        }
        return JSONObject().put("fit", value.fit.name).put("audio", value.audioId)
            .put("subtitle", value.subtitle).put("external", subtitles).put("styles", styles)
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
                scale = style.optDouble("scale", 1.0).takeIf { it.isFinite() }?.toFloat()?.coerceIn(0.5f, 3f) ?: 1f,
                position = style.optInt("position", 100).coerceIn(0, 100),
                delay = style.optDouble("delay", 0.0).takeIf { it.isFinite() }?.coerceIn(-600.0, 600.0) ?: 0.0,
                encoding = runCatching { SubtitleEncoding.valueOf(style.optString("encoding")) }.getOrDefault(SubtitleEncoding.Auto),
            )
        } }
        return MediaSettings(
            fit = runCatching { VideoFit.valueOf(value.optString("fit")) }.getOrDefault(VideoFit.Fit),
            audioId = if (value.has("audio") && !value.isNull("audio")) value.optLong("audio") else null,
            subtitle = value.optString("subtitle", "auto").ifBlank { "auto" }, externalSubtitles = subtitles,
            subtitleStyles = styles,
        )
    }
}
