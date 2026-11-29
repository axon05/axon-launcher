package app.axon.launcher

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.speech.RecognizerIntent
import android.util.Log

/**
 * Opens Google TV's own screens (settings, profiles, Play Store...) and app searches. Targets are resolved
 * before they're offered, so missing ones just show as unavailable.
 */
class GoogleTv(private val context: Context) {
    private val pm: PackageManager = context.packageManager

    /** Feature id -> intents that open it, best first. */
    private fun intents(feature: String): List<Intent> = when (feature) {
        "profiles" -> listOf(
            Intent(ACTION_PROFILES).setClassName(LAUNCHERX, "$LAUNCHERX.profile.chooser.ProfileChooserActivity"),
            Intent(ACTION_PROFILES).setClassName(LAUNCHERX, "$LAUNCHERX.profile.managedprofile.delegate.ProxyProfileChooserActivity"),
            Intent(ACTION_PROFILES).setPackage(LAUNCHERX),
            Intent("com.amazon.tv.action.LAUNCH_PROFILE_PICKER")
        )
        "gemini" -> listOf(Intent(ACTION_GEMINI).setPackage(LAUNCHERX))
        // Google TV's search tab (from launcherx) and global voice search.
        "googleSearch" -> listOf(Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH), Intent(ACTION_SEARCH_TAB_R).setPackage(KATNISS))
        "assistant" -> listOf(Intent("android.intent.action.VOICE_ASSIST"), Intent(Intent.ACTION_ASSIST))
        "account" -> listOf(Intent(Settings.ACTION_SYNC_SETTINGS), Intent(Settings.ACTION_ADD_ACCOUNT), Intent("com.amazon.tv.action.LAUNCH_PROFILE_PICKER"), Intent(Settings.ACTION_SETTINGS))
        "googleHome" -> listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClassName(LAUNCHERX, "$LAUNCHERX.home.HomeActivity"),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClassName(Fusion.FIRE_LAUNCHER, "${Fusion.FIRE_LAUNCHER}.ui.HomeActivity_vNext")
        )
        "playStore" -> listOfNotNull(pm.getLeanbackLaunchIntentForPackage(PLAY_STORE), pm.getLaunchIntentForPackage(PLAY_STORE))
        "settings" -> listOf(
            Intent(Intent.ACTION_MAIN).setClassName(Fusion.FIRE_LAUNCHER, "${Fusion.FIRE_LAUNCHER}.ui.MainSettingsActivity"),
            Intent(Settings.ACTION_SETTINGS)
        )
        // Screensaver (Google TV or Fire TV).
        "screensaver" -> listOf(Intent(ACTION_SLEEP), Intent("com.amazon.device.settings.action.SCREENSAVERS"), Intent(Settings.ACTION_DREAM_SETTINGS))
        "remotes" -> listOf(Intent(ACTION_REMOTES), Intent(Settings.ACTION_BLUETOOTH_SETTINGS), Intent(Settings.ACTION_SETTINGS))
        else -> emptyList()
    }

    private fun resolve(feature: String): Intent? = intents(feature).firstOrNull { usable(it) }

    private fun usable(intent: Intent): Boolean {
        val flags = if (intent.component != null) 0 else PackageManager.MATCH_DEFAULT_ONLY
        val info = pm.resolveActivity(intent, flags) ?: return false
        return info.activityInfo.packageName !in STUBS
    }

    fun available(feature: String): Boolean = when (feature) {
        "dashboard" -> KeyRemapService.isEnabled(context)
        "voice" -> usable(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH))
        else -> resolve(feature) != null
    }

    /** Opens a Google TV feature. Returns "" on success, otherwise an error for the log. */
    fun open(feature: String): String {
        if (feature == "dashboard") return if (KeyRemapService.openDashboard(context)) "" else "Turn on the Axon Launcher service in Accessibility first."
        val intent = resolve(feature) ?: return "This Google TV feature is not available on this TV."
        if (feature == "googleHome") KeyRemapService.allowGoogleHome(context)
        if (feature == "profiles" || feature == "account") KeyRemapService.allowProfileSwitch(context)
        return start(intent)
    }

    /** Apps to search in: every launchable app except tools (settings, VPNs, this launcher) and Google's search apps. */
    fun searchTargets(): List<SearchTarget> {
        val out = ArrayList<SearchTarget>()
        if (pm.isInstalled(PLAY_STORE)) out += SearchTarget(PLAY_STORE, label(PLAY_STORE))
        val vpns = pm.queryIntentServices(Intent("android.net.VpnService"), 0).map { it.serviceInfo.packageName }.toSet()
        val tvApps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)
            .map { it.activityInfo.packageName }
        val apps = (QUERY_LINKS.keys + tvApps).distinct().filter { pkg ->
            pkg != context.packageName && pkg != PLAY_STORE && pkg !in STUBS && pkg !in NOT_SEARCH && pkg !in vpns &&
                pm.isInstalled(pkg) && (pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null)
        }
        // Apps that accept the term in a link first, the rest by name.
        val (direct, typed) = apps.partition { it in QUERY_LINKS }
        direct.forEach { out += SearchTarget(it, label(it)) }
        typed.map { SearchTarget(it, label(it)) }.sortedBy { it.name.lowercase() }.forEach { out += it }
        return out
    }

    /**
     * Searches [query] in [target]. Uses a search link when the app supports one; otherwise opens the app's
     * search (or start) screen and lets the key service type the term ([SearchTyper]).
     */
    fun search(target: String, query: String): String {
        val q = query.trim().take(MAX_QUERY)
        if (q.isEmpty()) return "Type or say a search term first."
        if (target == GOOGLE) return googleSearchIntent(q)?.let { start(it) } ?: "This search is not available on this TV."
        if (target == PLAY_STORE) {
            return start(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q) + "&c=apps")).setPackage(PLAY_STORE))
        }
        QUERY_LINKS[target]?.let { link ->
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link(q))).setPackage(target)
            if (usable(intent)) return start(intent)
        }
        val searchScreen = SEARCH_SCREENS[target]?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)).setPackage(target) }?.takeIf { usable(it) }
        val screen = searchScreen
            ?: appSearch(target, q)
            ?: (pm.getLeanbackLaunchIntentForPackage(target) ?: pm.getLaunchIntentForPackage(target))
            ?: return "This app can't be opened."
        val error = start(screen)
        if (error.isNotEmpty()) return error
        if (target in OPEN_SEARCH_ONLY) return ""
        if (!KeyRemapService.typeSearch(context, target, q, onSearchScreen = searchScreen != null && target !in PROFILE_FIRST)) Log.w(Axon.TAG, "Search in $target: key service off, term not typed")
        return ""
    }

    /** Opens [url] (title or search page) in [pkg]. Returns "-" if the app doesn't handle the link. */
    fun openLink(pkg: String, url: String): String {
        if (!url.startsWith("https://")) return "-"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)
        return if (usable(intent)) start(intent) else "-"
    }

    /** Google's search results on the TV with the query filled in. */
    private fun googleSearchIntent(q: String): Intent? = listOf(
        // Global search first; the search tab needs a newer Google TV Home.
        Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH).putExtra(SearchManager.QUERY, q),
        Intent(ACTION_SEARCH_TAB_R).setPackage(KATNISS).putExtra(SearchManager.QUERY, q).putExtra("query", q),
        Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q),
        Intent(Intent.ACTION_ASSIST).putExtra(SearchManager.QUERY, q).putExtra(Intent.EXTRA_ASSIST_INPUT_HINT_KEYBOARD, true)
    ).firstOrNull { usable(it) }

    /** The app's ACTION_SEARCH activity by component (many TV apps don't declare the default category). */
    private fun appSearch(pkg: String, q: String): Intent? {
        val info = pm.queryIntentActivities(Intent(Intent.ACTION_SEARCH).setPackage(pkg), 0).firstOrNull { it.activityInfo.exported }?.activityInfo ?: return null
        return Intent(Intent.ACTION_SEARCH).setClassName(info.packageName, info.name).putExtra(SearchManager.QUERY, q).putExtra("query", q)
    }

    private fun label(pkg: String): String = try {
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) { pkg }

    private fun PackageManager.isInstalled(pkg: String) = try { getPackageInfo(pkg, 0); true } catch (e: PackageManager.NameNotFoundException) { false }

    private fun start(intent: Intent): String = runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        ""
    }.getOrElse { Log.w(Axon.TAG, "Could not open ${intent.action}", it); "The TV could not open this screen." }

    data class SearchTarget(val id: String, val name: String)

    companion object {
        const val LAUNCHERX = "com.google.android.apps.tv.launcherx"
        const val PLAY_STORE = "com.android.vending"
        const val GOOGLE = "google"
        const val ACTION_PROFILES = "com.google.android.gms.account.ProfilePickerDelegation"
        const val ACTION_GEMINI = "android.apps.tv.launcherx.GEMINI_CHAT"
        const val KATNISS = "com.google.android.katniss"
        const val ACTION_SLEEP = "com.google.android.pano.action.SLEEP"
        const val ACTION_SEARCH_TAB = "com.google.assistant.SEARCH_TAB_NAVIGATION"
        const val ACTION_SEARCH_TAB_R = "com.google.assistant.SEARCH_TAB_NAVIGATION_R"
        /** Google TV settings: "Remotes & accessories". */
        const val ACTION_REMOTES = "com.android.tv.settings.ACCESSORIES"
        const val MAX_QUERY = 200
        val FEATURES = listOf("profiles", "account", "gemini", "googleSearch", "assistant", "dashboard", "googleHome", "playStore", "settings", "remotes", "screensaver", "voice")
        /** Framework stubs that only show "no app can do this". */
        /** Apps that accept a search term in a link (tested on a Google TV Streamer). */
        private val QUERY_LINKS: Map<String, (String) -> String> = linkedMapOf(
            "com.google.android.youtube.tv" to { q -> "https://www.youtube.com/results?search_query=" + Uri.encode(q) },
            "com.amazon.amazonvideo.livingroom" to { q -> "https://app.primevideo.com/search?phrase=" + Uri.encode(q) },
            "com.disney.disneyplus" to { q -> "https://www.disneyplus.com/search?q=" + Uri.encode(q) },
            "com.spotify.tv.android" to { q -> "https://open.spotify.com/search/" + Uri.encode(q) },
            // Twitch takes everything after "?" as the search term.
            "tv.twitch.android.app" to { q -> "twitch://search?" + Uri.encode(q) },
            "com.google.android.youtube.tvkids" to { q -> "https://www.youtube.com/results?search_query=" + Uri.encode(q) },
        )
        /** Links that open an app's (empty) search screen, so the term can be typed right away. */
        private val SEARCH_SCREENS = mapOf(
            "com.apple.atve.androidtv.appletv" to "https://tv.apple.com/search",
            "de.prosiebensat1digital.seventv" to "https://www.joyn.de/search",
            "tv.arte.plus7" to "arte://search",
            "com.plexapp.android" to "plex://search",
        )
        /**
         * Apps that are only opened, no term handed over:
         * - Apple TV: /search only opens the empty search page, and its keyboard can't be used from outside.
         * - Netflix: no search link, and its UI isn't visible to accessibility.
         * - MagentaTV: no search link, and its search button isn't visible to accessibility.
         */
        private val OPEN_SEARCH_ONLY = setOf("com.apple.atve.androidtv.appletv", "com.netflix.ninja", "de.telekom.magentatv.tv")
        /** Apps that may show a profile picker first; their search button may be pressed after it. */
        private val PROFILE_FIRST = setOf("com.plexapp.android")
        private val STUBS = setOf("com.android.tv.frameworkpackagestubs")
        /** Handle ACTION_SEARCH but aren't content apps. */
        private val NOT_SEARCH = setOf(
            "com.google.android.gms", "com.android.cts.ctsshim", "com.android.cts.priv.ctsshim", "com.android.tv.settings",
            // Google's own apps: YouTube Music opens inside YouTube, Google TV is Google's own search.
            "com.google.android.youtube.tvmusic", "com.google.android.videos", KATNISS, LAUNCHERX,
        )
    }
}
