package app.axon.launcher.ui

import app.axon.launcher.R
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
import androidx.compose.material.icons.rounded.Info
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
    /** 0..1 fills the item from the left like a progress bar; null for a normal item. */
    progress: Float? = null,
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
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = trailing,
        colors = ListItemDefaults.colors(
            containerColor = when {
                progress != null -> androidx.compose.ui.graphics.Color.Transparent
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
            .then(
                if (progress == null) Modifier
                else Modifier
                    .background(if (focused) scheme.primaryContainer else scheme.surfaceContainerHigh)
                    .drawBehind { drawRect(scheme.primary.copy(alpha = 0.35f), size = size.copy(width = size.width * progress)) },
            )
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
            // Custom layout: move on the home row, add from all apps, remove from either.
            if (homeMode == HomeMode.CLASSIC) {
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
    homeKeyEnabled: Boolean,
    serviceEnabled: Boolean,
    homeMode: HomeMode,
    sounds: UiSounds,
    onOpenTvSettings: () -> Unit,
    onToggleHomeMode: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleSounds: () -> Unit,
    onToggleHomeKey: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenPreviousLauncher: () -> Unit,
    onCheckPermissions: () -> Unit,
    update: app.axon.launcher.UpdateInfo? = null,
    updateCheck: UpdateCheck = UpdateCheck.IDLE,
    updating: Boolean = false,
    updateProgress: Float = 0f,
    onInstallUpdate: () -> Unit = {},
    onCheckUpdate: () -> Unit = {},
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
                progress = if (updating) updateProgress else null,
                supporting = when {
                    updating -> "${stringResource(R.string.update_downloading)} ${(updateProgress * 100).toInt()} %"
                    update != null -> stringResource(R.string.update_settings_sub)
                    updateCheck == UpdateCheck.CHECKING -> stringResource(R.string.update_checking)
                    updateCheck == UpdateCheck.FAILED -> stringResource(R.string.update_check_failed)
                    else -> stringResource(R.string.update_up_to_date, version)
                },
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

/** Offers a newer release with its release notes: install now or later (the settings keep an entry for it). */
@Composable
fun UpdateDialog(
    update: app.axon.launcher.UpdateInfo,
    updating: Boolean,
    progress: Float,
    sounds: UiSounds,
    onInstall: () -> Unit,
    onLater: () -> Unit,
) {
    val installFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { installFocus.requestFocus() } }
    AlertDialog(
        // Only "Later" closes it; Back and taps outside do nothing.
        onDismissRequest = {},
        properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        icon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null) },
        title = { Text(stringResource(R.string.update_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.update_text, update.version), style = MaterialTheme.typography.bodyMedium)
                if (update.notes.isNotBlank()) ReleaseNotesBox(update.notes)
            }
        },
        confirmButton = {
            if (updating) {
                DownloadProgressButton(progress, Modifier.focusRequester(installFocus))
            } else {
                Button(
                    onClick = { sounds.playSelect(); onInstall() },
                    modifier = Modifier.focusRequester(installFocus),
                ) { Text(stringResource(R.string.update_install)) }
            }
        },
        // No way out while downloading.
        dismissButton = { if (!updating) TextButton(onClick = onLater) { Text(stringResource(R.string.later)) } },
        modifier = Modifier.widthIn(max = 640.dp),
    )
}

/** The update button while downloading: a pill that fills from the left with the progress and shows the percentage. */
@Composable
private fun DownloadProgressButton(progress: Float, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val shown by animateFloatAsState(progress, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "download")
    Box(
        modifier
            .heightIn(min = 40.dp)
            .widthIn(min = 200.dp)
            .clip(CircleShape)
            .background(scheme.surfaceContainerHighest)
            .drawBehind { drawRect(scheme.primary, size = size.copy(width = size.width * shown)) }
            .focusable()
            .padding(horizontal = 24.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Text colour follows whichever side of the fill it mostly sits on.
        Text(
            "${stringResource(R.string.update_downloading)} ${(progress * 100).toInt()} %",
            style = MaterialTheme.typography.labelLarge,
            color = if (shown >= 0.5f) scheme.onPrimary else scheme.onSurface,
        )
    }
}

/**
 * Release notes in a rounded box: "# " lines as headings, "• " lines as bullets. Up/down scroll it while it has
 * focus; at the ends focus moves on to the buttons.
 */
@Composable
private fun ReleaseNotesBox(notes: String) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp)
            .clip(MaterialTheme.shapes.large)
            .background(if (focused) scheme.surfaceContainerHighest else scheme.surfaceContainerHigh)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val step = 120f
                when (e.key) {
                    Key.DirectionDown -> if (scroll.value < scroll.maxValue) { scope.launch { scroll.animateScrollBy(step) }; true } else false
                    Key.DirectionUp -> if (scroll.value > 0) { scope.launch { scroll.animateScrollBy(-step) }; true } else false
                    else -> false
                }
            }
            .focusable()
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.update_whats_new), style = type.titleSmall, color = scheme.primary)
        for (line in notes.lines()) {
            when {
                line.isBlank() -> Spacer(Modifier.height(4.dp))
                line.startsWith("# ") -> Text(line.removePrefix("# "), style = type.titleSmall, color = scheme.onSurface)
                line.startsWith("• ") -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("•", style = type.bodyMedium, color = scheme.primary)
                    Text(line.removePrefix("• "), style = type.bodyMedium, color = scheme.onSurfaceVariant)
                }
                else -> Text(line, style = type.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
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
