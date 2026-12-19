package app.axon.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.axon.launcher.AppArt
import app.axon.launcher.CatalogEntry
import app.axon.launcher.UiSounds

@Composable
fun LauncherApp(
    state: LauncherState,
    appArt: AppArt,
    sounds: UiSounds,
    onLaunchEntry: (CatalogEntry) -> Unit,
    onOpenOptions: (CatalogEntry) -> Unit,
    onCloseOverlay: () -> Unit,
    onCloseApp: (CatalogEntry) -> Unit,
    onAppInfo: (CatalogEntry) -> Unit,
    onMoveToFront: (CatalogEntry) -> Unit,
    onUninstall: (CatalogEntry) -> Unit,
    onStartRenameInput: (CatalogEntry) -> Unit,
    onSaveInputName: (CatalogEntry, String) -> Unit,
    onOpenTmdbKey: () -> Unit,
    /** Stores the TMDB key ("" removes it); true when it came from the settings. */
    onSaveTmdbKey: (String, Boolean) -> Unit,
    onOpenAllApps: () -> Unit,
    onBackToHome: () -> Unit,
    onToggleAllAppsSort: () -> Unit,
    onSystemAction: (SystemAction) -> Unit,
    onOpenProfiles: () -> Unit,
    onSelectProfile: (ProfileUi) -> Unit,
    onOpenGoogleProfiles: () -> Unit,
    onManageAccounts: () -> Unit,
    onOpenTvSettings: () -> Unit,
    /** Search inside one app: (app id, query). */
    onSearch: (String, String) -> Unit,
    onVoiceSearch: () -> Unit,
    contentSearch: app.axon.launcher.ContentSearch,
    onOpenOffer: (app.axon.launcher.ContentTitle, app.axon.launcher.ContentOffer) -> Unit,
    onRememberSearch: (String) -> Unit,
    onClearSearchHistory: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleSounds: () -> Unit,
    onToggleWeather: () -> Unit,
    onToggleHomeKey: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenPreviousLauncher: () -> Unit,
    onAnswerHomeButton: (open: Boolean) -> Unit,
    onAnswerMediaAccess: (open: Boolean) -> Unit,
    onMediaAction: (String) -> Unit,
    onCheckPermissions: () -> Unit,
    onInstallUpdate: () -> Unit,
    onPostponeUpdate: () -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenUpdate: () -> Unit,
    onDeveloperAction: (String) -> Unit,
    onToggleHomeMode: () -> Unit,
    onAddToHome: (CatalogEntry) -> Unit,
    onRemoveFromHome: (CatalogEntry) -> Unit,
    onToggleHidden: (CatalogEntry) -> Unit,
    onStartMoving: (CatalogEntry) -> Unit,
    onMoveBy: (Int) -> Unit,
    onFinishMoving: () -> Unit,
) {
    // Back: ends edit mode, then closes overlays, then closes all apps; does nothing on the home screen.
    val searchBridge = remember { SearchBridge() }
    val back: () -> Unit = {
        when {
            state.movingAppId != null -> {
                sounds.playBack()
                onFinishMoving()
            }
            state.overlay != Overlay.None -> {
                sounds.playBack()
                onCloseOverlay()
            }
            state.screen == Screen.ALL_APPS -> {
                sounds.playBack()
                onBackToHome()
            }
            else -> {
                // On the home screen, Back intentionally does nothing.
            }
        }
    }
    BackHandler(enabled = true, onBack = back)

    val density = LocalDensity.current
    // Without TalkBack or another accessibility service, Compose needn't keep the semantics tree up to date.
    val accessibility = rememberAccessibilityInUse()
    // Developer tools: right-to-left layout and a larger text size without changing the system settings.
    CompositionLocalProvider(
        LocalAccessibilityInUse provides accessibility,
        LocalLayoutDirection provides if (state.dev.rtl) LayoutDirection.Rtl else LocalLayoutDirection.current,
        LocalDensity provides Density(density.density, density.fontScale * state.dev.fontScale),
        // Touch: a tap beside a panel or dialog does what Back does.
        LocalDismiss provides back,
    ) {
    LauncherTheme(mode = state.themeMode, accent = state.accent) {
        val motion = MaterialTheme.motionScheme
        val revealSpec = motion.defaultSpatialSpec<Float>()
        val tileColor = MaterialTheme.colorScheme.surfaceContainerHigh
        val homeSelection = remember { HomeSelection() }
    TraceRecompose("LauncherApp")
        val allAppsAnchor = remember { mutableStateOf(Rect.Zero) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .then(if (accessibility) Modifier else Modifier.clearAndSetSemantics { }),
        ) {
            // Container transform: all apps grows out of its tile while the home screen recedes. Both stay
            // composed (all apps is hidden and not focusable when closed), so the animation starts without a stall.
            val shown = animateFloatAsState(
                targetValue = if (state.screen == Screen.ALL_APPS) 1f else 0f,
                animationSpec = revealSpec,
                label = "reveal",
            )
            HomeScreen(
                state = state,
                appArt = appArt,
                sounds = sounds,
                onLaunchEntry = onLaunchEntry,
                onOpenOptions = onOpenOptions,
                onOpenAllApps = onOpenAllApps,
                onSystemAction = onSystemAction,
                onOpenProfiles = onOpenProfiles,
                onMediaAction = onMediaAction,
                selection = homeSelection,
                searchBridge = searchBridge,
                onAllAppsBounds = { allAppsAnchor.value = it },
                onMoveBy = onMoveBy,
                onFinishMoving = onFinishMoving,
                modifier = Modifier
                    .graphicsLayer { val s = 0.95f + 0.05f * (1f - shown.value.coerceIn(0f, 1f)); scaleX = s; scaleY = s }
                    // Completely covered by all apps: skip drawing.
                    .drawWithContent { if (shown.value < 0.999f) drawContent() },
            )
            // Kept while the launcher is visible, released when another app is in front.
            if (state.visible || state.screen == Screen.ALL_APPS) AllAppsScreen(
                allEntries = state.allEntries,
                lastUsed = state.lastUsed,
                sort = state.allAppsSort,
                hidden = state.hidden,
                runningAppId = state.runningAppId,
                batteries = state.batteries,
                noOverlay = state.overlay == Overlay.None,
                appArt = appArt,
                sounds = sounds,
                onToggleSort = onToggleAllAppsSort,
                onLaunchEntry = onLaunchEntry,
                onOpenOptions = onOpenOptions,
                active = state.screen == Screen.ALL_APPS,
                modifier = Modifier
                    // Closed, it stays composed but invisible: touches go through to the home screen.
                    .graphicsLayer { clip = true; shape = if (state.screen == Screen.ALL_APPS) RectangleShape else NoTouchShape }
                    // Closed, TalkBack doesn't see it either.
                    .then(if (state.screen == Screen.ALL_APPS) Modifier else Modifier.clearAndSetSemantics { })
                    .revealFrom(allAppsAnchor, shown, tileColor),
            )

            // App options panel (hold OK on a tile)
            OptionsSidePanel(
                entry = (state.overlay as? Overlay.Options)?.entry,
                homeMode = state.homeMode,
                fromHome = state.screen == Screen.HOME,
                pinned = state.pinned,
                hidden = state.hidden,
                sounds = sounds,
                onOpen = onLaunchEntry,
                onAddToHome = onAddToHome,
                onRemoveFromHome = onRemoveFromHome,
                onStartMoving = onStartMoving,
                onCloseApp = onCloseApp,
                onAppInfo = onAppInfo,
                onMoveToFront = onMoveToFront,
                onUninstall = onUninstall,
                onRenameInput = onStartRenameInput,
                onToggleHidden = onToggleHidden,
            )

            // Rename HDMI input
            val renameTarget = (state.overlay as? Overlay.RenameInput)?.entry
            if (renameTarget != null) {
                RenameInputDialog(
                    entry = renameTarget,
                    sounds = sounds,
                    onSave = { newName -> onSaveInputName(renameTarget, newName) },
                    onCancel = {
                        sounds.playBack()
                        onCloseOverlay()
                    },
                )
            }

            // TMDB key, from the settings
            if (state.overlay == Overlay.TmdbKey) {
                TmdbKeyDialog(
                    keySet = state.tmdbKeySet,
                    sounds = sounds,
                    onSave = { onSaveTmdbKey(it, true) },
                    onCancel = { sounds.playBack(); onSystemAction(SystemAction.SETTINGS) },
                )
            }

            // HDMI input chooser
            if (state.overlay == Overlay.Inputs) {
                InputsDialog(
                    inputs = state.inputs,
                    sounds = sounds,
                    onSelect = onLaunchEntry,
                    onDismiss = {
                        sounds.playBack()
                        onCloseOverlay()
                    },
                )
            }

            // Settings panel
            SettingsSidePanel(
                visible = state.overlay == Overlay.Settings,
                themeMode = state.themeMode,
                soundsEnabled = state.soundsEnabled,
                weatherEnabled = state.weatherEnabled,
                homeKeyEnabled = state.homeKeyEnabled,
                serviceEnabled = state.serviceEnabled,
                homeMode = state.homeMode,
                sounds = sounds,
                onOpenTvSettings = onOpenTvSettings,
                onToggleHomeMode = onToggleHomeMode,
                onToggleTheme = onToggleTheme,
                onToggleSounds = onToggleSounds,
                onToggleWeather = onToggleWeather,
                onToggleHomeKey = onToggleHomeKey,
                onOpenAccessibility = onOpenAccessibility,
                onOpenPreviousLauncher = onOpenPreviousLauncher,
                onCheckPermissions = onCheckPermissions,
                update = state.update,
                updateCheck = state.updateCheck,
                onInstallUpdate = onOpenUpdate,
                onOpenAbout = { onDeveloperAction("about") },
                accent = state.accent,
                onCycleAccent = { onDeveloperAction("cycleAccent") },
                onCheckUpdate = onCheckUpdate,
                tmdbKeySet = state.tmdbKeySet,
                onOpenTmdbKey = onOpenTmdbKey,
            )

            ProfileSwitcherOverlay(
                visible = state.overlay == Overlay.ProfileSwitcher,
                activeProfile = state.profile,
                profiles = state.profiles,
                appArt = appArt,
                sounds = sounds,
                onSelectProfile = onSelectProfile,
                onOpenGoogleProfiles = onOpenGoogleProfiles,
                onManageAccounts = onManageAccounts,
            )

            SearchScreen(
                visible = state.overlay == Overlay.Search,
                apps = state.allEntries,
                targets = state.searchTargets,
                history = state.searchHistory,
                onRemember = onRememberSearch,
                onClearHistory = onClearSearchHistory,
                appArt = appArt,
                contentSearch = contentSearch,
                bridge = searchBridge,
                spoken = state.spokenSeq to state.spokenQuery,
                batteries = state.batteries,
                sounds = sounds,
                onSearchIn = onSearch,
                onOpenOffer = onOpenOffer,
                onLaunchApp = onLaunchEntry,
                onVoice = onVoiceSearch,
                onSaveKey = { onSaveTmdbKey(it, false) },
            )

            if (state.overlay == Overlay.HomeButtonPrompt) {
                HomeButtonDialog(sounds = sounds, onOpen = { onAnswerHomeButton(true) }, onLater = { onAnswerHomeButton(false) })
            }
            if (state.overlay == Overlay.MediaAccessPrompt) {
                MediaAccessDialog(sounds = sounds, onOpen = { onAnswerMediaAccess(true) }, onLater = { onAnswerMediaAccess(false) })
            }

            // Fullscreen update window, above everything else.
            UpdateScreen(
                visible = state.overlay == Overlay.UpdatePrompt,
                update = state.update,
                updating = state.updating,
                progress = state.updateProgress,
                sounds = sounds,
                onInstall = onInstallUpdate,
                onLater = onPostponeUpdate,
            )

            AboutPanel(
                visible = state.overlay == Overlay.About,
                developer = state.developer,
                sounds = sounds,
                onVersionTap = { onDeveloperAction("aboutTap") },
                onOpenDeveloper = { onDeveloperAction("open") },
            )

            DeveloperPanel(
                visible = state.overlay == Overlay.Developer,
                state = state,
                sounds = sounds,
                onAction = onDeveloperAction,
            )

            ProfileSwitchTransition(
                profile = state.switchingProfile,
                appArt = appArt,
            )

            DevOverlays(state.dev, state.keyLog)
        }
    }
    }
}
