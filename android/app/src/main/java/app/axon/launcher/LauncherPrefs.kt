package app.axon.launcher

import android.content.Context

/** Accent colour of the interface; each has its own Material 3 colour scheme (ui/AccentSchemes.kt). */
enum class Accent(@androidx.annotation.StringRes val label: Int) {
    CYAN(R.string.accent_cyan),
    VIOLET(R.string.accent_violet),
    GREEN(R.string.accent_green),
    ORANGE(R.string.accent_orange),
    ROSE(R.string.accent_rose),
}

enum class ThemeMode {
    LIGHT,
    DARK,
}

/**
 * Launcher settings in shared preferences. Theme, home mode, pinned apps and usage are stored per Google TV
 * profile, with the old unscoped keys as fallback.
 */
class LauncherPrefs(private val context: Context) {
    private val prefs = context.getSharedPreferences(Axon.PREFS, Context.MODE_PRIVATE)

    var activeProfile: String
        get() = prefs.getString(KEY_ACTIVE_PROFILE, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_ACTIVE_PROFILE, value.lowercase()).apply()
        }

    private fun scoped(key: String): String {
        val acc = activeProfile
        return if (acc.isBlank()) key else "p.${Integer.toHexString(acc.hashCode())}.$key"
    }

    private fun readString(key: String, default: String?): String? {
        val sk = scoped(key)
        return if (prefs.contains(sk)) prefs.getString(sk, default) else prefs.getString(key, default)
    }

    /** Accent colour, per profile. */
    var accent: Accent
        get() = Accent.entries.firstOrNull { it.name == readString(KEY_ACCENT, Accent.CYAN.name) } ?: Accent.CYAN
        set(value) {
            prefs.edit().putString(scoped(KEY_ACCENT), value.name).apply()
        }

    var themeMode: ThemeMode
        get() = if (readString(KEY_THEME, "dark") == "light") ThemeMode.LIGHT else ThemeMode.DARK
        set(value) {
            prefs.edit().putString(scoped(KEY_THEME), if (value == ThemeMode.DARK) "dark" else "light").apply()
        }

    /** Weather next to the clock (location from the IP address). */
    var weatherEnabled: Boolean
        get() = prefs.getBoolean(KEY_WEATHER, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WEATHER, value).apply()
        }

    var soundsEnabled: Boolean
        get() = prefs.getBoolean(KEY_SOUNDS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SOUNDS, value).apply()
        }

    var homeKeyEnabled: Boolean
        get() = prefs.getBoolean(KeyRemapService.HOME_KEY, true)
        set(value) {
            prefs.edit().putBoolean(KeyRemapService.HOME_KEY, value).commit()
            KeyRemapService.reload(context)
        }

    var homeMode: HomeMode
        // Custom layout is the default; an explicit choice is kept.
        get() = if (readString(KEY_HOME_MODE, "classic") == "recent") HomeMode.RECENT else HomeMode.CLASSIC
        set(value) {
            prefs.edit().putString(scoped(KEY_HOME_MODE), if (value == HomeMode.CLASSIC) "classic" else "recent").apply()
        }

    /** The classic home row, in order. */
    var pinned: List<String>
        get() = AppOrder.parseIds(readString(KEY_PINNED, null))
        set(value) {
            prefs.edit().putString(scoped(KEY_PINNED), AppOrder.idsToJson(value)).apply()
        }

    /** Apps the user hid: not on the home row, and at the end of all apps behind "Hidden apps". */
    var hidden: List<String>
        get() = AppOrder.parseIds(readString(KEY_HIDDEN, null))
        set(value) {
            prefs.edit().putString(scoped(KEY_HIDDEN), AppOrder.idsToJson(value)).apply()
        }

    /** True once the classic row was set up, so an emptied row stays empty. */
    val pinnedInitialised: Boolean
        // Same fallback as readString(): a list saved before profiles existed counts as set up.
        get() = prefs.contains(scoped(KEY_PINNED)) || prefs.contains(KEY_PINNED)

    /** Recent searches, newest first, per profile. */
    var searchHistory: List<String>
        get() = AppOrder.parseIds(readString(KEY_SEARCH_HISTORY, null))
        set(value) {
            prefs.edit().putString(scoped(KEY_SEARCH_HISTORY), AppOrder.idsToJson(value)).apply()
        }

    /** Moves [query] to the front of the history (case-insensitive, no duplicates), keeps [MAX_HISTORY]. */
    fun rememberSearch(query: String): List<String> {
        val q = query.trim()
        if (q.length < 2) return searchHistory
        val updated = (listOf(q) + searchHistory.filterNot { it.equals(q, ignoreCase = true) }).take(MAX_HISTORY)
        searchHistory = updated
        return updated
    }

    fun lastUsed(): Map<String, Long> = AppOrder.parseTimestamps(readString(KEY_LAST_USED, null))

    fun recordLaunch(appId: String, nowMs: Long = System.currentTimeMillis()): Map<String, Long> {
        val updated = AppOrder.recordLaunch(lastUsed(), appId, nowMs)
        prefs.edit().putString(scoped(KEY_LAST_USED), AppOrder.toJson(updated)).apply()
        return updated
    }

    fun moveToFront(appId: String): Map<String, Long> = recordLaunch(appId)

    /** Forgets when apps were last opened (developer tools). */
    fun clearUsage() = prefs.edit().putString(scoped(KEY_LAST_USED), "{}").apply()

    companion object {
        private const val KEY_ACTIVE_PROFILE = "activeProfileAccount"
        private const val KEY_THEME = "themeMode"
        private const val KEY_ACCENT = "accent"
        private const val KEY_SOUNDS = "soundsEnabled"
        private const val KEY_LAST_USED = "lastUsed"
        private const val KEY_HOME_MODE = "homeMode"
        private const val KEY_PINNED = "pinnedApps"
        private const val KEY_HIDDEN = "hiddenApps"
        private const val KEY_WEATHER = "weatherEnabled"
        private const val KEY_SEARCH_HISTORY = "searchHistory"
        const val MAX_HISTORY = 10
    }
}
