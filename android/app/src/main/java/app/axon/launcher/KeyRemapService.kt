package app.axon.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Accessibility service that makes Axon the visible home screen on Google TV. Google's launcher stays the
 * system home so accounts, profiles and settings keep working.
 *
 * - Short Home press opens Axon, long press opens the Google TV dashboard.
 * - Covers Google's home when it shows up on its own (boot, profile switch, app closed). Only the window's
 *   package and class are checked for this.
 * - Optional: Assistant key opens Axon's search, remote buttons open apps or inputs.
 * - Can type a search term into another app's search ([SearchTyper]). Only then, and only in that app,
 *   is screen content read.
 *
 * All other keys pass through. Nothing is stored.
 */
class KeyRemapService : AccessibilityService() {
    private lateinit var catalog: DeviceCatalog
    @Volatile private var buttons: Map<Int, String> = emptyMap()
    @Volatile private var debug = false
    @Volatile private var homeKey = true
    @Volatile private var assistKey = Fusion.ASSIST_GOOGLE
    private val launcher = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences(Axon.PREFS, Context.MODE_PRIVATE) }
    /** Prefs changed in this process. The app process sends [ACTION_RELOAD] instead. */
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            DeviceCatalog.BUTTONS -> buttons = catalog.buttons()
            HomeActivity.DEBUG -> debug = prefs.getBoolean(key, false)
            HOME_KEY, ASSIST_KEY -> readFusion()
        }
    }

    override fun onServiceConnected() {
        // Every key event waits for this thread, so run it at display priority.
        try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY) } catch (_: Exception) {}
        catalog = DeviceCatalog(this).also { buttons = it.buttons() }
        readFusion()
        debug = prefs.getBoolean(HomeActivity.DEBUG, false)
        prefs.registerOnSharedPreferenceChangeListener(changes)
        val filter = android.content.IntentFilter().apply {
            addAction(ACTION_DASHBOARD)
            addAction(ACTION_ALLOW_GOOGLE)
            addAction(ACTION_ALLOW_PROFILE)
            addAction(ACTION_RELOAD)
            addAction(ACTION_TYPE_SEARCH)
        }
        androidx.core.content.ContextCompat.registerReceiver(this, commands, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        @Suppress("DEPRECATION")
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            homeKeyReceiver,
            android.content.IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED
        )
        instance = this
        Log.i(Axon.TAG, "Key service ready: home key $homeKey, assistant $assistKey, ${buttons.size} remote buttons")
        // Google's home is usually already up before the service connects after boot: cover it now and check again later.
        // After an app update or a service restart Google's home may come to the front before the service sees any
        // window event (the installer is still closing when we connect), so check a few times while things settle.
        for (delay in COVER_CHECKS_MS) mainHandler.postDelayed({ coverGoogleHomeInFront() }, delay)
        if (homeKey && SystemClock.elapsedRealtime() < BOOT_WINDOW_MS) {
            showAxon(search = false)
            mainHandler.postDelayed({ if (homeKey && !googleChosen) showAxon(search = false) }, 1500)
            mainHandler.postDelayed({ if (homeKey && !googleChosen) showAxon(search = false) }, 4000)
        }
    }

    /* CLOSE_SYSTEM_DIALOGS("homekey") arrives the moment Home is pressed, before the Fire TV launcher draws. */
    private val homeKeyReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!homeKey || googleChosen || SystemClock.elapsedRealtime() < profileSwitchUntil) return
            val reason = intent.getStringExtra("reason")
            if (reason == "homekey") {
                mainHandler.removeCallbacks(coverHomeRunnable)
                showAxon(search = false)
                mainHandler.postDelayed({ if (homeKey && !googleChosen) showAxon(search = false) }, 35)
                mainHandler.postDelayed({ if (homeKey && !googleChosen) showAxon(search = false) }, 90)
            }
        }
    }

    /* Commands from the app process (package-local broadcasts). */
    private val commands = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_DASHBOARD -> openDashboard()
                ACTION_ALLOW_GOOGLE -> googleChosen = true
                ACTION_ALLOW_PROFILE -> profileSwitchUntil = SystemClock.elapsedRealtime() + 2800L
                ACTION_TYPE_SEARCH -> typer.start(
                    intent.getStringExtra(EXTRA_PACKAGE).orEmpty(), intent.getStringExtra(EXTRA_QUERY).orEmpty(),
                    intent.getBooleanExtra(EXTRA_ON_SEARCH, false),
                )
                ACTION_RELOAD -> mainHandler.postDelayed({
                    // Written by the app process: reload from disk.
                    @Suppress("DEPRECATION") val fresh = getSharedPreferences(Axon.PREFS, Context.MODE_MULTI_PROCESS)
                    homeKey = fresh.getBoolean(HOME_KEY, true); assistKey = Fusion.assistKey(fresh.getString(ASSIST_KEY, null))
                    debug = fresh.getBoolean(HomeActivity.DEBUG, false); buttons = catalog.buttons()
                }, 300)
            }
        }
    }

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val homePress = Fusion.HomePress()
    private val typer by lazy { SearchTyper(this, mainHandler) }
    private val homeHoldRunnable = Runnable {
        if (homePress.hold()) Companion.openDashboard()
    }

    private fun readFusion() {
        homeKey = prefs.getBoolean(HOME_KEY, true)
        assistKey = Fusion.assistKey(prefs.getString(ASSIST_KEY, null))
        if (!homeKey) resetHomePress()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val firstPress = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        // Fast path: keys we don't handle pass through immediately.
        val assistToAxon = assistKey == Fusion.ASSIST_AXON &&
            (code == Fusion.KEYCODE_ASSIST || code == Fusion.KEYCODE_VOICE_ASSIST || code == Fusion.KEYCODE_SEARCH)
        if (code != Fusion.KEYCODE_HOME && code !in buttons && !assistToAxon) {
            if (debug && firstPress) Log.i(Axon.TAG, "Button $code = ${KeyEvent.keyCodeToString(code)}")
            return false
        }
        buttons[code]?.let { target ->
            // Launch off the key thread; switching inputs has to list apps and inputs first.
            if (firstPress) launcher.execute {
                catalog.launch(target).takeIf { it.isNotEmpty() }?.let { Log.w(Axon.TAG, "Button $code → $target: $it") }
            }
            return true
        }
        val action = Fusion.keyAction(code, homeKey, assistKey)
        if (action != null) {
            if (action == Fusion.KeyAction.HOME) {
                when (event.action) {
                    KeyEvent.ACTION_DOWN -> {
                        if (homePress.press(event.repeatCount)) {
                            // Decided on release: short press opens Axon, a hold opens the Google TV
                            // dashboard. The key is consumed so Google's home never flashes in between.
                            mainHandler.removeCallbacks(homeHoldRunnable)
                            mainHandler.postDelayed(homeHoldRunnable, HOME_HOLD_MS)
                        }
                    }
                    KeyEvent.ACTION_UP -> {
                        mainHandler.removeCallbacks(homeHoldRunnable)
                        if (homePress.release()) showAxon(search = false)
                    }
                }
                return true
            }
            // Assistant key mapped to Axon: open the voice search.
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) showAxon(search = true)
            return true
        }
        return false
    }

    private val coverHomeRunnable = Runnable {
        if (homeKey && !googleChosen && SystemClock.elapsedRealtime() >= profileSwitchUntil) {
            Log.i(Axon.TAG, "Google TV home came to the front; showing Axon Launcher")
            showAxon(search = false)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        // A new window cancels any pending decision about the previous one.
        mainHandler.removeCallbacks(coverHomeRunnable)
        val pkg = event.packageName?.toString()
        val cls = event.className?.toString()
        if (debug) Log.i(Axon.TAG, "Window $pkg / $cls")
        // Leave Google's assistant (Gemini) alone.
        if (pkg == GoogleTv.KATNISS) return
        // Let profile and account screens stay; when they close, Axon comes back with the new profile.
        if (Fusion.isProfileScreen(cls)) {
            mainHandler.removeCallbacks(coverHomeRunnable)
            profileChooser = true
            profileSwitchUntil = 0L
            return
        }
        if (googleChosen && !Fusion.keepsGoogleChoice(pkg, packageName)) googleChosen = false
        if (Fusion.coverGoogleHome(pkg, cls, homeKey, googleChosen)) {
            val afterSwitch = profileChooser
            profileChooser = false
            if (afterSwitch) sendBroadcast(Intent(ACTION_PROFILE_SWITCHED).setPackage(packageName))
            else if (SystemClock.elapsedRealtime() < profileSwitchUntil) return
            mainHandler.removeCallbacks(coverHomeRunnable)
            if (!afterSwitch && (pkg == Fusion.FIRE_LAUNCHER || pkg == Fusion.FIRE_HOME_STARTER)) {
                showAxon(search = false)
                mainHandler.postDelayed(coverHomeRunnable, 80)
            } else {
                // Short debounce so a profile switcher opening on top of launcherx doesn't get covered.
                mainHandler.postDelayed(coverHomeRunnable, if (afterSwitch) 250 else 120)
            }
        } else if (pkg != null && pkg != GoogleTv.LAUNCHERX && pkg != Fusion.FIRE_LAUNCHER && pkg != "com.android.systemui") {
            profileChooser = false
            mainHandler.removeCallbacks(coverHomeRunnable)
        }
    }

    private fun showAxon(search: Boolean) {
        googleChosen = false
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(this, HomeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .apply { if (search) putExtra(HomeActivity.OPEN_SEARCH, true) })
        } catch (e: Exception) {
            Log.w(Axon.TAG, "Could not open Axon Launcher", e)
        }
    }

    /** Shows Axon if Google's (or Fire TV's) home is the active window right now. */
    private fun coverGoogleHomeInFront() {
        if (!homeKey || googleChosen || profileChooser || SystemClock.elapsedRealtime() < profileSwitchUntil) return
        val front = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
        if (front == GoogleTv.LAUNCHERX || front == Fusion.FIRE_LAUNCHER || front == Fusion.FIRE_HOME_STARTER) {
            Log.i(Axon.TAG, "Google home in front after the service connected; showing Axon")
            showAxon(search = false)
        }
    }

    private fun resetHomePress() {
        mainHandler.removeCallbacks(homeHoldRunnable)
        homePress.release()
    }

    private fun resetInput() {
        resetHomePress()
        mainHandler.removeCallbacksAndMessages(null)
    }

    override fun onInterrupt() { resetInput() }

    override fun onUnbind(intent: Intent?): Boolean {
        resetInput()
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        launcher.shutdown()
        typer.cancel()
        try { unregisterReceiver(commands) } catch (_: Exception) {}
        try { unregisterReceiver(homeKeyReceiver) } catch (_: Exception) {}
        resetInput()
        instance = null
        prefs.unregisterOnSharedPreferenceChangeListener(changes)
        super.onDestroy()
    }

    companion object {
        const val HOME_KEY = "homeKey"
        const val ASSIST_KEY = "assistKey"
        private const val BOOT_WINDOW_MS = 180_000L
        private const val HOME_HOLD_MS = 450L
        /** When to look for Google's home after the service connects. */
        private val COVER_CHECKS_MS = longArrayOf(600, 1500, 3000, 6000)
        private const val REBIND_PAUSE_MS = 800L
        /** Pauses between the checks after an update (about 3, 8 and 16 seconds after it). */
        private val REPAIR_CHECKS_MS = longArrayOf(3000, 5000, 8000)

        @Volatile private var instance: KeyRemapService? = null
        @Volatile private var googleChosen = false
        @Volatile private var profileSwitchUntil = 0L
        /** True while (or right after) the profile switcher is showing; the next Google home ends the switch. */
        @Volatile private var profileChooser = false


        const val ACTION_DASHBOARD = "app.axon.launcher.action.DASHBOARD"
        /** Google's voice assistant (Katniss), the default for the remote's mic. */
        private const val GOOGLE_VOICE_SERVICE =
            "com.google.android.katniss/com.google.android.katniss.search.serviceapi.KatnissVoiceInteractionService"
        const val ACTION_ALLOW_GOOGLE = "app.axon.launcher.action.ALLOW_GOOGLE"
        const val ACTION_ALLOW_PROFILE = "app.axon.launcher.action.ALLOW_PROFILE"
        const val ACTION_RELOAD = "app.axon.launcher.action.RELOAD"
        const val ACTION_TYPE_SEARCH = "app.axon.launcher.action.TYPE_SEARCH"
        private const val EXTRA_PACKAGE = "package"
        private const val EXTRA_QUERY = "query"
        private const val EXTRA_ON_SEARCH = "onSearchScreen"
        const val ACTION_PROFILE_SWITCHED = "app.axon.launcher.action.PROFILE_SWITCHED"

        private fun send(context: Context, action: String) = context.sendBroadcast(Intent(action).setPackage(context.packageName))

        /** Whether the service is enabled. It runs in another process, so ask the system. */
        fun isEnabled(context: Context): Boolean {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager ?: return false
            val me = "${context.packageName}/${KeyRemapService::class.java.name}"
            return am.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { it.id == me || it.resolveInfo?.serviceInfo?.let { si -> "${si.packageName}/${si.name}" } == me }
        }

        /** The user opened Google's home on purpose: don't cover it next time. */
        fun allowGoogleHome(context: Context) = send(context, ACTION_ALLOW_GOOGLE)

        /** Lets the profile switcher / account chooser open on top of launcherx without being covered. */
        fun allowProfileSwitch(context: Context) = send(context, ACTION_ALLOW_PROFILE)

        /** Tells the service to reload settings changed in the app process. */
        fun reload(context: Context) = send(context, ACTION_RELOAD)

        /** Asks the service to type [query] into [pkg]'s search. Returns false if the service is off. */
        fun typeSearch(context: Context, pkg: String, query: String, onSearchScreen: Boolean): Boolean {
            if (!isEnabled(context)) return false
            context.sendBroadcast(Intent(ACTION_TYPE_SEARCH).setPackage(context.packageName).putExtra(EXTRA_PACKAGE, pkg).putExtra(EXTRA_QUERY, query).putExtra(EXTRA_ON_SEARCH, onSearchScreen))
            return true
        }

        /** Opens the Google TV dashboard via the service process. */
        fun openDashboard(context: Context): Boolean {
            if (!isEnabled(context)) return false
            send(context, ACTION_DASHBOARD); return true
        }

        /** Opens the quick settings panel (Google TV or Fire TV) the same way the system key does. */
        private fun openDashboard(): Boolean {
            val service = instance ?: return false.also { Log.w(Axon.TAG, "Dashboard: service not connected") }
            try {
                val hud = Intent("com.amazon.device.settings.action.SHOW_HUD").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (service.packageManager.resolveActivity(hud, 0) != null) {
                    service.startActivity(hud)
                    return true
                }
            } catch (_: Exception) {}
            for (action in intArrayOf(GLOBAL_ACTION_NOTIFICATIONS, GLOBAL_ACTION_QUICK_SETTINGS)) {
                val ok = service.performGlobalAction(action)
                Log.i(Axon.TAG, "Dashboard: global action $action → $ok")
                if (ok) return true
            }
            return false
        }

        /**
         * Keeps KeyRemapService and MediaNotificationService enabled in Settings.Secure after updates or
         * force-stops (only works if WRITE_SECURE_SETTINGS was granted via adb).
         */
        /**
         * After an update Android sometimes leaves the service enabled but unbound, so Home stops working. Checks a
         * few times while the system settles and re-enables the service if it's still not bound.
         */
        fun repairAfterUpdate(context: Context) {
            val app = context.applicationContext
            Thread({
                for (delay in REPAIR_CHECKS_MS) {
                    Thread.sleep(delay)
                    if (isEnabled(app)) return@Thread
                    ensureBound(app)
                }
            }, "axon-repair").start()
        }

        fun ensureBound(context: Context) {
            try {
                val cr = context.contentResolver
                // Old versions registered an empty voice service, which broke the mic. Hand it back to Google.
                val axonVoice = "${context.packageName}/${AxonVoiceService::class.java.name}"
                val curVoice = android.provider.Settings.Secure.getString(cr, "voice_interaction_service").orEmpty()
                if (curVoice == axonVoice) {
                    // Use Google's component name directly (package visibility may hide it). Never write an
                    // empty value, or the TV ends up without an assistant.
                    android.provider.Settings.Secure.putString(cr, "voice_interaction_service", GOOGLE_VOICE_SERVICE)
                }

                // The player needs the notification listener, even if the key service is already bound.
                val notifComp = "${context.packageName}/${MediaNotificationService::class.java.name}"
                val curNotif = android.provider.Settings.Secure.getString(cr, "enabled_notification_listeners").orEmpty()
                if (!curNotif.split(':').contains(notifComp)) {
                    val nextNotif = if (curNotif.isBlank()) notifComp else "$curNotif:$notifComp"
                    android.provider.Settings.Secure.putString(cr, "enabled_notification_listeners", nextNotif)
                }

                if (isEnabled(context)) return
                // Home key takeover is off in settings: don't force the service back on.
                val homeKey = context.getSharedPreferences(Axon.PREFS, Context.MODE_PRIVATE).getBoolean(HOME_KEY, true)
                if (!homeKey) return
                val a11yComp = "${context.packageName}/${KeyRemapService::class.java.name}"
                val curA11y = android.provider.Settings.Secure.getString(cr, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                // Only re-add our service, keep the others.
                val withoutAxon = Fusion.serviceList(curA11y, a11yComp, false)
                val withAxon = Fusion.serviceList(curA11y, a11yComp, true)
                // Enabled but not bound (happens after updates): switch it off and on again. The pause matters,
                // the system ignores an off/on in the same moment. Runs off the main thread because of the pause.
                Thread({
                    runCatching {
                        if (curA11y.split(':').contains(a11yComp)) {
                            android.provider.Settings.Secure.putString(cr, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, withoutAxon)
                            Thread.sleep(REBIND_PAUSE_MS)
                        }
                        android.provider.Settings.Secure.putString(cr, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, withAxon)
                        android.provider.Settings.Secure.putInt(cr, android.provider.Settings.Secure.ACCESSIBILITY_ENABLED, 1)
                        Log.i(Axon.TAG, "Key service was not bound; re-enabled it")
                    }.onFailure { Log.w(Axon.TAG, "Could not re-enable the key service", it) }
                }, "axon-rebind").start()
            } catch (_: SecurityException) {
                // No WRITE_SECURE_SETTINGS: the user enables the service manually.
            } catch (_: Exception) {}
        }
    }
}

class AxonVoiceService : android.service.voice.VoiceInteractionService()

class AxonVoiceSessionService : android.service.voice.VoiceInteractionSessionService() {
    override fun onNewSession(args: android.os.Bundle?): android.service.voice.VoiceInteractionSession =
        android.service.voice.VoiceInteractionSession(this)
}

/**
 * Boot and app update. After boot Axon is started (Google's home comes up first). After an update of this app the
 * system restarts its services: the key service covers Google's home once it reconnects, and the media listener
 * is asked to rebind in case the system doesn't do it by itself.
 */
class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        KeyRemapService.ensureBound(context)
        MediaBridge.ensureListener(context)
        if (intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            // The receiver's process may be gone before the checks finish, so keep it alive for them.
            val pending = goAsync()
            KeyRemapService.repairAfterUpdate(context)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ pending.finish() }, 9_000L)
            return
        }
        val homeKey = runCatching {
            context.getSharedPreferences(Axon.PREFS, Context.MODE_PRIVATE).getBoolean(KeyRemapService.HOME_KEY, true)
        }.getOrDefault(true)
        if (!homeKey) return
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(context, HomeActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }.onFailure { Log.w(Axon.TAG, "Could not start the home screen after boot", it) }
    }
}
