package dev.dvnvdx.androidiv.app.data

import android.content.Context

class AppPreferences(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("androidiv.settings", Context.MODE_PRIVATE)

    var gameRoot: String
        get() = prefs.getString(KEY_GAME_ROOT, DEFAULT_GAME_ROOT) ?: DEFAULT_GAME_ROOT
        set(value) = prefs.edit().putString(KEY_GAME_ROOT, value).apply()

    var useModsFolder: Boolean
        get() = prefs.getBoolean(KEY_MODS, true)
        set(value) = prefs.edit().putBoolean(KEY_MODS, value).apply()

    var themeMode: String
        get() = prefs.getString(KEY_THEME, THEME_SYSTEM) ?: THEME_SYSTEM
        set(value) = prefs.edit().putString(KEY_THEME, value).apply()

    var lastArchive: String?
        get() = prefs.getString(KEY_LAST_ARCHIVE, null)
        set(value) = prefs.edit().putString(KEY_LAST_ARCHIVE, value).apply()

    companion object {
        const val DEFAULT_GAME_ROOT = "/storage/emulated/0/GTAV"
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"

        private const val KEY_GAME_ROOT = "game_root"
        private const val KEY_MODS = "use_mods"
        private const val KEY_THEME = "theme"
        private const val KEY_LAST_ARCHIVE = "last_archive"
    }
}
