package app.axon.launcher

import org.json.JSONObject

/**
 * The launcher's settings as JSON, to set up another TV in seconds: home row, hidden apps, home mode, theme,
 * accent colour, sounds, weather, Home and Assistant button, remote buttons and input names (per profile where
 * the launcher stores them per profile). Usage data, search history, the weather location and developer values
 * are never included. No Android types, so it's unit tested.
 */
object Backup {
    const val FORMAT = 1
    private const val APP = "app.axon.launcher"

    /** Settings that are backed up (without a profile prefix). */
    private val KEYS = setOf(
        "themeMode", "accent", "homeMode", "pinnedApps", "hiddenApps", "soundsEnabled", "weatherEnabled",
        KeyRemapService.HOME_KEY, KeyRemapService.ASSIST_KEY, DeviceCatalog.BUTTONS,
    )
    private const val INPUT_NAME = "inputName/"
    private val PROFILE_PREFIX = Regex("^p\\.[0-9a-f]{1,8}\\.")

    /** Whether a stored preference key is part of a backup. */
    fun included(key: String): Boolean {
        val bare = key.replace(PROFILE_PREFIX, "")
        return bare in KEYS || (key.startsWith(INPUT_NAME) && key.length > INPUT_NAME.length)
    }

    /** The backed up part of [prefs] (only text and switch values) as a JSON document. */
    fun export(prefs: Map<String, *>, version: String): String {
        val settings = JSONObject()
        for ((key, value) in prefs.toSortedMap()) {
            if (!included(key)) continue
            when (value) {
                is String, is Boolean -> settings.put(key, value)
            }
        }
        return JSONObject()
            .put("app", APP)
            .put("format", FORMAT)
            .put("version", version)
            .put("settings", settings)
            .toString(2)
    }

    /**
     * The settings to restore from a backup document. Only known keys with text or switch values are taken;
     * anything else is left out. Throws for a document that isn't an Axon Launcher backup.
     */
    fun read(json: String): Map<String, Any> {
        val root = JSONObject(json)
        require(root.optString("app") == APP) { "not an Axon Launcher backup" }
        require(root.optInt("format", 0) in 1..FORMAT) { "unknown backup format" }
        val settings = root.getJSONObject("settings")
        val out = LinkedHashMap<String, Any>()
        for (key in settings.keys()) {
            if (!included(key)) continue
            when (val v = settings.get(key)) {
                is String, is Boolean -> out[key] = v
            }
        }
        return out
    }
}
