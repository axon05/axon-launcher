package app.axon.launcher

import android.Manifest
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.pm.PackageManager
import android.os.Build
import android.view.KeyEvent
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import app.axon.launcher.ui.LauncherApp
import app.axon.launcher.ui.LauncherState
import app.axon.launcher.ui.NetworkKind
import app.axon.launcher.ui.NowPlaying
import app.axon.launcher.ui.Overlay
import app.axon.launcher.ui.UpdateCheck
import app.axon.launcher.ui.ProfileUi
import app.axon.launcher.ui.Screen
import app.axon.launcher.ui.SystemAction
import app.axon.launcher.ui.TvFrame
import app.axon.launcher.ui.isTv
import java.util.concurrent.Executors

/**
 * The home screen activity. Google's launcher stays installed for profiles, accounts and settings;
 * [KeyRemapService] brings this activity to the front on Home.
 */
class HomeActivity : ComponentActivity() {
    private lateinit var catalog: DeviceCatalog
    private lateinit var appArt: AppArt
    private lateinit var googleTv: GoogleTv
    private lateinit var prefs: LauncherPrefs
    private lateinit var profileSlice: ProfileSlice
    private lateinit var sounds: UiSounds
    private lateinit var batteries: DeviceBatteries

    private val mainHandler = Handler(Looper.getMainLooper())
    private val nowPlayingListener: () -> Unit = { refreshNowPlaying() }
    /** False on a devkit (a phone): the launcher then runs in a 16:9 frame and leaves the phone's home screen alone. */
    private val tv by lazy { isTv(this) }
    private val contentSearch by lazy { ContentSearch(this) }
    private val updater by lazy { Updater(this) }
    private val weather by lazy { Weather(this) }
    private val weatherTick = Runnable { refreshWeather() }
    private val updateTick: Runnable = object : Runnable {
        override fun run() {
            checkForUpdate(Updater.CHECK_EVERY_MS)
            mainHandler.postDelayed(this, Updater.CHECK_EVERY_MS)
        }
    }
    /** Waiting for the user to allow installing apps; the update continues when the launcher shows again. */
    private var installAfterPermission = false
    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "launcher-io").apply { isDaemon = true }
    }
    private val clearSwitchRunnable = Runnable { state = state.copy(switchingProfile = null) }

    private var state by mutableStateOf(LauncherState())
    /**
     * Demo mode for screenshots (adb `--ez demo true`, persists until `false`): profiles show as "Axon" without
     * a picture, the clock shows 16:20 and popular apps come first.
     */
    private var demo by mutableStateOf(false)

    // ---- Permissions: requested one at a time, rejections are remembered ----
    private enum class Step { HOME_ROLE, BLUETOOTH, HOME_BUTTON, MEDIA }
    private val permissionPrefs by lazy { getSharedPreferences("permissions", MODE_PRIVATE) }
    private var flowRunning = false
    private var flowManual = false
    /** Steps already requested in the current manual round (Settings > Permissions). */
    private val askedThisRound = HashSet<Step>()
    private var resumed = false

    /** System "default home app" dialog. */
    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) decline(Step.HOME_ROLE)
        flowRunning = false
        continuePermissionFlow()
    }

    /** System "Nearby devices" dialog (battery levels of Bluetooth accessories). */
    /** Mic in the search: speech recognition only returns text, the search runs here. */
    private val voiceRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) state = state.copy(spokenQuery = text, spokenSeq = state.spokenSeq + 1)
    }

    private fun listen() {
        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault().toLanguageTag())
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_prompt))
        if (runCatching { voiceRequest.launch(intent) }.isFailure) showToast("Voice input is not available on this TV.")
    }

    private val bluetoothRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { batteries.stop(); if (resumed) batteries.start() } else decline(Step.BLUETOOTH)
        flowRunning = false
        continuePermissionFlow()
    }
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val packagesReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            intent.data?.schemeSpecificPart?.let { pkg ->
                appArt.invalidate(pkg)
                contentSearch.packagesChanged()
                if (intent.action == Intent.ACTION_PACKAGE_REMOVED && state.runningAppId == pkg) {
                    state = state.copy(runningAppId = null)
                }
            }
            reloadCatalogAsync()
        }
    }

    private val profileSwitchedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            profileSlice.refreshSoon()
            resetToHome()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KeyRemapService.ensureBound(this)

        catalog = DeviceCatalog(this)
        appArt = AppArt(this)
        googleTv = GoogleTv(this)
        prefs = LauncherPrefs(this)
        profileSlice = ProfileSlice(this)
        sounds = UiSounds(this, prefs.soundsEnabled)
        batteries = DeviceBatteries(this) { list -> mainHandler.post { state = state.copy(batteries = list) } }
        applyWindowBackground(prefs.themeMode)

        state = LauncherState(
            tmdbKeySet = contentSearch.key.isNotEmpty(),
            lastUsed = prefs.lastUsed(),
            themeMode = prefs.themeMode,
            accent = prefs.accent,
            homeMode = prefs.homeMode,
            pinned = prefs.pinned,
            hidden = prefs.hidden,
            soundsEnabled = prefs.soundsEnabled,
            weatherEnabled = prefs.weatherEnabled,
            homeKeyEnabled = prefs.homeKeyEnabled,
            serviceEnabled = KeyRemapService.isEnabled(this),
            network = currentNetwork(),
        )

        profileSlice.watch { profile ->
            mainHandler.post {
                val list = profile.accounts.map { ProfileUi(name = it.name, avatarPath = it.avatar, account = it.account) }
                val active = ProfileUi(name = profile.name, avatarPath = profile.avatar, account = profile.account)
                val hadProfile = state.profile.account.isNotBlank()
                val profileChanged = profile.account.isNotBlank() && !profile.account.equals(prefs.activeProfile, ignoreCase = true)
                if (profileChanged) {
                    prefs.activeProfile = profile.account
                    applyProfilePrefs(active, list, resetHome = hadProfile)
                    if (hadProfile) showProfileSwitchTransition(active)
                } else {
                    state = state.copy(profile = active, profiles = list)
                }
            }
        }

        registerReceivers()
        registerNetworkCallback()
        takeIntent(intent)
        reloadCatalogAsync()
        // Network debugging stays on across restarts while the developer menu is unlocked (with a new PIN).
        if (developer && getSharedPreferences(Axon.PREFS, MODE_PRIVATE).getBoolean(NET_DEBUG, false)) startDebugServer()

        if (!tv) hideSystemBars()
        // In a FocusDeferringLayout: see there why focus handed back by Android waits one frame.
        val compose = androidx.compose.ui.platform.ComposeView(this)
        compose.setContent {
            val dev = devOverrides
            androidx.compose.runtime.SideEffect { applyDevSideEffects() }
            val host = progressHost.current(dev.progressBar)
            androidx.compose.runtime.CompositionLocalProvider(
                app.axon.launcher.ui.LocalProgressHost provides host,
                app.axon.launcher.ui.LocalTouch provides dev.touch,
            ) { TvFrame(tv) { LauncherApp(
                state = present(state),
                appArt = appArt,
                sounds = sounds,
                onLaunchEntry = ::launchEntry,
                onOpenOptions = { entry -> state = state.copy(overlay = Overlay.Options(entry)) },
                onCloseOverlay = { state = state.copy(overlay = Overlay.None) },
                onCloseApp = ::closeApp,
                onAppInfo = { entry ->
                    state = state.copy(overlay = Overlay.None)
                    showIfError(catalog.openAppInfo(entry.appId))
                },
                onMoveToFront = ::moveToFront,
                onUninstall = { entry ->
                    state = state.copy(overlay = Overlay.None)
                    showIfError(catalog.uninstall(entry.appId))
                },
                onStartRenameInput = { entry -> state = state.copy(overlay = Overlay.RenameInput(entry)) },
                onToggleHidden = ::toggleHidden,
                onSaveInputName = ::saveInputName,
                onOpenTmdbKey = { state = state.copy(overlay = Overlay.TmdbKey) },
                onSaveTmdbKey = { k, fromSettings -> saveTmdbKey(k); if (fromSettings) state = state.copy(overlay = Overlay.Settings) },
                onOpenAllApps = { state = state.copy(screen = Screen.ALL_APPS, overlay = Overlay.None) },
                onBackToHome = { state = state.copy(screen = Screen.HOME, overlay = Overlay.None) },
                onToggleAllAppsSort = {
                    val next = if (state.allAppsSort == AllAppsSort.RECENT) AllAppsSort.NAME else AllAppsSort.RECENT
                    state = state.copy(allAppsSort = next)
                },
                onSystemAction = ::handleSystemAction,
                onOpenProfiles = ::openProfileSwitcher,
                onSelectProfile = ::selectProfile,
                onOpenGoogleProfiles = {
                    state = state.copy(overlay = Overlay.None)
                    showIfError(googleTv.open("profiles"))
                },
                onManageAccounts = {
                    state = state.copy(overlay = Overlay.None)
                    showIfError(googleTv.open("account"))
                },
                // Keep the search open behind the app so Back returns to the results.
                onSearch = { target, q -> showIfError(googleTv.search(target, q)) },
                contentSearch = contentSearch,
                onOpenOffer = ::openOffer,
                onRememberSearch = { q -> state = state.copy(searchHistory = prefs.rememberSearch(q)) },
                onClearSearchHistory = {
                    prefs.searchHistory = emptyList()
                    state = state.copy(searchHistory = emptyList())
                },
                onVoiceSearch = ::listen,
                onOpenTvSettings = {
                    state = state.copy(overlay = Overlay.None)
                    showIfError(googleTv.open("settings"))
                },
                onToggleTheme = {
                    val next = if (state.themeMode == ThemeMode.LIGHT) ThemeMode.DARK else ThemeMode.LIGHT
                    prefs.themeMode = next
                    applyWindowBackground(next)
                    state = state.copy(themeMode = next)
                },
                onToggleWeather = {
                    val next = !state.weatherEnabled
                    prefs.weatherEnabled = next
                    state = state.copy(weatherEnabled = next, weather = if (next) state.weather else null)
                    refreshWeather()
                },
                onToggleSounds = {
                    val next = !state.soundsEnabled
                    prefs.soundsEnabled = next
                    sounds.enabled = next
                    state = state.copy(soundsEnabled = next)
                },
                onToggleHomeKey = {
                    val next = !state.homeKeyEnabled
                    prefs.homeKeyEnabled = next
                    state = state.copy(homeKeyEnabled = next)
                },
                onOpenAccessibility = {
                    state = state.copy(overlay = Overlay.None)
                    showIfError(catalog.openAccessibilitySettings())
                },
                onAnswerHomeButton = ::answerHomeButton,
                onAnswerMediaAccess = ::answerMediaAccess,
                onMediaAction = ::mediaAction,
                onToggleHomeMode = ::toggleHomeMode,
                onAddToHome = ::addToHome,
                onRemoveFromHome = ::removeFromHome,
                onStartMoving = ::startMoving,
                onMoveBy = ::moveBy,
                onFinishMoving = ::finishMoving,
                onCheckPermissions = ::recheckPermissions,
                onInstallUpdate = ::installUpdate,
                onPostponeUpdate = ::postponeUpdate,
                onCheckUpdate = ::checkUpdateNow,
                onOpenUpdate = ::openUpdateScreen,
                onDeveloperAction = ::developerAction,
                onOpenPreviousLauncher = {
                    state = state.copy(overlay = Overlay.None)
                    showIfError(catalog.openPreviousLauncher())
                },
            ) } }
        }
        setContentView(FocusDeferringLayout(this).apply { addView(compose) })
    }

    /** The player's progress bar on its own surface above the launcher (see [ProgressSurface]). */
    private val progressSurface: ProgressSurface? get() = progressHost.surface
    private val frameRect = android.graphics.Rect()
    private val progressHost = ProgressHosts()

    /**
     * One [app.axon.launcher.ui.ProgressHost] per drawing mode: switching the mode in the developer menu gives the
     * bar a new host with its own surface (a surface drawn in software can't be drawn with the GPU later).
     */
    private inner class ProgressHosts {
        private var mode: DevOverrides.BarMode? = null
        private var host: Host? = null
        val surface: ProgressSurface? get() = host?.surface

        fun current(next: DevOverrides.BarMode): app.axon.launcher.ui.ProgressHost? {
            val want = if (!ProgressSurface.SUPPORTED) DevOverrides.BarMode.LAUNCHER else next
            if (want != mode) {
                // The old surface goes with the next frame; the bar is drawn in the launcher until the new one has it.
                host?.release()
                mode = want
                host = if (want == DevOverrides.BarMode.LAUNCHER) null else Host(hardware = want == DevOverrides.BarMode.GPU)
            }
            return host
        }
    }

    private inner class Host(private val hardware: Boolean) : app.axon.launcher.ui.ProgressHost {
        var surface: ProgressSurface? = null
            private set
        private var released = false

        private fun surface(): ProgressSurface? {
            if (released) return null
            surface?.let { return it }
            val content = findViewById<android.widget.FrameLayout>(android.R.id.content) ?: return null
            return ProgressSurface(this@HomeActivity).also {
                it.hardware = hardware
                it.outline = devOverrides.barOutline
                surface = it
                // Placed by its left margin: pinned to the left, or a right-to-left layout would put it at the right edge.
                content.addView(it, android.widget.FrameLayout.LayoutParams(0, 0, android.view.Gravity.TOP or android.view.Gravity.LEFT))
            }
        }

        fun release() {
            released = true
            surface?.let { s -> s.detach(); s.post { (s.parent as? android.view.ViewGroup)?.removeView(s) } }
            surface = null
        }

        override fun place(bounds: android.graphics.RectF) {
            val s = surface() ?: return
            val content = s.parent as android.view.View
            val origin = IntArray(2).also { content.getLocationInWindow(it) }
            s.frameFor(bounds, origin[0], origin[1], frameRect)
            val lp = s.layoutParams as android.widget.FrameLayout.LayoutParams
            if (lp.width != frameRect.width() || lp.height != frameRect.height() || lp.leftMargin != frameRect.left || lp.topMargin != frameRect.top) {
                lp.width = frameRect.width(); lp.height = frameRect.height(); lp.leftMargin = frameRect.left; lp.topMargin = frameRect.top
                s.layoutParams = lp
            }
        }

        override fun update(track: ProgressTrack) { surface()?.update(track) }
        override fun attach(onShown: () -> Unit) { surface()?.attach(onShown) }
        override fun detach() { surface?.detach() }
    }

    // ---- Network debugging (developer menu, see DebugServer) ----

    private var debugServer: DebugServer? = null
    private var netDebugLabel by mutableStateOf<String?>(null)
    /** Developer tools: result of the last TMDB key check, shown in the status card. */
    private var tmdbCheck by mutableStateOf<String?>(null)
    /** Total time of the last frames (ns), for /api/frames. Filled only while network debugging runs. */
    private val frameTimes = ArrayDeque<Pair<Long, Long>>()
    private var frameListener: android.view.Window.OnFrameMetricsAvailableListener? = null
    private val debugThread by lazy { android.os.HandlerThread("axon-debug-copy").apply { start() } }

    private fun startDebugServer() {
        if (debugServer != null) return
        val server = DebugServer(debugHost)
        debugServer = server
        server.start()
        getSharedPreferences(Axon.PREFS, MODE_PRIVATE).edit().putBoolean(NET_DEBUG, true).apply()
        netDebugLabel = "http://${localAddress() ?: "<TV address>"}:${server.port} · PIN ${server.pin}"
        frameListener = android.view.Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            val total = metrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION)
            synchronized(frameTimes) {
                frameTimes.addLast(System.currentTimeMillis() to total)
                while (frameTimes.size > 1200) frameTimes.removeFirst()
            }
        }.also { window.addOnFrameMetricsAvailableListener(it, android.os.Handler(debugThread.looper)) }
    }

    private fun stopDebugServer() {
        getSharedPreferences(Axon.PREFS, MODE_PRIVATE).edit().putBoolean(NET_DEBUG, false).apply()
        val server = debugServer ?: return
        debugServer = null
        server.stop()
        netDebugLabel = null
        frameListener?.let { runCatching { window.removeOnFrameMetricsAvailableListener(it) } }
        frameListener = null
        synchronized(frameTimes) { frameTimes.clear() }
    }

    /** The TV's IPv4 address in the local network. */
    private fun localAddress(): String? {
        val cm = getSystemService(android.net.ConnectivityManager::class.java) ?: return null
        val props = cm.getLinkProperties(cm.activeNetwork) ?: return null
        return props.linkAddresses.map { it.address }.firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }?.hostAddress
    }

    /** Runs [block] on the main thread and waits for its result (at most [timeoutMs]). */
    private fun <T> onMain(timeoutMs: Long = 3000, block: () -> T): T? {
        val latch = java.util.concurrent.CountDownLatch(1)
        var result: T? = null
        mainHandler.post { try { result = block() } finally { latch.countDown() } }
        latch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        return result
    }

    private val debugHost = object : DebugServer.Host {
        override fun status(): String = onMain {
            val s = present(state)
            org.json.JSONObject().apply {
                put("version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                put("screen", s.screen.name)
                put("overlay", s.overlay.toString().substringBefore("("))
                put("player", s.nowPlaying?.let { org.json.JSONObject().put("title", it.title).put("app", it.appName).put("playing", it.playing) })
                put("homeApps", s.homeEntries.size)
                put("developer", org.json.JSONObject().apply { devInfo().forEach { (k, v) -> put(k, v) } })
                put("devValues", devOverrides.toString())
            }.toString()
        } ?: "{}"

        // Same as a key from the remote: through Activity.dispatchKeyEvent (public Android API, see above).
        @android.annotation.SuppressLint("RestrictedApi")
        override fun key(code: Int, hold: Boolean): Boolean {
            val down = android.os.SystemClock.uptimeMillis()
            fun send(action: Int, repeat: Int, flags: Int = 0) = onMain {
                dispatchKeyEvent(KeyEvent(down, android.os.SystemClock.uptimeMillis(), action, code, repeat, 0, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags or KeyEvent.FLAG_FROM_SYSTEM, android.view.InputDevice.SOURCE_DPAD))
            }
            send(KeyEvent.ACTION_DOWN, 0)
            if (hold) {
                // Like a held remote button: repeats, flagged as a long press, for about 0.7 s.
                for (r in 1..7) {
                    Thread.sleep(100)
                    send(KeyEvent.ACTION_DOWN, r, if (r == 1) KeyEvent.FLAG_LONG_PRESS else 0)
                }
            }
            send(KeyEvent.ACTION_UP, 0)
            return true
        }

        override fun dev(entry: String): Boolean = onMain {
            if (entry in DEV_MENU) { developerAction(entry); true } else false
        } ?: false

        override fun open(screen: String): Boolean = onMain {
            developerExtras(Intent().putExtra("open", screen)); true
        } ?: false

        override fun screenshot(): ByteArray? {
            val view = window.decorView
            val w = view.width
            val h = view.height
            if (w <= 0 || h <= 0) return null
            val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val latch = java.util.concurrent.CountDownLatch(1)
            var ok = false
            onMain {
                android.view.PixelCopy.request(window, bitmap, { result ->
                    ok = result == android.view.PixelCopy.SUCCESS
                    latch.countDown()
                }, android.os.Handler(debugThread.looper))
            }
            latch.await(3, java.util.concurrent.TimeUnit.SECONDS)
            if (!ok) return null
            // The progress bar has its own surface, which the window copy doesn't contain: copy it and draw it in.
            val bar = onMain { progressSurface?.takeIf { it.shown && it.width > 0 && it.height > 0 } }
            if (bar != null) {
                val pos = IntArray(2)
                onMain { bar.getLocationInWindow(pos) }
                val part = android.graphics.Bitmap.createBitmap(bar.width, bar.height, android.graphics.Bitmap.Config.ARGB_8888)
                val barLatch = java.util.concurrent.CountDownLatch(1)
                var barOk = false
                android.view.PixelCopy.request(bar, part, { r -> barOk = r == android.view.PixelCopy.SUCCESS; barLatch.countDown() }, android.os.Handler(debugThread.looper))
                barLatch.await(2, java.util.concurrent.TimeUnit.SECONDS)
                if (barOk) android.graphics.Canvas(bitmap).drawBitmap(part, pos[0].toFloat(), pos[1].toFloat(), null)
                part.recycle()
            }
            return java.io.ByteArrayOutputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it); it.toByteArray() }
                .also { bitmap.recycle() }
        }

        override fun frames(): String {
            val now = System.currentTimeMillis()
            val last = synchronized(frameTimes) { frameTimes.filter { now - it.first <= 10_000 }.map { it.second / 1e6 } }
            val sorted = last.sorted()
            fun pct(p: Double) = if (sorted.isEmpty()) 0.0 else sorted[((sorted.size - 1) * p).toInt()]
            return org.json.JSONObject().apply {
                put("framesLast10s", last.size)
                put("medianMs", "%.1f".format(java.util.Locale.ROOT, pct(0.5)))
                put("p90Ms", "%.1f".format(java.util.Locale.ROOT, pct(0.9)))
                put("maxMs", "%.1f".format(java.util.Locale.ROOT, sorted.lastOrNull() ?: 0.0))
                put("over16_7ms", last.count { it > 16.7 })
            }.toString()
        }

        override fun crashes(): String = CrashLog.dump(CrashLog.dir(this@HomeActivity))

        override fun log(lines: Int): String = try {
            val p = ProcessBuilder("logcat", "-d", "-v", "time", "-t", lines.toString(), "--pid", android.os.Process.myPid().toString())
                .redirectErrorStream(true).start()
            p.inputStream.bufferedReader().readText()
        } catch (e: Exception) {
            "log not available: ${e.message}"
        }
    }

    /** Devkit (a phone): the TV frame fills the screen without status and navigation bars; a swipe shows them. */
    private fun hideSystemBars() {
        val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeIntent(intent)
        if (intent.getBooleanExtra(OPEN_SEARCH, false)) {
            openSearch()
        } else {
            resetToHome()
        }
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    private fun declined(step: Step) = permissionPrefs.getBoolean(step.name, false)
    private fun decline(step: Step) = permissionPrefs.edit().putBoolean(step.name, true).apply()

    /** Whether [step] still needs to be granted. */
    private fun missing(step: Step): Boolean = when (step) {
        // A devkit (a phone) keeps its own home screen and Home button: only a TV asks for them.
        Step.HOME_ROLE -> tv && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && runCatching {
            val rm = getSystemService(RoleManager::class.java)
            rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)
        }.getOrDefault(false)
        Step.BLUETOOTH -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        // Check the setting, not whether the service is bound: it restarts briefly after an update and that
        // shouldn't trigger the prompt.
        Step.HOME_BUTTON -> tv && !KeyRemapService.isEnabled(this) && !android.provider.Settings.Secure.getString(
            contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty().contains("$packageName/")
        // The player on every device: only where Android has a page to grant it (otherwise ADB, see DEVELOPERS.md).
        Step.MEDIA -> !androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName) &&
            catalog.mediaAccessIntent() != null
    }

    /** Shows the next missing permission request; each result calls this again. */
    private fun continuePermissionFlow() {
        if (flowRunning || !resumed || state.overlay != Overlay.None) return
        val step = Step.entries.firstOrNull { missing(it) && if (flowManual) it !in askedThisRound else !declined(it) }
        if (step == null) { flowManual = false; askedThisRound.clear(); return }
        flowRunning = true
        if (flowManual) askedThisRound += step
        when (step) {
            // The home role exists from Android 10 on; Android 9 has no prompt for it.
            Step.HOME_ROLE -> {
                val asked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && runCatching {
                    roleRequest.launch(getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME))
                }.isSuccess
                if (!asked) { decline(Step.HOME_ROLE); flowRunning = false; continuePermissionFlow() }
            }
            Step.BLUETOOTH -> bluetoothRequest.launch(Manifest.permission.BLUETOOTH_CONNECT)
            Step.HOME_BUTTON -> state = state.copy(overlay = Overlay.HomeButtonPrompt)
            Step.MEDIA -> state = state.copy(overlay = Overlay.MediaAccessPrompt)
        }
    }

    /** Home button dialog answered; [open] opens the accessibility settings. */
    private fun answerHomeButton(open: Boolean) {
        decline(Step.HOME_BUTTON) // asked once; Settings > Permissions asks again
        flowRunning = false
        state = state.copy(overlay = Overlay.None)
        if (open) showIfError(catalog.openAccessibilitySettings()) else continuePermissionFlow()
    }

    /** Notification access dialog answered; [open] opens Android's page for it. */
    private fun answerMediaAccess(open: Boolean) {
        decline(Step.MEDIA) // asked once; Settings > Permissions asks again
        flowRunning = false
        state = state.copy(overlay = Overlay.None)
        if (open) showIfError(catalog.openMediaAccessSettings()) else continuePermissionFlow()
    }

    /** Settings > Permissions: ask again for everything still missing, including rejected ones. */
    private fun recheckPermissions() {
        Step.entries.forEach { permissionPrefs.edit().remove(it.name).apply() }
        flowManual = true
        askedThisRound.clear()
        flowRunning = false
        state = state.copy(overlay = Overlay.None)
        mainHandler.postDelayed({ continuePermissionFlow() }, 300L)
    }

    override fun onStart() {
        super.onStart()
        state = state.copy(visible = true)
        batteries.start()
        MediaBridge.attach(this, nowPlayingListener)
        refreshNowPlaying()
    }

    /** Another app is in front: release the all apps screen (rebuilt when the launcher comes back). */
    override fun onStop() {
        state = state.copy(visible = false)
        mainHandler.removeCallbacks(weatherTick)
        mainHandler.removeCallbacks(updateTick)
        batteries.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        // Every start and every return to the launcher asks GitHub (at most once a minute), then every five minutes.
        checkForUpdate(Updater.ON_RETURN_MS)
        mainHandler.removeCallbacks(updateTick)
        mainHandler.postDelayed(updateTick, Updater.CHECK_EVERY_MS)
        if (installAfterPermission && updater.canInstall()) { installAfterPermission = false; installUpdate() }
        // Ask for missing permissions once the home screen is visible (rejections are remembered).
        mainHandler.postDelayed({ continuePermissionFlow() }, 900L)
        KeyRemapService.ensureBound(this)
        MediaBridge.ensureListener(this)
        profileSlice.refreshAsync()
        MediaBridge.refreshSessions()
        refreshWeather()
        refreshNowPlaying()
        state = state.copy(
            serviceEnabled = KeyRemapService.isEnabled(this),
            homeKeyEnabled = prefs.homeKeyEnabled,
            network = currentNetwork(),
        )
        reloadCatalogAsync()
    }

    /** Low memory: release tile artwork (reloaded from the disk cache when needed). */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        appArt.trim(level)
        contentSearch.trim(level)
    }

    override fun onDestroy() {
        stopDebugServer()
        mainHandler.removeCallbacksAndMessages(null)
        profileSlice.close()
        MediaBridge.detach(nowPlayingListener)
        batteries.release()
        sounds.release()
        try { unregisterReceiver(packagesReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(configReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(profileSwitchedReceiver) } catch (_: Exception) {}
        networkCallback?.let { cb ->
            try {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(cb)
            } catch (_: Exception) {}
        }
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    /** Window background matches the theme so nothing flashes on start, return or transitions. */
    private fun applyWindowBackground(mode: ThemeMode) {
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(app.axon.launcher.ui.windowBackground(mode)))
    }

    private fun resetToHome() {
        state = state.copy(
            screen = Screen.HOME,
            overlay = Overlay.None,
            // Home also ends moving a tile (like Back): the selection goes back to the first tile.
            movingAppId = null,
            homeResetSignal = state.homeResetSignal + 1,
        )
    }

    private fun reloadCatalogAsync() {
        ioExecutor.execute {
            val entries = catalog.entries()
            val lastUsed = prefs.lastUsed()
            val inputs = entries.filter { it.kind == "input" }
            val homeEntries = homeRow(entries, lastUsed)
            val actions = SystemAction.entries.filter { action ->
                when (action) {
                    SystemAction.INPUTS -> inputs.isNotEmpty()
                    // Our own search, works without any Google search screen.
                    SystemAction.SEARCH -> true
                    else -> googleTv.available(action.featureId)
                }
            }
            mainHandler.post {
                state = state.copy(
                    allEntries = entries,
                    homeEntries = homeEntries,
                    pinned = prefs.pinned,
                    hidden = prefs.hidden,
                    inputs = inputs,
                    lastUsed = lastUsed,
                    systemActions = actions,
                )
            }
            // Prepare the first tiles' artwork now so scrolling never waits.
            homeEntries.forEach { if (it.kind == "app") runCatching { appArt.load(it.appId) } }
        }
    }

    private fun launchEntry(entry: CatalogEntry) {
        state = state.copy(overlay = Overlay.None)
        val err = catalog.launch(entry.appId)
        if (err.isNotEmpty()) {
            showToast(err)
            return
        }
        val updated = prefs.recordLaunch(entry.appId)
        state = state.copy(
            lastUsed = updated,
            homeEntries = homeRow(state.allEntries, updated),
            runningAppId = if (entry.kind == "app") entry.appId else state.runningAppId,
        )
    }

    private fun closeApp(entry: CatalogEntry) {
        state = state.copy(overlay = Overlay.None)
        val err = catalog.close(entry.appId)
        if (err.isNotEmpty()) {
            showToast(err)
        } else {
            if (state.runningAppId == entry.appId) {
                state = state.copy(runningAppId = null)
            }
            showToast("${entry.name} geschlossen")
        }
    }

    /** Reads the active media session (off the main thread, covers are saved there) and updates the player. */
    private fun refreshNowPlaying() {
        if (!state.visible) return
        ioExecutor.execute {
            val np = runCatching { parseNowPlaying(MediaBridge.nowPlayingJson(this)) }.getOrNull()
            mainHandler.post {
                val shown = np?.let(::hideWhenIdle)
                // Apps report state several times per second; only update on visible changes to avoid redraws.
                if (!samePlayback(state.nowPlaying, shown)) state = state.copy(nowPlaying = shown)
            }
        }
    }

    private var pausedKey = ""
    private var pausedSince = 0L
    private val idleRecheck = Runnable { refreshNowPlaying() }

    /** Same title, app, cover and play state, and position within ±1.5 s of the expected one. */
    private fun samePlayback(old: NowPlaying?, new: NowPlaying?): Boolean {
        if (old == null || new == null) return old == new
        if (old.copy(positionMs = 0L, readAt = 0L) != new.copy(positionMs = 0L, readAt = 0L)) return false
        val expected = old.positionMs + if (old.playing) ((new.readAt - old.readAt) * old.speed).toLong() else 0L
        return kotlin.math.abs(expected - new.positionMs) < 1_500L
    }

    /** Hides a paused player after [MEDIA_IDLE_HIDE_MS]; playing or a new track shows it again. One re-check, no timer. */
    private fun hideWhenIdle(np: NowPlaying): NowPlaying? {
        mainHandler.removeCallbacks(idleRecheck)
        if (np.playing) { pausedKey = ""; pausedSince = 0L; return np }
        val key = "${np.appId}|${np.title}"
        val now = android.os.SystemClock.elapsedRealtime()
        if (key != pausedKey || pausedSince == 0L) { pausedKey = key; pausedSince = now }
        val idle = now - pausedSince
        if (idle >= MEDIA_IDLE_HIDE_MS) return null
        mainHandler.postDelayed(idleRecheck, MEDIA_IDLE_HIDE_MS - idle + 500L)
        return np
    }

    private fun parseNowPlaying(json: String): NowPlaying? {
        val o = org.json.JSONObject(json)
        if (!o.optBoolean("active")) return null
        return NowPlaying(
            title = o.optString("title"),
            artist = o.optString("artist"),
            appId = o.optString("appId"),
            appName = o.optString("appName"),
            playing = o.optBoolean("playing"),
            cover = o.optString("cover"),
            positionMs = o.optLong("position"),
            durationMs = o.optLong("duration"),
            speed = o.optDouble("speed", 0.0).toFloat(),
            readAt = android.os.SystemClock.elapsedRealtime(),
        )
    }

    /** Player actions: "toggle", "next", "prev", "open" (the playing app). */
    private fun mediaAction(cmd: String) {
        DevTrace.log("player: $cmd")
        // Test media (developer tools) only exists on screen: play/pause flips it, nothing reaches a real session.
        devOverrides.testMedia?.let { media ->
            if (cmd == "toggle") devOverrides = devOverrides.copy(testMedia = media.copy(playing = !media.playing, readAt = android.os.SystemClock.elapsedRealtime()))
            return
        }
        // Open the playing app like from its tile. Casts have no app on the TV, so use the session's own activity.
        val np = state.nowPlaying
        if (cmd == "open" && np != null && !np.cast) {
            val entry = state.allEntries.firstOrNull { it.appId == np.appId }
            if (entry != null) { launchEntry(entry); return }
        }
        showIfError(MediaBridge.action(this, cmd))
        mainHandler.postDelayed({ refreshNowPlaying() }, 350L)
    }

    /** Home row for the current mode: by last use or the classic list. */
    private fun homeRow(everything: List<CatalogEntry>, lastUsed: Map<String, Long>): List<CatalogEntry> {
        // Hidden apps never appear on the home row.
        val all = AppOrder.withoutHidden(everything, prefs.hidden)
        if (prefs.homeMode != HomeMode.CLASSIC) return AppOrder.homeEntries(all, lastUsed)
        // First start in custom layout: begin with the automatic order (popular apps first) instead of an empty row.
        if (!prefs.pinnedInitialised && all.isNotEmpty()) prefs.pinned = AppOrder.homeEntries(all, lastUsed).map { it.appId }
        return AppOrder.classicEntries(all, prefs.pinned)
    }

    private fun applyPinned(ids: List<String>) {
        prefs.pinned = ids
        state = state.copy(pinned = ids, homeEntries = homeRow(state.allEntries, state.lastUsed))
    }

    /** Toggles custom layout. The first switch to classic starts from the current row. */
    private fun toggleHomeMode() {
        val next = if (state.homeMode == HomeMode.CLASSIC) HomeMode.RECENT else HomeMode.CLASSIC
        if (next == HomeMode.CLASSIC && !prefs.pinnedInitialised) prefs.pinned = state.homeEntries.map { it.appId }
        prefs.homeMode = next
        state = state.copy(
            homeMode = next,
            pinned = prefs.pinned,
            movingAppId = null,
            homeEntries = homeRow(state.allEntries, state.lastUsed),
            homeResetSignal = state.homeResetSignal + 1,
        )
    }

    private fun addToHome(entry: CatalogEntry) {
        state = state.copy(overlay = Overlay.None)
        applyPinned(AppOrder.pin(prefs.pinned, entry.appId))
        showToast("${entry.name} zur Startseite hinzugefügt")
    }

    /** Hides an app (it also leaves the home row) or shows it again. */
    private fun toggleHidden(entry: CatalogEntry) {
        val hidden = AppOrder.toggleHidden(prefs.hidden, entry.appId)
        prefs.hidden = hidden
        if (entry.appId in hidden) prefs.pinned = AppOrder.unpin(prefs.pinned, entry.appId)
        state = state.copy(
            overlay = Overlay.None,
            hidden = hidden,
            pinned = prefs.pinned,
            homeEntries = homeRow(state.allEntries, state.lastUsed),
        )
    }

    private fun removeFromHome(entry: CatalogEntry) {
        state = state.copy(overlay = Overlay.None, movingAppId = null)
        applyPinned(AppOrder.unpin(prefs.pinned, entry.appId))
        showToast("${entry.name} von der Startseite entfernt")
    }

    /** Edit mode: the tile lifts, left/right moves it, OK or Back ends it. */
    private fun startMoving(entry: CatalogEntry) {
        state = state.copy(overlay = Overlay.None, screen = Screen.HOME, movingAppId = entry.appId)
    }

    private fun moveBy(delta: Int) {
        val id = state.movingAppId ?: return
        // Move among visible tiles only, so removed or hidden apps don't swallow a key press.
        val visible = state.homeEntries.map { it.appId }
        val moved = AppOrder.move(visible, id, delta)
        if (moved == visible) return
        applyPinned(moved + prefs.pinned.filter { it !in visible })
    }

    private fun finishMoving() {
        if (state.movingAppId != null) state = state.copy(movingAppId = null)
    }

    private fun moveToFront(entry: CatalogEntry) {
        val updated = prefs.moveToFront(entry.appId)
        state = state.copy(
            overlay = Overlay.None,
            lastUsed = updated,
            homeEntries = homeRow(state.allEntries, updated),
            homeResetSignal = if (state.screen == Screen.HOME) state.homeResetSignal + 1 else state.homeResetSignal,
        )
        showToast("${entry.name} an den Anfang gesetzt")
    }

    /** Stores the TMDB key ("" removes it); only on this TV. */
    private fun saveTmdbKey(key: String) {
        contentSearch.key = key
        tmdbCheck = null
        state = state.copy(tmdbKeySet = contentSearch.key.isNotEmpty())
    }

    private fun saveInputName(entry: CatalogEntry, newName: String) {
        catalog.saveInputNames(mapOf(entry.appId to newName))
        state = state.copy(overlay = Overlay.None)
        reloadCatalogAsync()
    }

    private fun handleSystemAction(action: SystemAction) {
        when (action) {
            SystemAction.INPUTS -> state = state.copy(overlay = Overlay.Inputs)
            SystemAction.SEARCH -> openSearch()
            SystemAction.PROFILES -> openProfileSwitcher()
            // The settings button opens our settings panel, which links to the TV settings.
            SystemAction.SETTINGS -> {
                state = state.copy(
                    serviceEnabled = KeyRemapService.isEnabled(this),
                    homeKeyEnabled = prefs.homeKeyEnabled,
                    overlay = Overlay.Settings,
                )
                checkForUpdate(maxAgeMs = 10 * 60_000L)
            }
            else -> showIfError(googleTv.open(action.featureId))
        }
    }

    /** Looks for a newer release in the background; offers it once per version when nothing else is open. */
    private fun checkForUpdate(maxAgeMs: Long = Updater.CHECK_EVERY_MS) {
        ioExecutor.execute {
            val update = updater.check(maxAgeMs)
            mainHandler.post {
                state = state.copy(update = update)
                if (update != null && !updater.postponed(update.version) && resumed && state.overlay == Overlay.None && !flowRunning) {
                    state = state.copy(overlay = Overlay.UpdatePrompt)
                }
            }
        }
    }

    /** Downloads and installs the update; Android shows its own confirmation. */
    private fun installUpdate() {
        val update = state.update ?: return
        if (state.updating) return
        if (!updater.canInstall()) {
            // Android asks once whether this app may install apps.
            installAfterPermission = true
            showIfError(runCatching {
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:$packageName")))
                ""
            }.getOrElse { "Could not open the install permission screen." })
            return
        }
        state = state.copy(updating = true, updateProgress = 0f)
        if (simulatedUpdate) { simulateDownload(); return }
        ioExecutor.execute {
            var shown = -1
            val error = updater.install(update) { progress ->
                // Whole percents only, so the UI updates at most 100 times.
                val percent = (progress * 100).toInt()
                if (percent != shown) {
                    shown = percent
                    mainHandler.post { state = state.copy(updateProgress = percent / 100f) }
                }
            }
            mainHandler.post {
                showIfError(error)
                // Close once the system installer took over; on an error the window stays so it can be retried.
                state = state.copy(
                    updating = false,
                    overlay = if (error.isEmpty() && state.overlay == Overlay.UpdatePrompt) Overlay.None else state.overlay,
                )
            }
        }
    }

    /** Settings > Check for updates: asks GitHub right now and shows the result in the entry. */
    private fun checkUpdateNow() {
        if (state.updateCheck == UpdateCheck.CHECKING) return
        state = state.copy(updateCheck = UpdateCheck.CHECKING)
        ioExecutor.execute {
            val update = updater.check(maxAgeMs = 0L)
            val failed = updater.lastCheckFailed
            mainHandler.post { state = state.copy(update = update, updateCheck = if (failed) UpdateCheck.FAILED else UpdateCheck.IDLE) }
        }
    }

    /** Settings: open the update window for the known update. */
    private fun openUpdateScreen() {
        if (state.update != null) state = state.copy(overlay = Overlay.UpdatePrompt)
    }

    /** Test mode (adb): shows a made-up update; "Update" runs a fake download and installs nothing. */
    private var simulatedUpdate = false
    private var updateBeforeSimulation: UpdateInfo? = null

    /**
     * Developer menu: the home row's loading indicator for 10 s, while the main thread is kept busy for 200 of
     * every 250 ms. The indicator draws on its own surface and thread, so it has to keep moving anyway.
     */
    private fun simulateLoading() {
        if (devOverrides.loadingTest) return
        state = state.copy(overlay = Overlay.None, screen = Screen.HOME)
        devOverrides = devOverrides.copy(loadingTest = true)
        val until = android.os.SystemClock.uptimeMillis() + 10_000L
        val busy = object : Runnable {
            override fun run() {
                if (android.os.SystemClock.uptimeMillis() >= until) { devOverrides = devOverrides.copy(loadingTest = false); return }
                val end = android.os.SystemClock.uptimeMillis() + 200L
                @Suppress("ControlFlowWithEmptyBody") while (android.os.SystemClock.uptimeMillis() < end) { }
                mainHandler.postDelayed(this, 50L)
            }
        }
        // Let the indicator appear first.
        mainHandler.postDelayed(busy, 500L)
    }

    /**
     * The update window with the current release from GitHub (version and changelog), or a made-up 9.9.9 when
     * GitHub can't be reached. Nothing is downloaded: Update only runs [simulateDownload].
     */
    private fun simulateUpdate() {
        if (!simulatedUpdate) updateBeforeSimulation = state.update
        simulatedUpdate = true
        ioExecutor.execute {
            val shown = updater.latestForSimulation() ?: UpdateInfo("9.9.9", "", SIMULATED_NOTES)
            mainHandler.post {
                if (simulatedUpdate) state = state.copy(update = shown, updating = false, updateProgress = 0f, overlay = Overlay.UpdatePrompt)
            }
        }
    }

    private fun endSimulation() {
        simulatedUpdate = false
        state = state.copy(update = updateBeforeSimulation, updating = false, updateProgress = 0f, overlay = Overlay.None)
    }

    /** About six seconds from 0 to 100 %, then the window closes as after a real download. */
    private fun simulateDownload() {
        val steps = 60
        for (i in 1..steps) mainHandler.postDelayed({ if (simulatedUpdate) state = state.copy(updateProgress = i / steps.toFloat()) }, i * 100L)
        mainHandler.postDelayed({ if (simulatedUpdate) endSimulation() }, steps * 100L + 800L)
    }

    private fun postponeUpdate() {
        if (simulatedUpdate) { endSimulation(); return }
        state.update?.let { updater.postpone(it.version) }
        state = state.copy(overlay = Overlay.None)
    }

    /** Opens a search result in the chosen app: title link if supported, else the app's search, else the app. */
    private fun openOffer(title: ContentTitle, offer: ContentOffer) {
        val viaLink = if (offer.url.isNotEmpty()) googleTv.openLink(offer.appId, offer.url) else "-"
        if (viaLink.isEmpty()) return
        if (googleTv.search(offer.appId, title.title).isEmpty()) return
        showIfError(catalog.launch(offer.appId))
    }

    /** Opens our search screen; apps with their own search are looked up in the background. */
    private fun openSearch() {
        state = state.copy(screen = Screen.HOME, overlay = Overlay.Search, searchHistory = prefs.searchHistory)
        ioExecutor.execute {
            val targets = runCatching { googleTv.searchTargets() }.getOrDefault(emptyList())
            mainHandler.post { state = state.copy(searchTargets = targets) }
        }
    }

    private fun openProfileSwitcher() {
        profileSlice.refreshAsync()
        state = state.copy(overlay = Overlay.ProfileSwitcher)
    }

    private fun selectProfile(profile: ProfileUi) {
        // Test accounts (developer tools) switch only on screen.
        if (profile.account.startsWith(DevOverrides.TEST_ACCOUNT_PREFIX)) {
            val index = devOverrides.testProfiles?.indexOfFirst { it.account == profile.account } ?: -1
            state = state.copy(overlay = Overlay.None)
            if (index >= 0 && index != devOverrides.activeTestProfile) {
                devOverrides = devOverrides.copy(activeTestProfile = index)
                showProfileSwitchTransition(profile)
            }
            return
        }
        val alreadyActive = profile.account.equals(state.profile.account, ignoreCase = true)
        state = state.copy(overlay = Overlay.None)
        if (alreadyActive) return
        if (profile.account.isNotBlank()) {
            profileSlice.selectAccount(profile.account)
            prefs.activeProfile = profile.account
        }
        applyProfilePrefs(profile, state.profiles, resetHome = true)
        showProfileSwitchTransition(profile)
    }

    private fun showProfileSwitchTransition(profile: ProfileUi) {
        mainHandler.removeCallbacks(clearSwitchRunnable)
        state = state.copy(switchingProfile = profile)
        mainHandler.postDelayed(clearSwitchRunnable, 750L)
    }

    private fun applyProfilePrefs(active: ProfileUi, list: List<ProfileUi>, resetHome: Boolean = false) {
        val nextTheme = prefs.themeMode
        val nextMode = prefs.homeMode
        val nextPinned = prefs.pinned
        val nextLastUsed = prefs.lastUsed()
        applyWindowBackground(nextTheme)
        state = state.copy(
            profile = active,
            profiles = list,
            themeMode = nextTheme,
            accent = prefs.accent,
            homeMode = nextMode,
            pinned = nextPinned,
            lastUsed = nextLastUsed,
            movingAppId = null,
            homeEntries = homeRow(state.allEntries, nextLastUsed),
            homeResetSignal = if (resetHome) state.homeResetSignal + 1 else state.homeResetSignal,
        )
    }

    private fun showIfError(err: String) {
        if (err.isNotEmpty()) Log.w(Axon.TAG, err)
    }

    private fun showToast(message: String) {
        // Toasts are disabled on purpose.
    }

    private fun registerReceivers() {
        val switched = IntentFilter(KeyRemapService.ACTION_PROFILE_SWITCHED)
        ContextCompat.registerReceiver(this, profileSwitchedReceiver, switched, ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(
            this, configReceiver, IntentFilter(ACTION_CONFIG), Manifest.permission.DUMP, null, ContextCompat.RECEIVER_EXPORTED,
        )
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiver(packagesReceiver, pkgFilter)
    }

    private fun registerNetworkCallback() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = updateWifi()
            override fun onLost(network: Network) = updateWifi()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = updateWifi()
        }
        networkCallback = cb
        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, cb)
        } catch (_: Exception) {}
    }

    private fun updateWifi() {
        val connected = currentNetwork()
        mainHandler.post {
            if (state.network != connected) {
                state = state.copy(network = connected)
                // Another network can mean another place: find the location again.
                weather.forget()
                refreshWeather()
            }
        }
    }

    /** Where backups go: /sdcard/Android/data/app.axon.launcher/files/axon-backup.json (adb pull / push). */
    private fun backupFile() = java.io.File(getExternalFilesDir(null) ?: filesDir, "axon-backup.json")

    private fun exportBackup() {
        val json = Backup.export(getSharedPreferences(Axon.PREFS, MODE_PRIVATE).all, BuildConfig.VERSION_NAME)
        val file = backupFile()
        runCatching { file.writeText(json) }
            .onSuccess { Log.i(Axon.TAG, "Backup: written to ${file.path}") }
            .onFailure { Log.w(Axon.TAG, "Backup: could not write ${file.path}", it) }
        json.lines().forEach { Log.i(Axon.TAG, "Backup: $it") }
    }

    private fun importBackup(json: String?) {
        val settings = try {
            Backup.read(json ?: error("no backup file at ${backupFile().path}"))
        } catch (e: Exception) {
            Log.w(Axon.TAG, "Backup: not restored (${e.message})"); return
        }
        val edit = getSharedPreferences(Axon.PREFS, MODE_PRIVATE).edit()
        for ((key, value) in settings) when (value) {
            is Boolean -> edit.putBoolean(key, value)
            is String -> edit.putString(key, value)
        }
        edit.commit()
        Log.i(Axon.TAG, "Backup: restored ${settings.size} settings")
        KeyRemapService.reload(this)
        // Start over with the restored settings (state, theme, home row).
        recreate()
    }

    /** Weather for the top bar; again every 30 minutes while the launcher is visible. */
    private fun refreshWeather() {
        mainHandler.removeCallbacks(weatherTick)
        if (!state.weatherEnabled) return
        ioExecutor.execute {
            val now = weather.current()
            mainHandler.post { if (state.weatherEnabled) state = state.copy(weather = now) }
        }
        if (state.visible) mainHandler.postDelayed(weatherTick, Weather.REFRESH_MS)
    }

    /** Active connection; Ethernet wins over Wi-Fi when both are up (that's what Android routes over). */
    private fun currentNetwork(): NetworkKind {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return NetworkKind.NONE
        val network = cm.activeNetwork ?: return NetworkKind.NONE
        val caps = cm.getNetworkCapabilities(network) ?: return NetworkKind.NONE
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkKind.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
            else -> NetworkKind.NONE
        }
    }

    // ---- Developer tools (docs/DEVELOPERS.md) ----

    /** Test values laid over the real state; kept in memory only, so a restart shows real data again. */
    private var devOverrides by mutableStateOf(DevOverrides())
    private var devApplied = DevOverrides()

    /** Hands the developer values that live outside the UI state to their owners. */
    private fun applyDevSideEffects() {
        val d = devOverrides
        if (d == devApplied) return
        devApplied = d
        DevTrace.enabled = d.trace
        progressSurface?.let { if (it.outline != d.barOutline) { it.outline = d.barOutline; it.redraw() } }
    }
    /** Developer menu unlocked (About > version pressed five times, or adb). */
    private var developer by mutableStateOf(false)
    private var keyLog by mutableStateOf(emptyList<String>())
    private val aboutTaps = ArrayDeque<Long>()

    /** What the interface shows: the real state with the demo view and developer test values on top. */
    private fun present(s: LauncherState): LauncherState {
        val shown = devOverrides.applyTo(if (demo) demoState(s) else s)
        return shown.copy(developer = developer, keyLog = keyLog, netDebug = netDebugLabel, devInfo = if (s.overlay == Overlay.Developer) devInfo() else emptyList())
    }

    private fun devInfo(): List<Pair<String, String>> = listOf(
        "Version" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        "Device" to "${Build.MANUFACTURER} ${Build.MODEL}",
        "Home button service" to if (KeyRemapService.isEnabled(this)) "connected" else "not connected",
        "Media listener" to if (MediaBridge.listenerConnected) "connected" else "not connected",
        "Apps / inputs" to "${state.allEntries.count { it.kind == CatalogEntry.KIND_APP }} / ${state.inputs.size}",
        "Update" to (state.update?.let { "${it.version} available" } ?: if (state.updateCheck == UpdateCheck.FAILED) "check failed" else "up to date"),
        "Display" to displayInfo(),
        "Device power" to deviceInfo(),
        "Progress bar" to when {
            !ProgressSurface.SUPPORTED -> "in the launcher (Android 9)"
            devOverrides.progressBar == DevOverrides.BarMode.LAUNCHER -> "in the launcher"
            progressSurface?.shown == true -> "${devOverrides.progressBar.label}, on screen"
            else -> "${devOverrides.progressBar.label}, waiting (launcher draws it)"
        },
        "Network debugging" to (netDebugLabel ?: "off"),
        "Crashes" to CrashLog.summary(CrashLog.dir(this)),
        "Notification access" to if (androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)) "granted" else "not granted",
        "TV frame" to if (tv) "off (TV)" else "16:9 (no TV)",
        "TMDB" to listOfNotNull(contentSearch.keyKind, tmdbCheck.takeIf { contentSearch.key.isNotEmpty() }).joinToString(", "),
        "Language / region" to "${resources.configuration.locales[0].toLanguageTag()} / ${android.content.res.Resources.getSystem().configuration.locales[0].country}",
    )

    private fun applyDeveloper(on: Boolean) {
        developer = on
        getSharedPreferences(Axon.PREFS, MODE_PRIVATE).edit().putBoolean(DEVELOPER, on).apply()
    }

    /** One entry point for the developer menu and the adb commands. */
    private fun developerAction(action: String) {
        val d = devOverrides
        when (action) {
            "about" -> state = state.copy(overlay = Overlay.About)
            "cycleAccent" -> {
                val next = Accent.entries[(state.accent.ordinal + 1) % Accent.entries.size]
                prefs.accent = next
                state = state.copy(accent = next)
            }
            "aboutTap" -> {
                // Five presses within two seconds unlock the developer menu.
                val now = android.os.SystemClock.uptimeMillis()
                aboutTaps.addLast(now)
                while (aboutTaps.isNotEmpty() && now - aboutTaps.first() > 2000L) aboutTaps.removeFirst()
                if (aboutTaps.size >= 5) {
                    aboutTaps.clear()
                    applyDeveloper(true)
                    state = state.copy(overlay = Overlay.Developer)
                }
            }
            "open" -> if (developer) state = state.copy(overlay = Overlay.Developer)
            "demo" -> applyDemo(!demo)
            "testProfiles" -> devOverrides = d.copy(testProfiles = if (d.testProfiles == null) DevOverrides.testProfiles() else null, activeTestProfile = 0)
            "testMedia" -> devOverrides = d.copy(testMedia = if (d.testMedia == null) DevOverrides.testMedia() else null)
            "testApps" -> devOverrides = d.copy(testApps = if (d.testApps > 0) 0 else 20)
            "testInputs" -> devOverrides = d.copy(testInputs = if (d.testInputs > 0) 0 else 3)
            "lowBattery" -> devOverrides = d.copy(remoteBattery = if (d.remoteBattery == null) 12 else null)
            "network" -> devOverrides = d.copy(network = when (d.network) {
                null -> NetworkKind.WIFI
                NetworkKind.WIFI -> NetworkKind.ETHERNET
                NetworkKind.ETHERNET -> NetworkKind.NONE
                NetworkKind.NONE -> null
            })
            "clock" -> devOverrides = d.copy(clock = if (d.clock == null) "9:41" else null)
            "grid" -> devOverrides = d.copy(grid = !d.grid)
            "fps" -> devOverrides = d.copy(fps = !d.fps)
            "keys" -> { devOverrides = d.copy(keyOverlay = !d.keyOverlay); keyLog = emptyList() }
            "rtl" -> devOverrides = d.copy(rtl = !d.rtl)
            "fontScale" -> devOverrides = d.copy(fontScale = if (d.fontScale > 1f) 1f else 1.3f)
            "checkTmdb" -> {
                tmdbCheck = "checking …"
                ioExecutor.execute {
                    val result = try {
                        "accepted (${contentSearch.check()} ms)"
                    } catch (_: ContentSearch.KeyRejected) {
                        "rejected"
                    } catch (e: Exception) {
                        if (contentSearch.key.isEmpty()) "no key" else "unreachable (${e.message})"
                    }
                    Log.i(Axon.TAG, "TMDB: ${contentSearch.keyKind}, $result")
                    runOnUiThread { tmdbCheck = result }
                }
            }
            "offlineSearch" -> { devOverrides = d.copy(offlineSearch = !d.offlineSearch); ContentSearch.simulateOffline = devOverrides.offlineSearch }
            "testTitles" -> { devOverrides = d.copy(testTitles = !d.testTitles); ContentSearch.testTitles = devOverrides.testTitles }
            "progressBar" -> devOverrides = d.copy(progressBar = DevOverrides.BarMode.entries[(d.progressBar.ordinal + 1) % DevOverrides.BarMode.entries.size])
            "barOutline" -> devOverrides = d.copy(barOutline = !d.barOutline)
            "trace" -> devOverrides = d.copy(trace = !d.trace)
            "touch" -> devOverrides = d.copy(touch = !d.touch)
            "playerPressGap" -> devOverrides = d.copy(playerPressGap = DevOverrides.PLAYER_PRESS_GAPS.let { it[(it.indexOf(d.playerPressGap) + 1) % it.size] })
            "netDebug" -> if (debugServer == null) startDebugServer() else stopDebugServer()
            "mediaAccess" -> if (catalog.mediaAccessIntent() != null) state = state.copy(overlay = Overlay.MediaAccessPrompt)
            "crash" -> mainHandler.post { throw IllegalStateException("Simulated crash from the developer menu") }
            "clearCrashes" -> CrashLog.clear(CrashLog.dir(this))
            "dumpCrashes" -> CrashLog.dump(CrashLog.dir(this)).lines().forEach { Log.i(Axon.TAG, "Crash: $it") }
            "simulateUpdate" -> simulateUpdate()
            "loading" -> simulateLoading()
            "simulateUpdateFailure" -> state = state.copy(update = null, updateCheck = UpdateCheck.FAILED)
            "trimMemory" -> @Suppress("DEPRECATION") onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
            "checkUpdate" -> checkUpdateNow()
            "rebind" -> { KeyRemapService.ensureBound(this); MediaBridge.ensureListener(this); MediaBridge.refreshSessions(force = true) }
            "permissions" -> recheckPermissions()
            "clearHistory" -> { prefs.searchHistory = emptyList(); state = state.copy(searchHistory = emptyList()) }
            "clearUsage" -> { prefs.clearUsage(); state = state.copy(lastUsed = emptyMap()); reloadCatalogAsync() }
            "dumpState" -> dumpState()
            "resetDev" -> { devOverrides = DevOverrides(); ContentSearch.simulateOffline = false; ContentSearch.testTitles = false; applyDemo(false); keyLog = emptyList() }
            "disable" -> { developerAction("resetDev"); stopDebugServer(); applyDeveloper(false); state = state.copy(overlay = Overlay.None) }
            else -> Log.w(Axon.TAG, "Unknown developer action: $action")
        }
    }

    private fun applyDemo(on: Boolean) {
        demo = on
        getSharedPreferences(Axon.PREFS, MODE_PRIVATE).edit().putBoolean(DEMO, on).apply()
    }

    /** Writes the visible state to the log (adb logcat -s AxonLauncher). */
    private fun dumpState() {
        val s = present(state)
        val lines = listOf(
            "version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "screen ${s.screen}, overlay ${s.overlay::class.simpleName}, homeMode ${s.homeMode}, theme ${s.themeMode}",
            "apps ${s.allEntries.size}, home row ${s.homeEntries.joinToString { it.appId }}",
            "profile ${s.profile.name.ifBlank { "-" }} (${s.profiles.size} profiles)",
            "player ${s.nowPlaying?.let { "${it.title} / ${it.appName} playing=${it.playing}" } ?: "-"}",
            "network ${s.network}, batteries ${s.batteries.joinToString { "${it.kind}:${it.level}" }}",
            "update ${s.update?.version ?: "-"}, check ${s.updateCheck}, updating ${s.updating}",
            "services key=${KeyRemapService.isEnabled(this)} media=${MediaBridge.listenerConnected}",
            "demo $demo, dev $devOverrides",
        )
        for (line in lines) Log.i(Axon.TAG, "State: $line")
    }

    /** Key log for the developer overlay: every remote button that reaches the launcher. */
    // Activity.dispatchKeyEvent is public Android API; only androidx's override of it is marked restricted.
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (devOverrides.keyOverlay && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            keyLog = (keyLog + KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_")).takeLast(6)
        }
        return super.dispatchKeyEvent(event)
    }

    /** adb extras for the developer tools; see docs/DEVELOPERS.md. */
    private fun developerExtras(intent: Intent) {
        if (intent.hasExtra("developer")) applyDeveloper(intent.getBooleanExtra("developer", false))
        intent.getStringExtra("open")?.let { screen ->
            when (screen) {
                "home" -> state = state.copy(screen = Screen.HOME, overlay = Overlay.None)
                "search" -> openSearch()
                "allApps" -> state = state.copy(screen = Screen.ALL_APPS, overlay = Overlay.None)
                "settings" -> handleSystemAction(SystemAction.SETTINGS)
                "profiles" -> openProfileSwitcher()
                "inputs" -> state = state.copy(overlay = Overlay.Inputs)
                "about" -> developerAction("about")
                "developer" -> { applyDeveloper(true); developerAction("open") }
                "update" -> if (state.update != null) openUpdateScreen() else simulateUpdate()
            }
        }
        intent.getStringExtra("testProfiles")?.let { v ->
            devOverrides = devOverrides.copy(
                testProfiles = if (v == "off") null else DevOverrides.testProfiles(if (v.isBlank() || v == "on") DevOverrides.TEST_NAMES else v.split(',')),
                activeTestProfile = 0,
            )
        }
        intent.getStringExtra("testMedia")?.let { v ->
            devOverrides = devOverrides.copy(testMedia = when (v) {
                "off" -> null
                "", "on" -> DevOverrides.testMedia()
                else -> v.split('|').let { DevOverrides.testMedia(title = it[0], artist = it.getOrElse(1) { "" }) }
            })
        }
        if (intent.hasExtra("remoteBattery")) devOverrides = devOverrides.copy(remoteBattery = intent.getIntExtra("remoteBattery", -1).takeIf { it in 0..100 })
        intent.getStringExtra("network")?.let { v ->
            devOverrides = devOverrides.copy(network = when (v) { "wifi" -> NetworkKind.WIFI; "ethernet" -> NetworkKind.ETHERNET; "none" -> NetworkKind.NONE; else -> null })
        }
        intent.getStringExtra("clock")?.let { v -> devOverrides = devOverrides.copy(clock = v.takeIf { it != "off" && it.contains(':') }) }
        if (intent.hasExtra("testApps")) devOverrides = devOverrides.copy(testApps = intent.getIntExtra("testApps", 0).coerceIn(0, 200))
        if (intent.hasExtra("testInputs")) devOverrides = devOverrides.copy(testInputs = intent.getIntExtra("testInputs", 0).coerceIn(0, 8))
        if (intent.hasExtra("grid")) devOverrides = devOverrides.copy(grid = intent.getBooleanExtra("grid", false))
        if (intent.hasExtra("fps")) devOverrides = devOverrides.copy(fps = intent.getBooleanExtra("fps", false))
        if (intent.hasExtra("keys")) devOverrides = devOverrides.copy(keyOverlay = intent.getBooleanExtra("keys", false))
        if (intent.hasExtra("rtl")) devOverrides = devOverrides.copy(rtl = intent.getBooleanExtra("rtl", false))
        if (intent.hasExtra("fontScale")) devOverrides = devOverrides.copy(fontScale = intent.getFloatExtra("fontScale", 1f).coerceIn(0.5f, 2f))
        intent.getStringExtra("testTitles")?.let { v ->
            devOverrides = devOverrides.copy(testTitles = v != "off")
            ContentSearch.testTitles = devOverrides.testTitles
        }
        if (intent.hasExtra("offlineSearch")) {
            devOverrides = devOverrides.copy(offlineSearch = intent.getBooleanExtra("offlineSearch", false))
            ContentSearch.simulateOffline = devOverrides.offlineSearch
        }
        intent.getStringExtra("progressBar")?.let { v ->
            val mode = when (v) { "gpu" -> DevOverrides.BarMode.GPU; "launcher" -> DevOverrides.BarMode.LAUNCHER; else -> DevOverrides.BarMode.OWN_THREAD }
            devOverrides = devOverrides.copy(progressBar = mode)
        }
        if (intent.hasExtra("barOutline")) devOverrides = devOverrides.copy(barOutline = intent.getBooleanExtra("barOutline", false))
        if (intent.hasExtra("trace")) devOverrides = devOverrides.copy(trace = intent.getBooleanExtra("trace", false))
        if (intent.hasExtra("netDebug")) { if (intent.getBooleanExtra("netDebug", false)) startDebugServer() else stopDebugServer() }
        if (intent.hasExtra("touch")) devOverrides = devOverrides.copy(touch = intent.getBooleanExtra("touch", true))
        if (intent.hasExtra("playerPressGap")) devOverrides = devOverrides.copy(playerPressGap = intent.getIntExtra("playerPressGap", 350).toLong().coerceIn(100L, 1500L))
        intent.getStringExtra("accent")?.let { v ->
            Accent.entries.firstOrNull { it.name.equals(v, ignoreCase = true) }?.let { prefs.accent = it; state = state.copy(accent = it) }
        }
        intent.getStringExtra("theme")?.let { v ->
            val next = if (v == "light") ThemeMode.LIGHT else ThemeMode.DARK
            prefs.themeMode = next; applyWindowBackground(next); state = state.copy(themeMode = next)
        }
        if (intent.hasExtra("sounds")) {
            val on = intent.getBooleanExtra("sounds", true)
            prefs.soundsEnabled = on; sounds.enabled = on; state = state.copy(soundsEnabled = on)
        }
        intent.getStringExtra("homeMode")?.let { v ->
            val want = if (v == "recent") HomeMode.RECENT else HomeMode.CLASSIC
            if (want != state.homeMode) toggleHomeMode()
        }
        // Plain triggers: --ez <name> true
        for (name in listOf("dumpCrashes", "clearCrashes", "simulateUpdateFailure", "checkUpdate", "rebind", "clearHistory", "clearUsage", "trimMemory", "dumpState", "resetDev")) {
            if (intent.getBooleanExtra(name, false)) developerAction(name)
        }
        if (intent.getBooleanExtra("resetPermissions", false)) developerAction("permissions")
        if (intent.hasExtra("weather")) {
            val on = intent.getBooleanExtra("weather", true)
            prefs.weatherEnabled = on
            state = state.copy(weatherEnabled = on, weather = if (on) state.weather else null)
            refreshWeather()
        }
        // `--es dev <entry>`: runs one entry of the developer menu exactly like pressing it (see DEV_MENU).
        intent.getStringExtra("dev")?.let { entry ->
            if (entry in DEV_MENU) developerAction(entry) else Log.w(Axon.TAG, "Unknown developer menu entry: $entry")
        }
    }

    private fun demoState(s: LauncherState): LauncherState = s.copy(
        demo = true,
        // Popular apps first, in a fixed order.
        homeEntries = s.homeEntries.sortedBy { e -> AppOrder.POPULAR.indexOf(e.appId).let { if (it < 0) AppOrder.POPULAR.size else it } },
        profile = s.profile.copy(name = "Axon", avatarPath = ""),
        profiles = s.profiles.map { it.copy(name = "Axon", avatarPath = "") },
    )

    private fun takeIntent(intent: Intent?) {
        intent ?: return
        val raw = getSharedPreferences(Axon.PREFS, MODE_PRIVATE)
        ProfileSlice.DEBUG = raw.getBoolean(DEBUG, false)
        Weather.DEBUG = ProfileSlice.DEBUG
        demo = raw.getBoolean(DEMO, false)
        developer = raw.getBoolean(DEVELOPER, false)
    }

    /**
     * Settings via adb: `adb shell am broadcast -a app.axon.launcher.action.CONFIG` with `--ez debug true`,
     * `--es config '<json>'`, `--es searchIn <package> --es query <term>`, `--es front <packages>` or
     * `--ez demo true`, `--ez simulateUpdate true` or `--es tmdbKey <key>`. Requires DUMP (adb or root). HomeActivity is exported as HOME, so its own intent
     * extras could come from any app and aren't used for this.
     */
    private val configReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val rawPrefs = getSharedPreferences(Axon.PREFS, MODE_PRIVATE)
            if (intent.hasExtra(DEBUG)) {
                rawPrefs.edit().putBoolean(DEBUG, intent.getBooleanExtra(DEBUG, false)).commit()
                ProfileSlice.DEBUG = rawPrefs.getBoolean(DEBUG, false)
                Weather.DEBUG = ProfileSlice.DEBUG
                KeyRemapService.reload(context)
            }
            // Test hook: runs the same in-app search as the search screen.
            intent.getStringExtra("searchIn")?.let { pkg ->
                showIfError(googleTv.search(pkg, intent.getStringExtra("query").orEmpty()))
            }
            // `--ez simulateUpdate true`: shows the update window with the current release, nothing downloaded (see simulateUpdate()).
            if (intent.getBooleanExtra("simulateUpdate", false)) simulateUpdate()
            if (intent.hasExtra("demo")) applyDemo(intent.getBooleanExtra("demo", false))
            // `--es tmdbKey <key>`: the user's own TMDB key for the movie and show search (`off` removes it).
            // Stored only on this TV; never logged, shown or backed up.
            intent.getStringExtra("tmdbKey")?.let { k -> saveTmdbKey(if (k == "off") "" else k) }
            developerExtras(intent)
            // Puts these apps at the front of the home row, in this order.
            intent.getStringExtra("front")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.let { ids ->
                val now = System.currentTimeMillis()
                ids.reversed().forEachIndexed { i, id -> prefs.recordLaunch(id, now + i) }
                state = state.copy(lastUsed = prefs.lastUsed())
                reloadCatalogAsync()
            }
            // Backup: `--ez exportConfig true` writes the settings to backupFile() and the log; `--ez importConfig true`
            // restores them from that file, `--es importJson '<json>'` from the text itself.
            if (intent.getBooleanExtra("exportConfig", false)) exportBackup()
            if (intent.getBooleanExtra("importConfig", false)) importBackup(runCatching { backupFile().readText() }.getOrNull())
            intent.getStringExtra("importJson")?.let { importBackup(it) }
            intent.getStringExtra("config")?.let { json ->
                try {
                    val config = AdbSettings.parse(json)
                    if (config.inputNames.isNotEmpty()) catalog.saveInputNames(config.inputNames)
                    config.buttons?.let { catalog.saveButtons(it) }
                    reloadCatalogAsync()
                } catch (e: Exception) {
                    Log.w(Axon.TAG, "Ignoring malformed config", e)
                }
            }
        }
    }

    companion object {
        /** Changelog of the simulated update. */
        private val SIMULATED_NOTES = """
            # What's new
            • Lorem ipsum dolor sit amet, consectetur adipiscing elit, sed do eiusmod tempor incididunt ut labore.
            • Ut enim ad minim veniam, quis nostrud exercitation ullamco laboris nisi ut aliquip ex ea commodo consequat.
            • Duis aute irure dolor in reprehenderit in voluptate velit esse cillum dolore eu fugiat nulla pariatur.

            # Improvements
            • Excepteur sint occaecat cupidatat non proident, sunt in culpa qui officia deserunt mollit anim id est laborum.
            • Sed ut perspiciatis unde omnis iste natus error sit voluptatem accusantium doloremque laudantium.
            • Nemo enim ipsam voluptatem quia voluptas sit aspernatur aut odit aut fugit.
        """.trimIndent()

        /** Every entry of the developer menu, by the name `--es dev <entry>` uses (docs/DEVELOPERS.md). */
        val DEV_MENU = setOf(
            "demo", "testProfiles", "testMedia", "testApps", "testInputs", "testTitles", "lowBattery", "network", "clock",
            "grid", "fps", "keys", "rtl", "fontScale", "barOutline", "progressBar", "trace", "touch", "playerPressGap", "mediaAccess", "netDebug", "crash", "clearCrashes", "dumpCrashes",
            "simulateUpdate", "simulateUpdateFailure", "offlineSearch", "trimMemory", "loading",
            "checkUpdate", "checkTmdb", "rebind", "permissions", "clearHistory", "clearUsage", "dumpState", "resetDev", "disable",
            "open",
        )
        const val DEBUG = "debug"
        private const val DEMO = "demo"
        private const val DEVELOPER = "developer"
        private const val NET_DEBUG = "netDebug"
        const val ACTION_CONFIG = "app.axon.launcher.action.CONFIG"
        const val OPEN_SEARCH = "openSearch"
        /** Hide a paused player after this long without playback. */
        const val MEDIA_IDLE_HIDE_MS = 10 * 60_000L
    }
}

/** Resolution, refresh rate and HDR of the current display mode, for the developer status. */
private fun HomeActivity.displayInfo(): String {
    val d = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
    d ?: return "unknown"
    val m = d.mode
    val hdr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && (d.hdrCapabilities?.supportedHdrTypes?.isNotEmpty() == true)) ", HDR" else ""
    return "${m.physicalWidth}×${m.physicalHeight} @ ${"%.0f".format(m.refreshRate)} Hz$hdr"
}

/** Cores, ABI and memory (total / available, and whether the system counts it as low), for the developer status. */
private fun HomeActivity.deviceInfo(): String {
    val am = getSystemService(android.app.ActivityManager::class.java)
    val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    val gb = { b: Long -> "%.1f".format(b / 1_073_741_824.0) }
    val low = if (mem.lowMemory) ", low!" else if (am.isLowRamDevice) ", low-RAM device" else ""
    return "${Runtime.getRuntime().availableProcessors()} cores, ${Build.SUPPORTED_ABIS.firstOrNull()}, RAM ${gb(mem.totalMem)} GB / ${gb(mem.availMem)} GB free$low"
}
