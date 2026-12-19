package app.axon.launcher.ui

import app.axon.launcher.R
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DeveloperMode
import app.axon.launcher.DevOverrides
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsInputHdmi
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Dashboard
import app.axon.launcher.HomeMode
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.axon.launcher.CatalogEntry
import app.axon.launcher.ThemeMode
import app.axon.launcher.UiSounds

/** Side panel shape: extra-large corners on the side facing the screen. */
@Composable
private fun panelShape() = MaterialTheme.shapes.extraLarge.copy(topEnd = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))

/** Side panel on the right (surfaceContainerLow) over a scrim. */
@Composable
private fun SidePanel(visible: Boolean, width: androidx.compose.ui.unit.Dp, content: @Composable ColumnScope.() -> Unit) {
    Scrim(visible = visible)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        AnimatedVisibility(visible = visible, enter = panelEnter(), exit = panelExit()) {
            // The panel owns focus while open: grab it if it was left on the home screen, and keep it inside
            // (Back closes the panel).
            val group = remember { FocusRequester() }
            var inside by remember { mutableStateOf(false) }
            LaunchedEffect(inside) {
                if (!inside) {
                    withFrameNanos { }
                    runCatching { group.requestFocus() }
                }
            }
            Surface(
                shape = panelShape(),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(width)
                    .focusRequester(group)
                    .onFocusChanged { inside = it.hasFocus }
                    .focusProperties { onExit = { cancelFocusChange() } }
                    .focusGroup(),
            ) {
                // Scroll with focus so items below the edge are reachable.
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                ) { content() }
            }
        }
    }
}

@Composable
private fun PanelHeader(title: String, subtitle: String? = null) {
    Text(text = title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (subtitle != null) {
        Spacer(Modifier.height(4.dp))
        Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(16.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(Modifier.height(12.dp))
}

/** One item in a panel or dialog (ListItem). Focus fills it with primaryContainer; [trailing] holds a switch or value. */
@Composable
private fun ActionItem(
    label: String,
    icon: ImageVector,
    sounds: UiSounds,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    danger: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    /** Replaces the icon, e.g. with a drawn flag. */
    leading: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) sounds.playMove() }
    val content = when {
        focused && danger -> scheme.onErrorContainer
        focused -> scheme.onPrimaryContainer
        danger -> scheme.error
        else -> scheme.onSurface
    }
    ListItem(
        headlineContent = { Text(label, style = MaterialTheme.typography.titleMedium) },
        supportingContent = supporting?.let { { Text(it, style = MaterialTheme.typography.bodyMedium) } },
        leadingContent = leading ?: { Icon(icon, contentDescription = null) },
        trailingContent = trailing,
        colors = ListItemDefaults.colors(
            containerColor = when {
                focused && danger -> scheme.errorContainer
                focused -> scheme.primaryContainer
                else -> androidx.compose.ui.graphics.Color.Transparent
            },
            headlineColor = content,
            leadingIconColor = content,
            supportingColor = if (focused) content else scheme.onSurfaceVariant,
            trailingIconColor = content,
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .ignoreForeignOkPress()
            .clickable(interactionSource = interaction, indication = null) { sounds.playSelect(); onClick() },
    )
}

/**
 * Items only react to an OK press that started on them. Options open while OK is still held on a tile, and the
 * rest of that press must not trigger the first item.
 */
@Composable
internal fun Modifier.ignoreForeignOkPress(): Modifier {
    var pressStartedHere by remember { mutableStateOf(false) }
    return onPreviewKeyEvent { e ->
        if (e.key !in OK_KEYS) return@onPreviewKeyEvent false
        when {
            e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 -> { pressStartedHere = true; false }
            e.type == KeyEventType.KeyDown -> !pressStartedHere
            e.type == KeyEventType.KeyUp -> { val foreign = !pressStartedHere; pressStartedHere = false; foreign }
            else -> false
        }
    }
}

/** Tile options (hold OK), shown as a side panel. */
@Composable
fun OptionsSidePanel(
    entry: CatalogEntry?,
    homeMode: HomeMode,
    fromHome: Boolean,
    pinned: List<String>,
    hidden: List<String>,
    sounds: UiSounds,
    onOpen: (CatalogEntry) -> Unit,
    onAddToHome: (CatalogEntry) -> Unit,
    onRemoveFromHome: (CatalogEntry) -> Unit,
    onStartMoving: (CatalogEntry) -> Unit,
    onCloseApp: (CatalogEntry) -> Unit,
    onAppInfo: (CatalogEntry) -> Unit,
    onMoveToFront: (CatalogEntry) -> Unit,
    onUninstall: (CatalogEntry) -> Unit,
    onRenameInput: (CatalogEntry) -> Unit,
    onToggleHidden: (CatalogEntry) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    var last by remember { mutableStateOf<CatalogEntry?>(null) }
    if (entry != null) last = entry
    SidePanel(visible = entry != null, width = 380.dp) {
        val target = last ?: return@SidePanel
        LaunchedEffect(target.appId, entry != null) { if (entry != null) runCatching { firstFocus.requestFocus() } }
        PanelHeader(target.name, if (target.kind == "input") stringResource(R.string.opt_hdmi_input) else stringResource(R.string.opt_app_options))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionItem(stringResource(R.string.act_open), Icons.Rounded.PlayArrow, sounds, { onOpen(target) }, Modifier.focusRequester(firstFocus))
            val isHidden = target.kind != "input" && target.appId in hidden
            // Custom layout: move on the home row, add from all apps, remove from either (not for hidden apps).
            if (homeMode == HomeMode.CLASSIC && !isHidden) {
                val onHome = target.appId in pinned
                if (fromHome && onHome) ActionItem(stringResource(R.string.act_move), Icons.Rounded.SwapHoriz, sounds, { onStartMoving(target) })
                if (onHome) ActionItem(stringResource(R.string.opt_remove_home), Icons.Rounded.RemoveCircleOutline, sounds, { onRemoveFromHome(target) })
                else ActionItem(stringResource(R.string.opt_add_home), Icons.Rounded.AddCircleOutline, sounds, { onAddToHome(target) })
            }
            if (target.kind == "input") {
                ActionItem(stringResource(R.string.opt_rename), Icons.Rounded.Edit, sounds, { onRenameInput(target) })
            } else {
                ActionItem(stringResource(R.string.act_close), Icons.Rounded.Close, sounds, { onCloseApp(target) })
                ActionItem(stringResource(R.string.opt_app_info), Icons.Rounded.Info, sounds, { onAppInfo(target) })
                if (isHidden) ActionItem(stringResource(R.string.opt_unhide), Icons.Rounded.Visibility, sounds, { onToggleHidden(target) })
                else ActionItem(stringResource(R.string.opt_hide), Icons.Rounded.VisibilityOff, sounds, { onToggleHidden(target) })
                if (homeMode == HomeMode.RECENT) ActionItem(stringResource(R.string.opt_move_first), Icons.Rounded.VerticalAlignTop, sounds, { onMoveToFront(target) })
                ActionItem(stringResource(R.string.opt_uninstall), Icons.Rounded.DeleteOutline, sounds, { onUninstall(target) }, danger = true)
            }
        }
    }
}

/** Rename an HDMI input (AlertDialog with a text field). */
@Composable
fun RenameInputDialog(
    entry: CatalogEntry,
    sounds: UiSounds,
    onSave: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var text by remember(entry.appId) { mutableStateOf(entry.name) }
    val saveFocus = remember { FocusRequester() }
    LaunchedEffect(entry.appId) { runCatching { saveFocus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
        title = { Text(stringResource(R.string.rename_input)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(40) },
                singleLine = true,
                label = { Text(stringResource(R.string.sort_name)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { sounds.playSelect(); onSave(text.trim()) }, modifier = Modifier.focusRequester(saveFocus)) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Enter the TMDB key for movies and shows in the search (a read access token or an API key from themoviedb.org →
 * Settings → API), or remove it. The field starts empty; the key is never shown again once saved.
 */
@Composable
fun TmdbKeyDialog(
    keySet: Boolean,
    sounds: UiSounds,
    onSave: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val fieldFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fieldFocus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(Icons.Rounded.Key, contentDescription = null) },
        title = { Text(stringResource(R.string.tmdb_key_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(if (keySet) R.string.tmdb_key_dialog_set else R.string.tmdb_key_dialog_text))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filterNot(Char::isWhitespace).take(400) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.tmdb_key_hint)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                    modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus),
                )
            }
        },
        confirmButton = {
            Button(onClick = { sounds.playSelect(); onSave(text) }, enabled = text.length >= 20) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (keySet) TextButton(onClick = { sounds.playBack(); onSave("") }) { Text(stringResource(R.string.tmdb_key_remove)) }
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** Inputs button: dialog listing the HDMI inputs. */
@Composable
fun InputsDialog(
    inputs: List<CatalogEntry>,
    sounds: UiSounds,
    onSelect: (CatalogEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(inputs.size) { runCatching { firstFocus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.SettingsInputHdmi, contentDescription = null) },
        title = { Text(stringResource(R.string.hdmi_inputs)) },
        text = {
            if (inputs.isEmpty()) {
                Text(stringResource(R.string.hdmi_none))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    inputs.forEachIndexed { i, input ->
                        ActionItem(
                            input.name, Icons.Rounded.SettingsInputHdmi, sounds, { onSelect(input) },
                            if (i == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = if (inputs.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier) { Text(stringResource(R.string.act_close)) }
        },
    )
}

/** Settings panel: TV settings and the launcher's own settings. */
@Composable
fun SettingsSidePanel(
    visible: Boolean,
    themeMode: ThemeMode,
    soundsEnabled: Boolean,
    weatherEnabled: Boolean,
    homeKeyEnabled: Boolean,
    serviceEnabled: Boolean,
    homeMode: HomeMode,
    sounds: UiSounds,
    onOpenTvSettings: () -> Unit,
    onToggleHomeMode: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleSounds: () -> Unit,
    onToggleWeather: () -> Unit,
    onToggleHomeKey: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenPreviousLauncher: () -> Unit,
    onCheckPermissions: () -> Unit,
    update: app.axon.launcher.UpdateInfo? = null,
    updateCheck: UpdateCheck = UpdateCheck.IDLE,
    onInstallUpdate: () -> Unit = {},
    onCheckUpdate: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    accent: app.axon.launcher.Accent = app.axon.launcher.Accent.CYAN,
    onCycleAccent: () -> Unit = {},
    tmdbKeySet: Boolean = false,
    onOpenTmdbKey: () -> Unit = {},
) {
    val firstFocus = remember { FocusRequester() }
    SidePanel(visible = visible, width = 440.dp) {
        LaunchedEffect(visible) { if (visible) runCatching { firstFocus.requestFocus() } }
        PanelHeader(stringResource(R.string.sys_settings))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionItem(
                stringResource(R.string.set_tv), Icons.Rounded.Settings, sounds, onOpenTvSettings, Modifier.focusRequester(firstFocus),
                supporting = stringResource(R.string.set_tv_sub),
            )
            ActionItem(
                stringResource(R.string.set_layout), Icons.Rounded.Dashboard, sounds, onToggleHomeMode,
                supporting = if (homeMode == HomeMode.CLASSIC) stringResource(R.string.set_layout_on) else stringResource(R.string.set_layout_off),
                trailing = { Switch(checked = homeMode == HomeMode.CLASSIC, onCheckedChange = null) },
            )
            ActionItem(
                stringResource(R.string.set_dark), Icons.Rounded.DarkMode, sounds, onToggleTheme,
                trailing = { Switch(checked = themeMode == ThemeMode.DARK, onCheckedChange = null) },
            )
            // Each press moves to the next accent colour; the dot shows the current one.
            ActionItem(
                stringResource(R.string.accent_title), Icons.Rounded.Palette, sounds, onCycleAccent,
                supporting = stringResource(accent.label),
                trailing = {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                },
            )
            ActionItem(
                stringResource(R.string.set_weather), Icons.Rounded.WbSunny, sounds, onToggleWeather,
                supporting = stringResource(R.string.set_weather_sub),
                trailing = { Switch(checked = weatherEnabled, onCheckedChange = null) },
            )
            ActionItem(
                stringResource(R.string.tmdb_key_title), Icons.Rounded.Key, sounds, onOpenTmdbKey,
                supporting = stringResource(if (tmdbKeySet) R.string.tmdb_key_set else R.string.tmdb_key_unset),
            )
            ActionItem(
                stringResource(R.string.set_sounds), Icons.Rounded.VolumeUp, sounds, onToggleSounds,
                trailing = { Switch(checked = soundsEnabled, onCheckedChange = null) },
            )
            ActionItem(
                stringResource(R.string.set_home_key), Icons.Rounded.Home, sounds,
                if (!serviceEnabled) onOpenAccessibility else onToggleHomeKey,
                supporting = if (!serviceEnabled) stringResource(R.string.set_home_key_sub) else null,
                trailing = { Switch(checked = serviceEnabled && homeKeyEnabled, onCheckedChange = null, enabled = serviceEnabled) },
            )
            if (!serviceEnabled) {
                ActionItem(stringResource(R.string.set_open_a11y), Icons.Rounded.AccessibilityNew, sounds, onOpenAccessibility)
            }
            ActionItem(
                stringResource(R.string.set_permissions), Icons.Rounded.VerifiedUser, sounds, onCheckPermissions,
                supporting = stringResource(R.string.set_permissions_sub),
            )
            ActionItem(stringResource(R.string.set_previous), Icons.Rounded.Launch, sounds, onOpenPreviousLauncher)
            // Always here: installs a known update, otherwise checks GitHub right now.
            val version = app.axon.launcher.BuildConfig.VERSION_NAME
            // One item whose text and action change, so focus stays on it when a check finds an update.
            ActionItem(
                if (update != null) stringResource(R.string.update_settings, update.version) else stringResource(R.string.update_check),
                Icons.Rounded.SystemUpdate, sounds,
                if (update != null) onInstallUpdate else onCheckUpdate,
                supporting = when {
                    update != null -> stringResource(R.string.update_settings_sub)
                    updateCheck == UpdateCheck.CHECKING -> stringResource(R.string.update_checking)
                    updateCheck == UpdateCheck.FAILED -> stringResource(R.string.update_check_failed)
                    else -> stringResource(R.string.update_up_to_date, version)
                },
            )
            ActionItem(
                stringResource(R.string.about_title), Icons.Rounded.Info, sounds, onOpenAbout,
                supporting = stringResource(R.string.about_version, version, app.axon.launcher.BuildConfig.VERSION_CODE),
            )
        }
    }
}

/** Explains the Home button service and opens the right settings page (accessibility has no permission dialog). */
@Composable
fun HomeButtonDialog(sounds: UiSounds, onOpen: () -> Unit, onLater: () -> Unit) {
    val openFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { openFocus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onLater,
        icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
        title = { Text(stringResource(R.string.set_home_key)) },
        text = {
            Text(
                stringResource(R.string.homekey_text),
            )
        },
        confirmButton = {
            Button(onClick = { sounds.playSelect(); onOpen() }, modifier = Modifier.focusRequester(openFocus)) { Text(stringResource(R.string.open_settings)) }
        },
        dismissButton = { TextButton(onClick = onLater) { Text(stringResource(R.string.later)) } },
    )
}

/** First start on any device: the player needs notification access to see what other apps are playing. */
@Composable
fun MediaAccessDialog(sounds: UiSounds, onOpen: () -> Unit, onLater: () -> Unit) {
    val openFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { openFocus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onLater,
        icon = { Icon(androidx.compose.material.icons.Icons.Rounded.MusicNote, contentDescription = null) },
        title = { Text(stringResource(R.string.media_access_title)) },
        text = { Text(stringResource(R.string.media_access_text)) },
        confirmButton = {
            Button(onClick = { sounds.playSelect(); onOpen() }, modifier = Modifier.focusRequester(openFocus)) { Text(stringResource(R.string.open_settings)) }
        },
        dismissButton = { TextButton(onClick = onLater) { Text(stringResource(R.string.later)) } },
    )
}

/** About: version (press five times quickly for the developer menu), credits and licenses. */
@Composable
fun AboutPanel(
    visible: Boolean,
    developer: Boolean,
    sounds: UiSounds,
    onVersionTap: () -> Unit,
    onOpenDeveloper: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    val version = app.axon.launcher.BuildConfig.VERSION_NAME
    var showQr by remember { mutableStateOf(false) }
    if (!visible) showQr = false
    if (showQr) SourceCodeQrDialog(sounds) { showQr = false }
    SidePanel(visible = visible, width = 480.dp) {
        LaunchedEffect(visible) { if (visible) runCatching { firstFocus.requestFocus() } }
        PanelHeader(stringResource(R.string.about_title))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Like the build number in Android: five quick presses unlock the developer menu.
            ActionItem(
                "Axon Launcher", Icons.Rounded.Info, sounds, onVersionTap, Modifier.focusRequester(firstFocus),
                supporting = stringResource(R.string.about_version, version, app.axon.launcher.BuildConfig.VERSION_CODE),
            )
            ActionItem(
                stringResource(R.string.about_made_by, "Felix Beckmann"), Icons.Rounded.Person, sounds, {},
                supporting = "axon05 · github.com/axon05",
                leading = { PrideFlag() },
            )
            // Shows a QR code to open the source code on a phone.
            ActionItem(
                stringResource(R.string.about_source), Icons.Rounded.Code, sounds, { showQr = true },
                supporting = "github.com/axon05/axon-launcher",
                trailing = { Icon(Icons.Rounded.QrCode2, contentDescription = null) },
            )
            if (developer) {
                ActionItem("Developer options", Icons.Rounded.DeveloperMode, sounds, onOpenDeveloper, supporting = "Test data, overlays and simulations")
            }
            DevSection(stringResource(R.string.about_licenses))
            LicenseItem("Axon Launcher", "MIT License · © 2026 Felix Beckmann", sounds)
            LicenseItem("CleanFrame TV", "App and input list, remote buttons · MIT License · Nathan Clark", sounds)
            LicenseItem("Google Sans Flex", "SIL Open Font License 1.1 · Google LLC", sounds)
            LicenseItem("Jetpack Compose, Material 3, AndroidX", "Apache License 2.0 · Google LLC", sounds)
            LicenseItem("Material Symbols", "Apache License 2.0 · Google LLC", sounds)
            // TMDB's terms: name TMDB with this notice, and JustWatch as the source of where to watch.
            LicenseItem(
                "TMDB",
                stringResource(R.string.about_data) + " · " + stringResource(R.string.about_where) + ": JustWatch · " +
                    "This product uses the TMDB API but is not endorsed or certified by TMDB.",
                sounds,
            )
            LicenseItem("Open-Meteo.com", "Weather data · CC BY 4.0", sounds)
            LicenseItem("ipwho.is", "Location for the weather", sounds)
        }
    }
}

@Composable
private fun LicenseItem(name: String, license: String, sounds: UiSounds) {
    ActionItem(name, Icons.Rounded.Description, sounds, {}, supporting = license)
}

/**
 * Developer menu (English only, for developers): build and device facts, then switches for every test tool.
 * The same tools are available over ADB, see docs/DEVELOPERS.md.
 */
@Composable
fun DeveloperPanel(visible: Boolean, state: LauncherState, sounds: UiSounds, onAction: (String) -> Unit) {
    val firstFocus = remember { FocusRequester() }
    val dev = state.dev
    SidePanel(visible = visible, width = 520.dp) {
        LaunchedEffect(visible) { if (visible) runCatching { firstFocus.requestFocus() } }
        PanelHeader("Developer options", "Test values only change what the screen shows")
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DevSection("Status")
            // The menu opens on the status, so it's on screen together with the first test switches.
            DevStatus(state.devInfo, sounds, Modifier.focusRequester(firstFocus))
            DevSection("Test data")
            DevSwitch("Demo view", "Axon profile, 4:20 PM, °C, popular apps", state.demo, sounds) { onAction("demo") }
            DevSwitch("Test accounts", DevOverrides.TEST_NAMES.joinToString(", "), dev.testProfiles != null, sounds) { onAction("testProfiles") }
            DevSwitch("Test media", "Lorem Ipsum in the player", dev.testMedia != null, sounds) { onAction("testMedia") }
            DevSwitch("Test apps", "Adds 20 placeholder apps", dev.testApps > 0, sounds) { onAction("testApps") }
            DevSwitch("Test inputs", "Adds 3 HDMI inputs", dev.testInputs > 0, sounds) { onAction("testInputs") }
            DevSwitch("Test movies", "Public domain films in the search", dev.testTitles, sounds) { onAction("testTitles") }
            DevSwitch("Low remote battery", "Remote at 12 %", dev.remoteBattery != null, sounds) { onAction("lowBattery") }
            DevCycle("Network", dev.network?.name?.lowercase() ?: "real", sounds) { onAction("network") }
            DevSwitch("Fixed clock", "Always 9:41", dev.clock != null, sounds) { onAction("clock") }
            DevSection("Overlays")
            DevSwitch("Alignment grid", "8 dp grid, 48 dp margins", dev.grid, sounds) { onAction("grid") }
            DevSwitch("Frame rate", "Frames per second in the corner", dev.fps, sounds) { onAction("fps") }
            DevSwitch("Key log", "Shows the last remote buttons", dev.keyOverlay, sounds) { onAction("keys") }
            DevSwitch("Right to left", "Mirrored layout for Arabic", dev.rtl, sounds) { onAction("rtl") }
            DevSwitch("Large text", "Text 30 % larger", dev.fontScale > 1f, sounds) { onAction("fontScale") }
            DevSwitch("Progress bar outline", "Tints the bar's own surface", dev.barOutline, sounds) { onAction("barOutline") }
            DevSection("Performance")
            DevCycle("Progress bar", dev.progressBar.label, sounds) { onAction("progressBar") }
            DevSwitch("Network debugging", state.netDebug ?: "Control the launcher from a browser in this network", state.netDebug != null, sounds) { onAction("netDebug") }
            DevSwitch("Diagnostic log", "Recompositions, touches, bar hand-over: adb logcat -s AxonTrace", dev.trace, sounds) { onAction("trace") }
            DevSection("Devkit")
            DevSwitch("Touch", "Tap, hold and swipe on touch screens", dev.touch, sounds) { onAction("touch") }
            DevCycle("Player presses", "${dev.playerPressGap} ms apart", sounds) { onAction("playerPressGap") }
            DevSection("Simulations")
            DevAction("Simulate an update", "The current release with a fake download", sounds) { onAction("simulateUpdate") }
            DevAction("Simulate a failed update check", "As if GitHub can't be reached", sounds) { onAction("simulateUpdateFailure") }
            DevSwitch("Search offline", "The movie search fails", dev.offlineSearch, sounds) { onAction("offlineSearch") }
            DevAction("Simulate loading", "Loading indicator for 10 s with the main thread busy", sounds) { onAction("loading") }
            DevAction("Simulate low memory", "Releases cached artwork", sounds) { onAction("trimMemory") }
            DevAction("Simulate a crash", "The launcher crashes and restarts; the crash is logged", sounds) { onAction("crash") }
            DevSection("Maintenance")
            DevAction("Check for updates now", "Asks GitHub right away", sounds) { onAction("checkUpdate") }
            DevAction("Check TMDB key", "One request to TMDB; the result is in the status", sounds) { onAction("checkTmdb") }
            DevAction("Reconnect services", "Home button service and media listener", sounds) { onAction("rebind") }
            DevAction("Ask for permissions again", "Runs the first-start prompts", sounds) { onAction("permissions") }
            DevAction("Ask for media access", "The notification access prompt for the player", sounds) { onAction("mediaAccess") }
            DevAction("Clear search history", null, sounds) { onAction("clearHistory") }
            DevAction("Reset usage order", "Forgets when apps were last opened", sounds) { onAction("clearUsage") }
            DevAction("Write state to the log", "adb logcat -s AxonLauncher", sounds) { onAction("dumpState") }
            DevAction("Write crash log to the log", "The last ${app.axon.launcher.CrashLog.MAX_CRASHES} crashes, adb logcat -s AxonLauncher", sounds) { onAction("dumpCrashes") }
            DevAction("Clear crash log", null, sounds) { onAction("clearCrashes") }
            DevAction("Turn off all test values", null, sounds) { onAction("resetDev") }
            DevAction("Hide developer options", "Unlock again from About", sounds) { onAction("disable") }
        }
    }
}

/** Build and device facts as one large item. It takes focus like the others but does nothing when pressed. */
@Composable
private fun DevStatus(info: List<Pair<String, String>>, sounds: UiSounds, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) sounds.playMove() }
    Column(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(if (focused) scheme.primaryContainer else scheme.surfaceContainerHigh)
            .focusable(interactionSource = interaction)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for ((label, value) in info) {
            Row(Modifier.fillMaxWidth()) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = if (focused) scheme.onPrimaryContainer else scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text(value, style = MaterialTheme.typography.bodyMedium, color = if (focused) scheme.onPrimaryContainer else scheme.onSurface)
            }
        }
    }
}

@Composable
private fun DevSection(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp),
    )
}

@Composable
private fun DevSwitch(label: String, supporting: String?, checked: Boolean, sounds: UiSounds, modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionItem(label, Icons.Rounded.DeveloperMode, sounds, onClick, modifier, supporting = supporting,
        trailing = { Switch(checked = checked, onCheckedChange = null) })
}

@Composable
private fun DevCycle(label: String, value: String, sounds: UiSounds, onClick: () -> Unit) {
    ActionItem(label, Icons.Rounded.DeveloperMode, sounds, onClick, supporting = "Now: $value (press to change)")
}

@Composable
private fun DevAction(label: String, supporting: String?, sounds: UiSounds, onClick: () -> Unit) {
    ActionItem(label, Icons.Rounded.DeveloperMode, sounds, onClick, supporting = supporting)
}

/** Short status messages (Snackbar, bottom left). */
@Composable
fun StatusToast(message: String?) {
    var last by remember { mutableStateOf("") }
    if (!message.isNullOrBlank()) last = message
    Box(
        modifier = Modifier.fillMaxSize().padding(start = 48.dp, bottom = 24.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        AnimatedVisibility(visible = !message.isNullOrBlank(), enter = popEnter(), exit = popExit()) {
            Snackbar { Text(last) }
        }
    }
}
