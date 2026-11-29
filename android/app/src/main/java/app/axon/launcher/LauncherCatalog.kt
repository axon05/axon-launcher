package app.axon.launcher

import org.json.JSONObject

/** An app or HDMI input on the home screen. [icon] is the cached artwork path, empty for inputs. */
data class CatalogEntry(val appId: String, val name: String, val kind: String, val icon: String = "") {
    companion object {
        const val KIND_APP = "app"
        const val KIND_INPUT = "input"
    }
}

/** Builds the app and input list. No Android types, so it can be unit tested on the JVM. */
object LauncherCatalog {
    /** TvInputInfo.TYPE_HDMI */
    const val HDMI = 1007
    private const val INPUT_PREFIX = "input."

    /** A launcher activity. [tv] = leanback entry, [system] = preinstalled package. */
    class Activity(val pkg: String, val label: String, val tv: Boolean, val system: Boolean = false)

    /** A TV input from TvInputManager. [parent] is set for HDMI-CEC devices behind a port. */
    class Port(val id: String, val type: Int, val label: String, val parent: String? = null)

    /** An input entry plus the system input id needed to switch to it. */
    class Input(val entry: CatalogEntry, val systemId: String)

    fun isInput(appId: String): Boolean = appId.startsWith(INPUT_PREFIX)

    /**
     * One entry per package, preferring the leanback activity, without our own package. Preinstalled packages
     * that only have a phone launcher entry are services, so they're skipped. Sorted by name.
     */
    fun apps(found: List<Activity>, own: String): List<CatalogEntry> =
        found.filter { it.pkg != own }
            .groupBy { it.pkg }.values
            .map { entries -> entries.firstOrNull { it.tv } ?: entries.first() }
            .filter { it.tv || !it.system }
            .map { CatalogEntry(it.pkg, it.label.trim().ifEmpty { it.pkg }, CatalogEntry.KIND_APP, "/icons/${it.pkg}.png") }
            .sortedBy { it.name.lowercase() }

    /** HDMI ports only (no tuners, no CEC devices), using the user's custom names when set. */
    fun inputs(found: List<Port>, renamed: Map<String, String>): List<Input> =
        found.filter { it.type == HDMI && it.parent == null }
            .distinctBy { inputId(it.id) }
            .map { port ->
                val id = inputId(port.id)
                val name = renamed[id]?.trim()?.ifEmpty { null } ?: port.label.trim().ifEmpty { "HDMI" }
                Input(CatalogEntry(id, name, CatalogEntry.KIND_INPUT), port.id)
            }
            .sortedBy { it.entry.name.lowercase() }

    /** Stable id for a port: "input." + the last path segment of the system id, sanitized. */
    fun inputId(systemId: String): String {
        val tail = systemId.substringAfterLast('/').lowercase()
            .map { c -> if (c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '_') c else '_' }
            .joinToString("")
            .trim('_')
        return INPUT_PREFIX + tail.ifEmpty { "hdmi" }
    }
}

/** Remote buttons mapped to apps or inputs. Applied by the key service. */
object RemoteButtons {
    /** Keys that must keep their normal function. */
    private val KEPT = setOf(
        3, 4,                  // Home, Back
        19, 20, 21, 22, 23,    // D-pad and its centre
        268, 269, 270, 271,    // diagonal D-pad
        66, 160, 111,          // Enter, keypad Enter, Escape
        24, 25, 164, 91,       // volume up and down, mute, microphone mute
        26, 177, 223, 224,     // power, TV power, sleep, wake up
    )

    fun canAssign(keyCode: Int): Boolean = keyCode > 0 && keyCode !in KEPT

    /** Parses keycode -> target from JSON and drops invalid entries. */
    fun fromJson(json: String?): Map<Int, String> =
        if (json.isNullOrBlank()) emptyMap() else runCatching { read(JSONObject(json)) }.getOrDefault(emptyMap())

    fun toJson(buttons: Map<Int, String>): String =
        JSONObject().also { json -> buttons.forEach { (code, target) -> json.put(code.toString(), target) } }.toString()

    internal fun read(json: JSONObject): Map<Int, String> {
        val out = LinkedHashMap<Int, String>()
        for (key in json.keys()) {
            val code = key.toIntOrNull() ?: continue
            val target = json.optString(key).trim()
            if (target.isNotEmpty() && canAssign(code)) out[code] = target
        }
        return out
    }
}

/** Settings passed in via adb: custom input names and remote buttons (null if not set). */
class AdbSettings(val inputNames: Map<String, String>, val buttons: Map<Int, String>?) {
    companion object {
        fun parse(json: String): AdbSettings {
            val root = JSONObject(json)
            val names = root.optJSONObject("inputNames")?.let { n -> n.keys().asSequence().associateWith { n.optString(it) } }.orEmpty()
            return AdbSettings(names, root.optJSONObject("buttons")?.let(RemoteButtons::read))
        }
    }
}
