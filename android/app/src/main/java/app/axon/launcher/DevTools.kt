package app.axon.launcher

import android.os.SystemClock
import app.axon.launcher.ui.LauncherState
import app.axon.launcher.ui.NetworkKind
import app.axon.launcher.ui.NowPlaying
import app.axon.launcher.ui.ProfileUi

/**
 * Developer test values laid over the real launcher state. Nothing real is changed: test accounts, media, apps
 * and inputs exist only on screen, and turning a value off shows the real data again. Set over ADB
 * (docs/DEVELOPERS.md) or from the developer menu.
 */
data class DevOverrides(
    /** Test accounts instead of the Google TV profiles. */
    val testProfiles: List<ProfileUi>? = null,
    val activeTestProfile: Int = 0,
    /** Test media in the player. */
    val testMedia: NowPlaying? = null,
    /** Remote battery level 0..100. */
    val remoteBattery: Int? = null,
    val network: NetworkKind? = null,
    /** Fixed clock time, "HH:mm". */
    val clock: String? = null,
    /** Number of test apps added to the app list and the home row. */
    val testApps: Int = 0,
    /** Number of test HDMI inputs. */
    val testInputs: Int = 0,
    /** 8 dp alignment grid over the screen. */
    val grid: Boolean = false,
    /** Frames per second in the corner. */
    val fps: Boolean = false,
    /** The last remote buttons pressed, on screen. */
    val keyOverlay: Boolean = false,
    /** Right-to-left layout without changing the language. */
    val rtl: Boolean = false,
    /** Text size multiplier on top of the system's. */
    val fontScale: Float = 1f,
    /** The movie and show search behaves as if offline. */
    val offlineSearch: Boolean = false,
    /** The movie and show search answers with public domain test titles and drawn posters instead of JustWatch. */
    val testTitles: Boolean = false,
    /** Where the player's progress bar is drawn (see [ProgressSurface]). */
    val progressBar: BarMode = BarMode.OWN_THREAD,
    /** Tints the progress bar's own surface, margin included. */
    val barOutline: Boolean = false,
    /** Taps, holds and swipes on a touch screen. */
    val touch: Boolean = true,
    /** Longest pause between presses on the player that still counts them together (ms). */
    val playerPressGap: Long = PLAYER_PRESS_GAP_MS,
    /** Diagnostic log (see [DevTrace]). */
    val trace: Boolean = false,
    /** The home row's loading indicator is shown (developer menu "Simulate loading"). */
    val loadingTest: Boolean = false,
) {
    val active: Boolean get() = this != DevOverrides()

    fun applyTo(s: LauncherState): LauncherState {
        var out = s
        testProfiles?.takeIf { it.isNotEmpty() }?.let { list ->
            out = out.copy(profiles = list, profile = list[activeTestProfile.coerceIn(0, list.lastIndex)])
        }
        // No app behind it, so the player shows a neutral note instead of an app icon or a cover.
        testMedia?.let { out = out.copy(nowPlaying = it) }
        remoteBattery?.let { level ->
            val others = out.batteries.filter { it.kind != DeviceBattery.Kind.REMOTE }
            out = out.copy(batteries = listOf(DeviceBattery(DeviceBattery.Kind.REMOTE, "Remote", level, charging = false)) + others)
        }
        network?.let { out = out.copy(network = it) }
        if (testApps > 0) {
            val apps = testAppEntries(testApps)
            out = out.copy(allEntries = out.allEntries + apps, homeEntries = (out.homeEntries + apps).take(AppOrder.MAX_HOME_TILES))
        }
        if (testInputs > 0) {
            val inputs = (1..testInputs).map { CatalogEntry("input.test$it", "HDMI $it (test)", CatalogEntry.KIND_INPUT) }
            out = out.copy(inputs = out.inputs + inputs, allEntries = out.allEntries + inputs)
        }
        return out.copy(dev = this)
    }

    /** Where the player's progress bar is drawn. */
    enum class BarMode(val label: String) {
        /** Its own surface, drawn in software on its own thread (the default). */
        OWN_THREAD("own thread"),
        /** Its own surface, drawn with the GPU (shares the launcher's render thread). */
        GPU("own thread, GPU"),
        /** In the launcher, like everything else (redraws the window every frame while playing). */
        LAUNCHER("in the launcher"),
    }

    companion object {
        /** Default for [playerPressGap]: about what earbuds allow between taps. */
        const val PLAYER_PRESS_GAP_MS = 350L
        val PLAYER_PRESS_GAPS = listOf(250L, 350L, 500L, 700L)

        /** Test account names, including a long one for layout checks. */
        val TEST_NAMES = listOf("Alex", "Sam", "Maximilian-Alexander", "Kim", "Jo")

        fun testProfiles(names: List<String> = TEST_NAMES): List<ProfileUi> =
            names.filter { it.isNotBlank() }.map { ProfileUi(name = it.trim(), avatarPath = "", account = TEST_ACCOUNT_PREFIX + it.trim().lowercase()) }

        fun testMedia(title: String = "Lorem Ipsum", artist: String = "Dolor Sit Amet", appId: String = "", playing: Boolean = true) =
            NowPlaying(
                title = title, artist = artist, appId = appId, appName = "Test", playing = playing, cover = "",
                positionMs = 42_000L, durationMs = 215_000L, speed = 1f, readAt = SystemClock.elapsedRealtime(),
            )

        fun testAppEntries(count: Int): List<CatalogEntry> =
            (1..count.coerceIn(0, 200)).map { CatalogEntry("$TEST_APP_PREFIX$it", "Test app $it", CatalogEntry.KIND_APP) }

        const val TEST_ACCOUNT_PREFIX = "test:"
        const val TEST_APP_PREFIX = "test.app."
    }
}

/**
 * Diagnostic log (developer menu "Diagnostic log", adb `--ez trace true`): recompositions, touch gestures and the
 * progress bar's hand-over, under `adb logcat -s AxonTrace`. Off, it costs one check.
 */
object DevTrace {
    const val TAG = "AxonTrace"
    @Volatile @JvmField var enabled = false

    fun log(what: String) {
        if (enabled) android.util.Log.d(TAG, what)
    }
}
