package app.axon.launcher

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.net.Uri
import android.provider.Settings
import android.util.Log

/** Lists, launches and closes apps and HDMI inputs, and stores input names and remote buttons. */
class DeviceCatalog(private val context: Context) {
    private val pm: PackageManager = context.packageManager
    private val prefs = context.getSharedPreferences(Axon.PREFS, Context.MODE_PRIVATE)

    /** Home screen input id -> system input id, filled by [entries]. */
    @Volatile private var systemInputIds: Map<String, String> = emptyMap()

    fun entries(): List<CatalogEntry> {
        val inputs = LauncherCatalog.inputs(ports(), inputNames())
        systemInputIds = inputs.associate { it.entry.appId to it.systemId }
        return LauncherCatalog.apps(activities(), context.packageName) + inputs.map { it.entry }
    }

    private fun activities(): List<LauncherCatalog.Activity> = buildList {
        for ((category, tv) in arrayOf(Intent.CATEGORY_LEANBACK_LAUNCHER to true, Intent.CATEGORY_LAUNCHER to false)) {
            for (found in pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)) {
                val info = found.activityInfo
                val preinstalled = info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
                add(LauncherCatalog.Activity(info.packageName, found.loadLabel(pm)?.toString() ?: info.packageName, tv, preinstalled))
            }
        }
    }

    private fun ports(): List<LauncherCatalog.Port> {
        val tvInputs = context.getSystemService(TvInputManager::class.java) ?: return emptyList()
        return runCatching {
            tvInputs.tvInputList.map { info ->
                val label = info.loadCustomLabel(context)?.toString()?.ifBlank { null } ?: info.loadLabel(context)?.toString().orEmpty()
                LauncherCatalog.Port(info.id, info.type, label, info.parentId)
            }
        }.onFailure { Log.w(Axon.TAG, "TV inputs unavailable", it) }.getOrDefault(emptyList())
    }

    /** Custom input names, keyed by home screen input id. */
    fun inputNames(): Map<String, String> =
        prefs.all.mapNotNull { (key, value) -> if (key.startsWith(INPUT_NAME)) key.removePrefix(INPUT_NAME) to value.toString() else null }.toMap()

    fun saveInputNames(names: Map<String, String>) {
        val edit = prefs.edit()
        for ((id, name) in names) if (name.isBlank()) edit.remove(INPUT_NAME + id) else edit.putString(INPUT_NAME + id, name.trim())
        edit.apply()
    }

    /** Remote button mapping used by the key service: keycode -> app or input id. */
    fun buttons(): Map<Int, String> = RemoteButtons.fromJson(prefs.getString(BUTTONS, null))

    fun saveButtons(buttons: Map<Int, String>) {
        prefs.edit().putString(BUTTONS, RemoteButtons.toJson(buttons)).commit()
        KeyRemapService.reload(context)
    }

    /** Launches an app or switches to an input. Returns "" on success, otherwise an error for the log. */
    fun launch(appId: String): String {
        val intent = if (LauncherCatalog.isInput(appId)) {
            val systemId = systemInputIds[appId] ?: entries().let { systemInputIds[appId] } ?: return "This input is not available."
            Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(systemId))
        } else {
            pm.getLeanbackLaunchIntentForPackage(appId) ?: pm.getLaunchIntentForPackage(appId) ?: return "This app is not installed."
        }
        return start(intent)
    }

    /** Kills the app's background processes. Launchers aren't allowed to force-stop other apps. */
    fun close(appId: String): String = when {
        LauncherCatalog.isInput(appId) -> "Inputs can't be closed."
        appId == context.packageName -> ""
        else -> runCatching {
            pm.getPackageInfo(appId, 0)
            context.getSystemService(ActivityManager::class.java).killBackgroundProcesses(appId)
            ""
        }.getOrElse { if (it is PackageManager.NameNotFoundException) "This app is not installed." else "The TV could not close the app." }
    }

    fun openAccessibilitySettings(): String = start(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    /**
     * Android's page for the player's notification access: the launcher's own switch where the system has one,
     * otherwise the list of all apps. Null if this device has neither (many TVs: set it over ADB instead).
     */
    fun mediaAccessIntent(): Intent? {
        val component = android.content.ComponentName(context, MediaNotificationService::class.java)
        val detail = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
        } else null
        return listOfNotNull(detail, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            .firstOrNull { it.resolveActivity(pm) != null }
    }

    fun openMediaAccessSettings(): String = mediaAccessIntent()?.let { start(it) } ?: "Notification access can't be opened on this device."

    fun openAppInfo(appId: String): String = start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", appId, null)))

    fun uninstall(appId: String): String = start(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", appId, null)))

    /** Opens another installed launcher (Projectivy if present), or the system home settings. */
    fun openPreviousLauncher(): String {
        val others = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo }
            .filterNot { it.packageName == context.packageName || it.packageName == GoogleTv.LAUNCHERX || it.packageName in SETUP_HOMES }
        val pick = others.find { it.packageName == PROJECTIVY } ?: others.firstOrNull()
            ?: return start(Intent(Settings.ACTION_HOME_SETTINGS))
        return start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClassName(pick.packageName, pick.name))
    }

    private fun start(intent: Intent): String = runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        ""
    }.getOrElse { Log.w(Axon.TAG, "Could not start ${intent.action} ${intent.`package` ?: ""}", it); "The TV could not open this." }

    companion object {
        const val BUTTONS = "remoteButtons"
        private const val INPUT_NAME = "inputName/"
        private const val PROJECTIVY = "com.spocky.projengmenu"
        /** HOME handlers that are setup wizards or factory tools, not real launchers. */
        private val SETUP_HOMES = setOf(
            "com.android.tv.settings", "com.android.settings", "com.duokan.factorytest",
            "com.google.android.tungsten.setupwraith", "com.amazon.firehomestarter", "com.amazon.tv.settings.v2",
        )
    }
}
