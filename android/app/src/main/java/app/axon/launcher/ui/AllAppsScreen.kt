@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.axon.launcher.ui

import app.axon.launcher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.foundation.clickable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.focusProperties
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.axon.launcher.AllAppsSort
import app.axon.launcher.AppArt
import app.axon.launcher.AppOrder
import app.axon.launcher.CatalogEntry
import app.axon.launcher.UiSounds

/** All apps and inputs in a grid, with a connected button group for sorting. */
@Composable
fun AllAppsScreen(
    // Only the fields it shows, not the whole state: hidden behind the home screen it would otherwise recompose
    // on every change there, such as each step of moving a tile.
    allEntries: List<CatalogEntry>,
    lastUsed: Map<String, Long>,
    sort: AllAppsSort,
    hidden: List<String>,
    runningAppId: String?,
    batteries: List<app.axon.launcher.DeviceBattery>,
    /** No overlay (options, update) is open over it. */
    noOverlay: Boolean,
    appArt: AppArt,
    sounds: UiSounds,
    onToggleSort: () -> Unit,
    onLaunchEntry: (CatalogEntry) -> Unit,
    onOpenOptions: (CatalogEntry) -> Unit,
    /** Whether all apps is the current screen. While hidden it stays composed but takes no focus. */
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    TraceRecompose("AllAppsScreen")
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val pulse = rememberSelectionColor()
    val labelFade = remember { MotionScheme.standard() }.defaultEffectsSpec<Float>()

    val allSorted = remember(allEntries, lastUsed, sort) {
        AppOrder.sortAllApps(allEntries, lastUsed, sort)
    }
    // Hidden apps sit behind a "Hidden apps" row at the end; it opens and closes with OK.
    val visibleEntries = remember(allSorted, hidden) { AppOrder.withoutHidden(allSorted, hidden) }
    val hiddenEntries = remember(allSorted, hidden) { AppOrder.onlyHidden(allSorted, hidden) }
    var showHidden by remember { mutableStateOf(false) }
    if (hiddenEntries.isEmpty()) showHidden = false
    LaunchedEffect(active) { if (!active) showHidden = false }
    // Tiles in grid order: what the title above the grid names by index.
    val sortedEntries = if (showHidden) visibleEntries + hiddenEntries else visibleEntries

    val firstItemRequester = remember { FocusRequester() }
    var focusedIndex by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()

    // Always start at the top with the first app selected.
    LaunchedEffect(active) {
        if (active) { focusedIndex = 0; gridState.scrollToItem(0) }
    }
    LaunchedEffect(active, noOverlay, sortedEntries.isNotEmpty()) {
        if (active && noOverlay && sortedEntries.isNotEmpty()) {
            withFrameNanos { }
            runCatching { firstItemRequester.requestFocus() }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(scheme.background)) {
        Column(Modifier.fillMaxSize().padding(start = 38.dp, end = 38.dp, top = 28.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(text = stringResource(R.string.all_apps), style = type.headlineMedium, color = scheme.onSurface)
                    Text(text = "${visibleEntries.size}", style = type.titleMedium, color = scheme.onSurfaceVariant)
                }
                // Connected button group: the checked button is fully rounded, the focused one grows a bit.
                Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    SortButton(
                        label = stringResource(R.string.sort_recent),
                        icon = Icons.Rounded.History,
                        checked = sort == AllAppsSort.RECENT,
                        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                        focusable = active,
                        sounds = sounds,
                        onSelect = { if (sort != AllAppsSort.RECENT) onToggleSort() },
                    )
                    SortButton(
                        label = stringResource(R.string.sort_name),
                        icon = Icons.Rounded.SortByAlpha,
                        checked = sort == AllAppsSort.NAME,
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        focusable = active,
                        sounds = sounds,
                        onSelect = { if (sort != AllAppsSort.NAME) onToggleSort() },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Name of the selected app, like on the home screen.
            Box(Modifier.fillMaxWidth().height(36.dp)) {
                val name = if (active) sortedEntries.getOrNull(focusedIndex)?.name.orEmpty() else ""
                AnimatedContent(
                    targetState = name,
                    transitionSpec = { fadeIn(labelFade) togetherWith fadeOut(labelFade) },
                    label = "allAppsTitle",
                ) { text ->
                    Text(text = text, style = type.headlineSmall, color = scheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // Six columns, tight gaps, no labels; the selected tile gets the gradient frame.
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(6),
                // Bottom padding keeps the selected tile above the footer.
                contentPadding = PaddingValues(start = 10.dp, top = 10.dp, end = 10.dp, bottom = FOOTER_HEIGHT + 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                itemsIndexed(items = visibleEntries, key = { _, entry -> entry.appId }) { index, entry ->
                    AppTileCard(
                        entry = entry,
                        appArt = appArt,
                        isRunning = runningAppId == entry.appId,
                        pulse = pulse,
                        tileSize = 132.dp,
                        focusable = active,
                        onClick = { sounds.playSelect(); onLaunchEntry(entry) },
                        onLongClick = { sounds.playMenu(); onOpenOptions(entry) },
                        onFocused = {
                            if (focusedIndex != index) sounds.playMove()
                            focusedIndex = index
                        },
                        modifier = if (index == 0) Modifier.focusRequester(firstItemRequester) else Modifier,
                    )
                }
                if (hiddenEntries.isNotEmpty()) {
                    item(key = "hiddenHeader", span = { GridItemSpan(maxLineSpan) }) {
                        HiddenAppsRow(
                            count = hiddenEntries.size,
                            open = showHidden,
                            focusable = active,
                            sounds = sounds,
                            onFocused = { focusedIndex = -1 },
                            onToggle = { showHidden = !showHidden },
                        )
                    }
                }
                if (showHidden) {
                    itemsIndexed(items = hiddenEntries, key = { _, entry -> "hidden:" + entry.appId }) { i, entry ->
                        val index = visibleEntries.size + i
                        AppTileCard(
                            entry = entry,
                            appArt = appArt,
                            isRunning = runningAppId == entry.appId,
                            pulse = pulse,
                            tileSize = 132.dp,
                            focusable = active,
                            onClick = { sounds.playSelect(); onLaunchEntry(entry) },
                            onLongClick = { sounds.playMenu(); onOpenOptions(entry) },
                            onFocused = {
                                if (focusedIndex != index) sounds.playMove()
                                focusedIndex = index
                            },
                            modifier = Modifier.graphicsLayer { alpha = 0.6f },
                        )
                    }
                }
            }

        }

        // Same footer as on the home screen.
        ScreenFooter(batteries, Modifier.align(Alignment.BottomCenter)) {
            KeyHint(keyLabel = stringResource(R.string.key_back), actionLabel = stringResource(R.string.act_home))
            KeyHint(keyLabel = stringResource(R.string.key_hold_ok), actionLabel = stringResource(R.string.act_options))
            KeyHint(keyLabel = "OK", actionLabel = stringResource(R.string.act_launch))
        }
    }
}

/** One button of the sort group (ToggleButton with icon and label). */
@Composable
private fun SortButton(
    label: String,
    icon: ImageVector,
    checked: Boolean,
    shapes: ToggleButtonShapes,
    focusable: Boolean,
    sounds: UiSounds,
    onSelect: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) sounds.playMove() }
    val motion = MaterialTheme.motionScheme
    // Focused button on top, then the checked one; size and shadow use the expressive spring.
    val scale = animateFloatAsState(
        when { focused -> 1.12f; checked -> 1.04f; else -> 0.96f }, motion.fastSpatialSpec(), label = "sortScale",
    )
    val lift = animateFloatAsState(when { focused -> 10f; checked -> 3f; else -> 0f }, motion.fastSpatialSpec(), label = "sortLift")
    ToggleButton(
        checked = checked,
        onCheckedChange = { sounds.playSelect(); onSelect() },
        shapes = shapes,
        interactionSource = interaction,
        modifier = Modifier
            .zIndex(when { focused -> 2f; checked -> 1f; else -> 0f })
            .focusProperties { canFocus = focusable }
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                shadowElevation = lift.value.coerceAtLeast(0f) * density
                shape = RoundedCornerShape(50)
                clip = false
            },
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/** The row before the hidden apps: "Hidden apps · n" with an arrow; OK opens or closes the section. */
@Composable
private fun HiddenAppsRow(
    count: Int,
    open: Boolean,
    focusable: Boolean,
    sounds: UiSounds,
    onFocused: () -> Unit,
    onToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) { sounds.playMove(); onFocused() } }
    Row(
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(if (focused) scheme.primaryContainer else scheme.surfaceContainer)
            .focusProperties { canFocus = focusable }
            .ignoreForeignOkPress()
            .clickable(interactionSource = interaction, indication = null) { sounds.playSelect(); onToggle() }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val tint = if (focused) scheme.onPrimaryContainer else scheme.onSurfaceVariant
        Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(stringResource(R.string.hidden_apps), style = MaterialTheme.typography.titleMedium, color = if (focused) scheme.onPrimaryContainer else scheme.onSurface)
        Text("$count", style = MaterialTheme.typography.titleMedium, color = tint)
        Spacer(Modifier.weight(1f))
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = tint)
    }
}
