package app.axon.launcher.ui

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Whether an accessibility service other than Axon's own is on (see [rememberAccessibilityInUse]). */
val LocalAccessibilityInUse = staticCompositionLocalOf { true }

/**
 * Whether an accessibility service other than Axon's own (TalkBack, Switch Access, a test) is on.
 *
 * Axon's Home button service is an accessibility service, so Compose would otherwise keep the whole semantics tree
 * up to date for nobody: on the TV that took about a quarter of the main thread while moving the selection.
 */
@Composable
fun rememberAccessibilityInUse(): Boolean {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(AccessibilityManager::class.java) }
    var inUse by remember { mutableStateOf(accessibilityInUse(context, manager)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(manager, lifecycle) {
        val check = { inUse = accessibilityInUse(context, manager) }
        val stateListener = AccessibilityManager.AccessibilityStateChangeListener { check() }
        manager?.addAccessibilityStateChangeListener(stateListener)
        // A service added while Axon's own is already on doesn't change the enabled state.
        val servicesListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AccessibilityManager.AccessibilityServicesStateChangeListener { check() }
                .also { manager?.addAccessibilityServicesStateChangeListener(context.mainExecutor, it) }
        } else null
        // Older Android: check again whenever the launcher comes back.
        val resumeObserver = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) check() }
        lifecycle.addObserver(resumeObserver)
        onDispose {
            manager?.removeAccessibilityStateChangeListener(stateListener)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && servicesListener != null) {
                manager?.removeAccessibilityServicesStateChangeListener(servicesListener)
            }
            lifecycle.removeObserver(resumeObserver)
        }
    }
    return inUse
}

private fun accessibilityInUse(context: Context, manager: AccessibilityManager?): Boolean {
    if (manager == null || !manager.isEnabled) return false
    // Not getEnabledAccessibilityServiceList: with package visibility it leaves out services in packages Axon can't
    // see, TalkBack included. The setting names every enabled service.
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    return enabled.orEmpty().split(':').any {
        val service = ComponentName.unflattenFromString(it)
        service != null && service.packageName != context.packageName
    }
}
