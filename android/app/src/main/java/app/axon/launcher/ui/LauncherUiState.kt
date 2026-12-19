package app.axon.launcher.ui

import app.axon.launcher.R
import app.axon.launcher.AllAppsSort
import app.axon.launcher.CatalogEntry
import app.axon.launcher.ThemeMode

/** Round system buttons below the app row, in display order. */
enum class SystemAction(val featureId: String, @androidx.annotation.StringRes val label: Int) {
    SEARCH("googleSearch", R.string.sys_search),
    PLAY_STORE("playStore", R.string.google_play),
    INPUTS("inputs", R.string.sys_inputs),
    PROFILES("profiles", R.string.sys_profiles),
    REMOTES("remotes", R.string.sys_accessories),
    SETTINGS("settings", R.string.sys_settings),
    SCREENSAVER("screensaver", R.string.sys_screensaver),
}

/** What's playing right now (an app or a cast), for the player at the top. */
data class NowPlaying(
    val title: String,
    val artist: String,
    val appId: String,
    val appName: String,
    val playing: Boolean,
    /** Cover image in the icon cache ("/icons/..."), or "" if there is none. */
    val cover: String,
    val positionMs: Long,
    val durationMs: Long,
    val speed: Float,
    /** SystemClock.elapsedRealtime() when [positionMs] was read. */
    val readAt: Long,
) {
    /** Played via Google Cast (the Streamer's built-in receiver). */
    val cast: Boolean get() = appId == "com.google.android.apps.mediashell"
}

/** State of a manual update check. */
enum class UpdateCheck { IDLE, CHECKING, FAILED }

/** Network type shown in the top right. */
enum class NetworkKind { NONE, WIFI, ETHERNET }

enum class Screen {
    HOME,
    ALL_APPS,
}

sealed interface Overlay {
    data object None : Overlay
    data class Options(val entry: CatalogEntry) : Overlay
    data class RenameInput(val entry: CatalogEntry) : Overlay
    data object Inputs : Overlay
    data object Settings : Overlay
    /** Enter or remove the TMDB key (from the settings). */
    data object TmdbKey : Overlay
    /** The launcher's own search screen. */
    data object Search : Overlay
    /** Profile switcher backed by the TV's system accounts. */
    data object ProfileSwitcher : Overlay
    /** Prompt to enable the Home button service (Android has no system dialog for accessibility). */
    data object HomeButtonPrompt : Overlay
    /** Asks for notification access, which the player needs to see other apps' media sessions. */
    data object MediaAccessPrompt : Overlay
    /** Offers a newer release once per version. */
    data object UpdatePrompt : Overlay
    /** Developer menu. */
    data object Developer : Overlay
    /** Version, credits and licenses. */
    data object About : Overlay
}

data class ProfileUi(
    val name: String = "",
    val avatarPath: String = "",
    val account: String = "",
)

data class LauncherState(
    val allEntries: List<CatalogEntry> = emptyList(),
    val homeEntries: List<CatalogEntry> = emptyList(),
    val inputs: List<CatalogEntry> = emptyList(),
    val lastUsed: Map<String, Long> = emptyMap(),
    val runningAppId: String? = null,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accent: app.axon.launcher.Accent = app.axon.launcher.Accent.CYAN,
    val soundsEnabled: Boolean = true,
    /** Weather next to the clock: on/off, and the current weather (null until known, or offline). */
    val weatherEnabled: Boolean = true,
    val weather: app.axon.launcher.WeatherNow? = null,
    val homeKeyEnabled: Boolean = true,
    val serviceEnabled: Boolean = false,
    val profile: ProfileUi = ProfileUi(),
    val profiles: List<ProfileUi> = emptyList(),
    /** Demo mode: the clock is fixed at 16:20 (in the TV's time format). */
    val demo: Boolean = false,
    /** A newer release on GitHub, or null. */
    val update: app.axon.launcher.UpdateInfo? = null,
    /** True while an update is downloading. */
    val updating: Boolean = false,
    /** Download progress of the update, 0..1. */
    val updateProgress: Float = 0f,
    /** Result of the last update check started from the settings. */
    val updateCheck: UpdateCheck = UpdateCheck.IDLE,
    /** Whether a TMDB key is stored (movies and shows in the search). */
    val tmdbKeySet: Boolean = false,
    val network: NetworkKind = NetworkKind.NONE,
    val systemActions: List<SystemAction> = emptyList(),
    val screen: Screen = Screen.HOME,
    val allAppsSort: AllAppsSort = AllAppsSort.RECENT,
    val overlay: Overlay = Overlay.None,
    /** Shown briefly while switching profiles. */
    val switchingProfile: ProfileUi? = null,
    val homeResetSignal: Int = 0,
    /** False while another app is in front, so memory only needed on screen can be freed. */
    val visible: Boolean = true,
    /** By last use, or the user's own order. */
    val homeMode: app.axon.launcher.HomeMode = app.axon.launcher.HomeMode.CLASSIC,
    /** Apps in the classic home row (only used in [HomeMode.CLASSIC]). */
    val pinned: List<String> = emptyList(),
    /** Apps the user hid (see LauncherPrefs.hidden). */
    val hidden: List<String> = emptyList(),
    /** What's playing on the TV, or null. */
    val nowPlaying: NowPlaying? = null,
    /** Classic edit mode: the app currently being moved, or null. */
    val movingAppId: String? = null,
    /** Apps with their own search, loaded when the search opens. */
    val searchTargets: List<app.axon.launcher.GoogleTv.SearchTarget> = emptyList(),
    /** Recent searches, newest first. */
    val searchHistory: List<String> = emptyList(),
    /** Latest speech recognizer result and a counter that increases with each new one. */
    val spokenQuery: String = "",
    val spokenSeq: Int = 0,
    /** Accessories with a battery level (remote, gamepads, headphones), for the footer. */
    val batteries: List<app.axon.launcher.DeviceBattery> = emptyList(),
    /** Developer test values currently laid over this state. */
    val dev: app.axon.launcher.DevOverrides = app.axon.launcher.DevOverrides(),
    /** Developer menu unlocked. */
    val developer: Boolean = false,
    /** Last remote buttons, newest last (developer key overlay). */
    val keyLog: List<String> = emptyList(),
    /** Label -> value rows for the developer menu. */
    val devInfo: List<Pair<String, String>> = emptyList(),
    /** Network debugging: "http://<address>:<port> · PIN <pin>" while it runs, else null. */
    val netDebug: String? = null,
)
