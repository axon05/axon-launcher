package app.axon.launcher

/**
 * Rules for running on top of Google TV's launcher (launcherx). launcherx stays the system home so accounts,
 * profiles and settings keep working; [KeyRemapService] uses these rules to show Axon instead.
 * No Android types, so it's unit tested.
 */
object Fusion {
    const val KEYCODE_HOME = 3
    const val KEYCODE_SEARCH = 84
    const val KEYCODE_ASSIST = 219
    const val KEYCODE_VOICE_ASSIST = 231

    /** Tracks one Home press. Key repeats don't restart the hold timer or open Home twice. */
    class HomePress {
        private var down = false
        private var held = false
        fun press(repeatCount: Int): Boolean {
            if (repeatCount != 0 || down) return false
            down = true; held = false
            return true
        }
        fun hold(): Boolean {
            if (!down || held) return false
            held = true
            return true
        }
        /** Ends the press. Returns true for a short press (released before [hold] fired). */
        fun release(): Boolean {
            val short = down && !held
            down = false; held = false
            return short
        }
    }

    /** Adds or removes one accessibility service without touching the others. */
    fun serviceList(current: String, component: String, enabled: Boolean): String {
        val entries = current.split(':').filter { it.isNotBlank() && it != component }.distinct()
        return (if (enabled) entries + component else entries).joinToString(":")
    }

    /** What the Assistant/Search key does: Google's Assistant or Axon's search. */
    const val ASSIST_GOOGLE = "google"
    const val ASSIST_AXON = "axon"

    enum class KeyAction { HOME, SEARCH }

    /** Keys the service handles; null means pass the key through. */
    fun keyAction(code: Int, homeKey: Boolean, assistKey: String): KeyAction? = when {
        code == KEYCODE_HOME && homeKey -> KeyAction.HOME
        (code == KEYCODE_ASSIST || code == KEYCODE_VOICE_ASSIST || code == KEYCODE_SEARCH) && assistKey == ASSIST_AXON -> KeyAction.SEARCH
        else -> null
    }

    fun assistKey(value: String?): String = if (value == ASSIST_AXON) ASSIST_AXON else ASSIST_GOOGLE

    /** System home screens (Google TV, Fire TV) that get covered when they show up on their own. */
    const val FIRE_LAUNCHER = "com.amazon.tv.launcher"
    const val FIRE_HOME_STARTER = "com.amazon.firehomestarter"

    private val GOOGLE_HOMES = setOf(
        "com.google.android.apps.tv.launcherx.home.HomeActivity",
        "com.google.android.apps.tv.launcherx.home.VanillaModeHomeActivity"
    )

    private val FIRE_HOMES = setOf(
        "com.amazon.tv.launcher.ui.HomeActivity_vNext",
        "com.amazon.tv.launcher.ui.HomeActivity",
        "com.amazon.firehomestarter.HomeStarterActivity"
    )

    /**
     * True if the window in front is the stock home screen and should be covered.
     * [googleChosen] is true while the user opened the system home on purpose.
     */
    fun coverGoogleHome(packageName: String?, className: String?, homeKey: Boolean, googleChosen: Boolean): Boolean {
        if (!homeKey || googleChosen) return false
        if (packageName == GoogleTv.LAUNCHERX && className in GOOGLE_HOMES) return true
        if (packageName == FIRE_HOME_STARTER) return true
        if (packageName == FIRE_LAUNCHER && (className in FIRE_HOMES || className?.contains("HomeActivity") == true)) return true
        return false
    }

    /** Profile switcher, account picker and sign-in screens. Never covered. */
    fun isProfileScreen(className: String?): Boolean =
        className != null && listOf("profile", "account", "reauth", "picker").any { className.contains(it, ignoreCase = true) }

    /** A deliberate visit to the system home lasts until another app (or Axon) comes to the front. */
    fun keepsGoogleChoice(packageName: String?, selfPackage: String): Boolean =
        packageName == null || packageName == GoogleTv.LAUNCHERX || packageName == FIRE_LAUNCHER ||
            packageName == "com.android.systemui" || packageName == "com.amazon.tv.settings.v2" ||
            (packageName != selfPackage && (packageName.startsWith("com.google.android.apps.tv.launcherx") || packageName.startsWith("com.amazon.tv.launcher")))
}
