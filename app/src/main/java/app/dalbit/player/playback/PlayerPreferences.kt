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

    /** Fit for files the user never changed by hand. */
    var defaultFit: VideoFit
        get() = VideoFit.entries.firstOrNull { it.name == preferences.getString("default-fit", null) } ?: VideoFit.Fit
        set(value) = preferences.edit().putString("default-fit", value.name).apply()

    /** False forces FFmpeg software decoding (hwdec=no). */
    var hardwareDecoding: Boolean
        get() = preferences.getBoolean("hardware-decoding", true)
        set(value) = preferences.edit().putBoolean("hardware-decoding", value).apply()

    /** Sends AC-3/E-AC-3/DTS/TrueHD bitstreams to the output device undecoded. */
    var audioPassthrough: Boolean
        get() = preferences.getBoolean("audio-passthrough", false)
        set(value) = preferences.edit().putBoolean("audio-passthrough", value).apply()

    var preferredAudioLanguage: AudioLanguage
        get() = AudioLanguage.entries.firstOrNull { it.name == preferences.getString("audio-language", null) } ?: AudioLanguage.Auto
        set(value) = preferences.edit().putString("audio-language", value.name).apply()

    /** For videos without a subtitle the user picked themselves; also feeds mpv's `slang`. */
    var preferredSubtitleLanguage: SubtitleLanguagePreference
        get() = SubtitleLanguagePreference.entries.firstOrNull { it.name == preferences.getString("subtitle-language", null) }
            ?: SubtitleLanguagePreference.Auto
        set(value) = preferences.edit().putString("subtitle-language", value.name).apply()

    /** mpv sub-scale for text subtitles, 0.5..2.0. */
    var subtitleScale: Double
        get() = preferences.getFloat("subtitle-scale", 1f).toDouble().coerceIn(0.5, 2.0)
        set(value) = preferences.edit().putFloat("subtitle-scale", value.coerceIn(0.5, 2.0).toFloat()).apply()

    var autoPlayNext: Boolean
        get() = preferences.getBoolean("auto-play-next", false)
        set(value) = preferences.edit().putBoolean("auto-play-next", value).apply()

    var debugLog: Boolean
        get() = preferences.getBoolean("debug-log", false)
        set(value) = preferences.edit().putBoolean("debug-log", value).apply()

    var controlBarStyle: ControlBarStyle
        get() = ControlBarStyle.entries.firstOrNull { it.name == preferences.getString("control-bar-style", null) }
            ?: ControlBarStyle.Floating
        set(value) = preferences.edit().putString("control-bar-style", value.name).apply()

    var sidebarCollapsed: Boolean
        get() = preferences.getBoolean("sidebar-collapsed", false)
        set(value) = preferences.edit().putBoolean("sidebar-collapsed", value).apply()

    /** Unknown stored key or direction reads as the key's default. */
    var folderSort: FolderSortSpec
        get() {
            val key = FolderSort.entries.firstOrNull { it.name == preferences.getString("folder-sort-key", null) }
                ?: FolderSort.Name
            val direction = SortDirection.entries
                .firstOrNull { it.name == preferences.getString("folder-sort-dir", null) }
                ?: key.defaultDirection
            return FolderSortSpec(key, direction)
        }
        set(value) {
            preferences.edit()
                .putString("folder-sort-key", value.key.name)
                .putString("folder-sort-dir", value.direction.name)
                .apply()
        }

    /** Unknown stored key or direction reads as the key's default. */
    var recentSort: RecentSortSpec
        get() {
            val key = RecentOrder.entries.firstOrNull { it.name == preferences.getString("recent-sort-key", null) }
                ?: RecentOrder.Recent
            val direction = SortDirection.entries
                .firstOrNull { it.name == preferences.getString("recent-sort-dir", null) }
                ?: key.defaultDirection
            return RecentSortSpec(key, direction)
        }
        set(value) {
            preferences.edit()
                .putString("recent-sort-key", value.key.name)
                .putString("recent-sort-dir", value.direction.name)
                .apply()
        }

    var themeMode: AppThemeMode
        get() = AppThemeMode.entries.firstOrNull { it.name == preferences.getString("theme-mode", null) }
            ?: AppThemeMode.System
        set(value) = preferences.edit().putString("theme-mode", value.name).apply()
}

/** Library/settings theme mode; video playback chrome always stays dark. */
enum class AppThemeMode(val label: String) {
    System("시스템"),
    Dark("다크"),
    Light("라이트"),
}

/** Player bottom control bar geometry: floating centered capsule (IINA) or docked bottom bar (tablet thumb reach). */
enum class ControlBarStyle(val label: String) {
    Floating("플로팅"),
    BottomWide("하단 고정"),
}

/** Preferred audio track language; [mpvValue] is mpv's alang list. */
enum class AudioLanguage(val label: String, val mpvValue: String) {
    Auto("파일 기본", ""),
    Japanese("일본어", "jpn,ja"),
    Korean("한국어", "kor,ko"),
    English("영어", "eng,en"),
}
