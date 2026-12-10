package app.dalbit.player.playback

import android.content.Context

/** App-wide picture choices that outlive the process, unlike per-file [MediaSettings]. */
class PlayerPreferences(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("player-preferences", Context.MODE_PRIVATE)

    /** A name no longer in [ShaderPreset] (a dropped shader) reads as [ShaderPreset.None]. */
    var shader: ShaderPreset
        get() = ShaderPreset.entries.firstOrNull { it.name == preferences.getString("shader", null) } ?: ShaderPreset.None
        set(value) = preferences.edit().putString("shader", value.name).apply()

    var deband: Boolean
        get() = preferences.getBoolean("deband", false)
        set(value) = preferences.edit().putBoolean("deband", value).apply()
}
