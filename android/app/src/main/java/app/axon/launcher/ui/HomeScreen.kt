@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.axon.launcher.ui

import androidx.compose.ui.res.stringResource
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import app.axon.launcher.R
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.animation.core.snap
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsInputHdmi
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Shop
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.axon.launcher.AppArt
import app.axon.launcher.CatalogEntry
import app.axon.launcher.UiSounds
import app.axon.launcher.DeviceBattery
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.SportsEsports
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal enum class Zone { TOP, APPS, SYSTEM }

/** Selection and scroll position, kept by LauncherApp so returning from all apps lands on the same tile. */
@Stable
class HomeSelection {
    val listState = LazyListState()
    internal var zone by mutableStateOf(Zone.APPS)
    var top by mutableIntStateOf(0)
    var tile by mutableIntStateOf(0)
    var sys by mutableIntStateOf(0)
    internal var handledReset = -1
}

private val TILE = 200.dp
private val TILE_GAP = 10.dp
private val ROW_PAD = 48.dp
private const val LONG_PRESS_MS = 500L
private const val STALE_REPEAT_MS = 120L

internal val OK_KEYS = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA)

/**
 * The home screen. A single focusable root handles the remote and keeps the selection as plain state
 * (zone + index), so the frame, the label and the scroll position always agree without relying on focus
 * search. Tiles aren't focusable; animations run in the draw and layout phases.
 */
@Composable
fun HomeScreen(
    state: LauncherState,
    appArt: AppArt,
    sounds: UiSounds,
    onLaunchEntry: (CatalogEntry) -> Unit,
    onOpenOptions: (CatalogEntry) -> Unit,
    onOpenAllApps: () -> Unit,
    onSystemAction: (SystemAction) -> Unit,
    onOpenProfiles: () -> Unit,
    onMediaAction: (String) -> Unit,
    selection: HomeSelection,
    searchBridge: SearchBridge,
    onAllAppsBounds: (Rect) -> Unit,
    onMoveBy: (Int) -> Unit,
    onFinishMoving: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val motion = MaterialTheme.motionScheme
    val pulse = rememberSelectionColor()
    val scope = rememberCoroutineScope()
    val listState = selection.listState
    val focus = remember { FocusRequester() }
    val scrollSpec = motion.defaultSpatialSpec<Float>()
    val snapBackSpec = motion.fastSpatialSpec<Float>()
    // Standard spatial spring for the label (no bounce, which looks restless on text).
    val calm = remember { MotionScheme.standard() }
    val labelSpec = calm.defaultSpatialSpec<Float>()
    val labelFade = calm.defaultEffectsSpec<Float>()
    val pitchPx = with(LocalDensity.current) { (TILE + TILE_GAP).toPx() }

    val entries = state.homeEntries
    val tileCount = entries.size + 1 // + all apps
    val actions = state.systemActions

    var zone by selection::zone
    var topIdx by selection::top
    var tileIdx by selection::tile
    var sysIdx by selection::sys
    var okDownAt by remember { mutableLongStateOf(-1L) }
    var longFired by remember { mutableStateOf(false) }

    val hasPlayer = state.nowPlaying != null
    val searching = state.overlay == Overlay.Search
    // The app row springs back in when the search closes (it's not drawn while searching).
    val rowBack = animateFloatAsState(
        if (searching) 0f else 1f,
        if (searching) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "rowBack",
    )

    val top = if (hasPlayer) topIdx.coerceIn(0, 1) else 0
    val tile = tileIdx.coerceIn(0, tileCount - 1)
    val sys = if (actions.isEmpty()) -1 else sysIdx.coerceIn(0, actions.lastIndex)

    LaunchedEffect(hasPlayer) {
        if (!hasPlayer && topIdx != 0) topIdx = 0
    }

    val rowShake = remember { Animatable(0f) }
    val sysShake = remember { Animatable(0f) }
    fun bump(anim: Animatable<Float, *>, dir: Float) {
        sounds.playEdge()
        scope.launch {
            anim.snapTo(0f)
            anim.animateTo(dir * 12f, tween(50))
            anim.animateTo(0f, snapBackSpec)
        }
    }

    // Home key or profile switch: back to the first tile (once per signal, not when returning from all apps).
    LaunchedEffect(state.homeResetSignal) {
        if (selection.handledReset == state.homeResetSignal) return@LaunchedEffect
        selection.handledReset = state.homeResetSignal
        zone = Zone.APPS
        tileIdx = 0
        listState.scrollToItem(0)
    }

    // Whenever the home screen is visible without an overlay, the root holds focus.
    LaunchedEffect(state.overlay, state.screen) {
        // Only while home is the current screen; during the all apps transition the grid keeps focus.
        if (state.overlay == Overlay.None && state.screen == Screen.HOME) {
            withFrameNanos { }
            runCatching { focus.requestFocus() }
        }
    }

    // Keep the selected tile fully visible, scrolling only as much as needed.
    LaunchedEffect(tile, tileCount) {
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == tile }
        if (item == null) {
            listState.scrollToItem((tile - 1).coerceAtLeast(0))
            return@LaunchedEffect
        }
        val end = info.viewportEndOffset - info.afterContentPadding
        val delta = when {
            item.offset < 0 -> item.offset.toFloat()
            item.offset + item.size > end -> (item.offset + item.size - end).toFloat()
            else -> 0f
        }
        if (delta != 0f) listState.animateScrollBy(delta, scrollSpec)
    }

    // Label above the row: glides from the old tile to the new one, cross-fading the names.
    val title = when {
        zone != Zone.APPS -> ""
        tile < entries.size -> entries[tile].name
        else -> stringResource(R.string.all_apps)
    }
    val labelShift = remember { Animatable(0f) }
    val labelFadeIn = remember { Animatable(1f) }
    var labelTile by remember { mutableIntStateOf(tile) }
    var shownTitle by remember { mutableStateOf(title) }
    var previousTitle by remember { mutableStateOf("") }
    var labelDir by remember { mutableIntStateOf(1) }
    LaunchedEffect(title, tile) {
        val steps = labelTile - tile
        labelTile = tile
        if (title != shownTitle) {
            previousTitle = shownTitle
            shownTitle = title
            labelDir = if (steps > 0) -1 else 1
            launch { labelFadeIn.snapTo(0f); labelFadeIn.animateTo(1f, labelFade) }
        }
        if (steps == 0) return@LaunchedEffect
        labelShift.snapTo((labelShift.value + steps * pitchPx).coerceIn(-2 * pitchPx, 2 * pitchPx))
        labelShift.animateTo(0f, labelSpec)
    }

    fun move(newZone: Zone) { zone = newZone; sounds.playMove() }

    fun activate() {
        sounds.playSelect()
        when (zone) {
            Zone.APPS -> if (tile < entries.size) onLaunchEntry(entries[tile]) else onOpenAllApps()
            Zone.SYSTEM -> if (sys >= 0) onSystemAction(actions[sys])
            Zone.TOP -> if (top == 1 && hasPlayer) onMediaAction("toggle") else onOpenProfiles()
        }
    }

    // Edit mode: the selection follows the tile being moved.
    val movingId = state.movingAppId
    LaunchedEffect(movingId, entries) {
        val i = entries.indexOfFirst { it.appId == movingId }
        if (movingId != null && i >= 0) { zone = Zone.APPS; tileIdx = i }
    }

    /** Keys while moving a tile: left/right moves it, OK finishes (Back is handled by LauncherApp). */
    fun onMoveKey(e: KeyEvent): Boolean {
        val i = entries.indexOfFirst { it.appId == movingId }
        if (e.key in OK_KEYS) {
            if (e.type == KeyEventType.KeyUp) { sounds.playSelect(); onFinishMoving() }
            return true
        }
        if (e.type != KeyEventType.KeyDown) return false
        when (e.key) {
            Key.DirectionLeft -> if (i > 0) { sounds.playMove(); onMoveBy(-1) } else bump(rowShake, -1f)
            Key.DirectionRight -> if (i in 0 until entries.lastIndex) { sounds.playMove(); onMoveBy(1) } else bump(rowShake, 1f)
            Key.DirectionUp, Key.DirectionDown -> sounds.playEdge()
            else -> return false
        }
        return true
    }



    fun onKey(e: KeyEvent): Boolean {
        // While searching, the search handles the remote.
        if (searching) return false
        if (movingId != null) return onMoveKey(e)
        if (e.key in OK_KEYS) {
            when (e.type) {
                KeyEventType.KeyDown -> {
                    if (e.nativeKeyEvent.repeatCount == 0) { okDownAt = SystemClock.uptimeMillis(); longFired = false }
                    else if (!longFired && okDownAt >= 0 &&
                        (e.nativeKeyEvent.isLongPress || SystemClock.uptimeMillis() - okDownAt >= LONG_PRESS_MS)
                    ) {
                        when {
                            zone == Zone.APPS && tile < entries.size -> {
                                // Opens while OK is still held. The menu only reacts to presses that start on
                                // it, so this hold's repeats and release can't trigger an item.
                                longFired = true
                                sounds.playMenu()
                                onOpenOptions(entries[tile])
                            }
                            zone == Zone.TOP && top == 1 && hasPlayer -> {
                                longFired = true
                                sounds.playSelect()
                                onMediaAction("open")
                            }
                        }
                    }
                }
                KeyEventType.KeyUp -> {
                    if (okDownAt >= 0 && !longFired) activate()
                    okDownAt = -1L
                    longFired = false
                }
            }
            return true
        }
        if (e.type != KeyEventType.KeyDown) return false
        // Drop stale key repeats (~20/s) so the selection stops as soon as the key is released.
        if (e.nativeKeyEvent.repeatCount > 0 && SystemClock.uptimeMillis() - e.nativeKeyEvent.eventTime > STALE_REPEAT_MS) return true
        when (e.key) {
            Key.DirectionLeft -> when (zone) {
                Zone.APPS -> if (tile > 0) { tileIdx = tile - 1; sounds.playMove() } else bump(rowShake, -1f)
                Zone.SYSTEM -> if (sys > 0) { sysIdx = sys - 1; sounds.playMove() } else bump(sysShake, -1f)
                Zone.TOP -> if (top > 0) { topIdx = 0; sounds.playMove() } else sounds.playEdge()
            }
            Key.DirectionRight -> when (zone) {
                Zone.APPS -> if (tile < tileCount - 1) { tileIdx = tile + 1; sounds.playMove() } else bump(rowShake, 1f)
                Zone.SYSTEM -> if (sys < actions.lastIndex) { sysIdx = sys + 1; sounds.playMove() } else bump(sysShake, 1f)
                Zone.TOP -> if (hasPlayer && top == 0) { topIdx = 1; sounds.playMove() } else sounds.playEdge()
            }
            Key.DirectionUp -> when (zone) {
                Zone.APPS -> { topIdx = if (hasPlayer && tile > 0) 1 else 0; move(Zone.TOP) }
                Zone.SYSTEM -> move(Zone.APPS)
                Zone.TOP -> sounds.playEdge()
            }
            Key.DirectionDown -> when (zone) {
                Zone.TOP -> move(Zone.APPS)
                Zone.APPS -> if (actions.isNotEmpty()) { sysIdx = actions.size / 2; move(Zone.SYSTEM) } else sounds.playEdge()
                Zone.SYSTEM -> sounds.playEdge()
            }
            else -> return false
        }
        return true
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background)
            .focusRequester(focus)
            .onKeyEvent(::onKey)
            // Never hold focus while a panel, dialog or the search is open.
            .focusProperties { canFocus = state.overlay == Overlay.None }
            .focusable(),
    ) {
    Column(Modifier.fillMaxSize()) {
        TopBar(
            profile = state.profile,
            fixedTime = state.dev.clock ?: if (state.demo) "16:20" else null,
            // Demo view: always a sunny 21°C, so screenshots never show the real location's weather.
            weather = when {
                !state.weatherEnabled -> null
                state.demo -> app.axon.launcher.WeatherNow(21, app.axon.launcher.WeatherKind.CLEAR, day = true)
                else -> state.weather
            },
            appArt = appArt,
            network = state.network,
            avatarSelected = zone == Zone.TOP && top == 0,
            pulse = pulse,
            // While searching, the search bar takes the player's spot.
            nowPlaying = state.nowPlaying,
            playerSuppressed = searching,
            playerSelected = zone == Zone.TOP && top == 1 && hasPlayer,
            modifier = Modifier.onGloballyPositioned { searchBridge.topBarBounds = it.boundsInRoot() },
        )

        Spacer(Modifier.weight(0.5f))

        // Label and app row. Search results appear in exactly this spot; the row isn't drawn and springs back
        // when the search closes.
        Column(
            Modifier
                .fillMaxWidth()
                .onGloballyPositioned { searchBridge.resultsBounds = it.boundsInRoot() }
                .graphicsLayer {
                    val v = rowBack.value
                    val sc = 0.94f + 0.06f * v
                    scaleX = sc
                    scaleY = sc
                    translationY = (1f - v) * 24.dp.toPx()
                }
                .drawWithContent { if (!searching) drawContent() },
        ) {

        // Both labels are BasicText with colour lambdas, so the cross-fade needs no layer. Positions are set in
        // the layout phase from the scroll state, so nothing recomposes per frame.
        val titleColor = scheme.primary
        val drift = with(LocalDensity.current) { 28.dp.toPx() }
        Box(Modifier.fillMaxWidth().height(36.dp)) {
            @Composable
            fun TitleText(text: String, alpha: () -> Float, offset: () -> Float) {
                if (text.isEmpty()) return
                BasicText(
                    text = text,
                    style = type.headlineSmall,
                    color = { titleColor.copy(alpha = alpha().coerceIn(0f, 1f)) },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.layout { measurable, constraints ->
                        val p = measurable.measure(constraints.copy(minWidth = 0))
                        layout(constraints.maxWidth, p.height) {
                            // Anchored to labelTile, which changes together with the glide's start offset,
                            // so the label never shows one frame at the new tile early.
                            val info = listState.layoutInfo
                            val item = info.visibleItemsInfo.firstOrNull { it.index == labelTile }
                            // Aligned with the tile's left edge.
                            val left = if (item != null) info.beforeContentPadding + item.offset else ROW_PAD.roundToPx()
                            val x = (left + labelShift.value + offset()).roundToInt()
                                .coerceIn(ROW_PAD.roundToPx() / 2, (constraints.maxWidth - p.width - ROW_PAD.roundToPx() / 2).coerceAtLeast(0))
                            p.place(x, 0)
                        }
                    },
                )
            }
            // Outgoing label: fades out quickly and drifts back.
            TitleText(
                previousTitle,
                alpha = { 1f - labelFadeIn.value * 1.6f },
                offset = { -labelDir * drift * labelFadeIn.value },
            )
            // Incoming label: fades in from the direction of travel.
            TitleText(
                shownTitle,
                alpha = { labelFadeIn.value },
                offset = { labelDir * drift * (1f - labelFadeIn.value) },
            )
        }

        if (entries.isEmpty() && state.allEntries.isEmpty()) {
            // First start: apps are still loading, show a loading indicator.
            Box(Modifier.fillMaxWidth().height(TILE + 40.dp), contentAlignment = Alignment.Center) {
                LoadingIndicator(color = scheme.primary, modifier = Modifier.size(64.dp))
            }
        } else {
            LazyRow(
                state = listState,
                userScrollEnabled = false,
                contentPadding = PaddingValues(horizontal = ROW_PAD, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
                modifier = Modifier.fillMaxWidth().offset { IntOffset(rowShake.value.roundToInt(), 0) },
            ) {
                itemsIndexed(entries, key = { _, e -> e.appId }) { i, e ->
                    val moving = e.appId == movingId
                    val isSelected = zone == Zone.APPS && tile == i
                    HomeTile(
                        entry = e,
                        appArt = appArt,
                        selected = isSelected,
                        running = state.runningAppId == e.appId,
                        pulse = pulse,
                        tileSize = TILE,
                        moving = moving,
                        // Lifted and selected tiles draw above their neighbours.
                        modifier = Modifier
                            .zIndex(when { moving -> 2f; isSelected -> 1f; else -> 0f })
                            .animateItem(placementSpec = motion.defaultSpatialSpec()),
                    )
                }
                item(key = "__all_apps__") {
                    HomeTile(
                        entry = null,
                        appArt = appArt,
                        selected = zone == Zone.APPS && tile == entries.size,
                        running = false,
                        pulse = pulse,
                        tileSize = TILE,
                        // All apps grows out of this tile and shrinks back into it.
                        modifier = Modifier.onGloballyPositioned { onAllAppsBounds(it.boundsInRoot()) },
                    )
                }
            }
        }

        }

        Spacer(Modifier.weight(0.3f))

        if (actions.isNotEmpty()) {
            // The dock isn't drawn while searching either (results use its space).
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(sysShake.value.roundToInt(), 0) }
                    .graphicsLayer {
                        val v = rowBack.value
                        val sc = 0.94f + 0.06f * v
                        scaleX = sc
                        scaleY = sc
                        translationY = (1f - v) * 24.dp.toPx()
                    }
                    .drawWithContent { if (!searching) drawContent() },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(24.dp), contentAlignment = Alignment.Center) {
                    val sysLabel = if (zone == Zone.SYSTEM && sys >= 0) stringResource(actions[sys].label) else ""
                    AnimatedContent(
                        targetState = sysLabel,
                        transitionSpec = { fadeIn(labelFade) togetherWith fadeOut(labelFade) },
                        label = "sysLabel",
                    ) { label ->
                        if (label.isNotEmpty()) {
                            Text(text = label, style = type.titleSmall, color = scheme.primary)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                // The system buttons in one pill (surfaceContainerHigh).
                Surface(shape = CircleShape, color = scheme.surfaceContainerHigh) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        actions.forEachIndexed { i, action ->
                            SystemButton(action = action, selected = zone == Zone.SYSTEM && sys == i, pulse = pulse, badge = action == SystemAction.SETTINGS && state.update != null)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.weight(0.35f))

        // Leave room for the footer so it never covers a tile or button.
        Spacer(Modifier.height(FOOTER_HEIGHT))
    }
        val onApp = zone == Zone.APPS && tile < entries.size
        val activeMedia = state.nowPlaying
        val onPlayer = zone == Zone.TOP && top == 1 && activeMedia != null
        // While searching, the search draws the same footer above its results.
        if (!searching) ScreenFooter(state.batteries, Modifier.align(Alignment.BottomCenter)) {
            if (movingId != null) {
                KeyHint(keyLabel = "◀ ▶", actionLabel = stringResource(R.string.act_move))
                KeyHint(keyLabel = "OK", actionLabel = stringResource(R.string.act_done))
            } else if (onPlayer && activeMedia != null) {
                KeyHint(keyLabel = stringResource(R.string.key_hold_ok), actionLabel = stringResource(R.string.act_open))
                KeyHint(keyLabel = "OK", actionLabel = if (activeMedia.playing) stringResource(R.string.act_pause) else stringResource(R.string.act_play))
            } else {
                if (onApp) KeyHint(keyLabel = stringResource(R.string.key_hold_ok), actionLabel = stringResource(R.string.act_options))
                KeyHint(keyLabel = "OK", actionLabel = if (onApp) stringResource(R.string.act_launch) else stringResource(R.string.act_open))
            }
        }
    }
}

/** A button in the dock: just the icon at rest; when selected a shape (circle -> cookie) morphs in behind it and it grows. */
@Composable
private fun SystemButton(action: SystemAction, selected: Boolean, pulse: State<Color>, badge: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val progress = selectionProgress(selected)
    val scale = animateFloatAsState(if (selected) 1.12f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "sysScale")
    Box(
        modifier = Modifier
            .size(54.dp)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .morphBackground(progress, rest = Color.Transparent, selectedFill = scheme.primaryContainer, outline = pulse),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            // Accessories uses Google's remote icon (same as in the footer).
            painter = if (action == SystemAction.REMOTES) painterResource(R.drawable.ic_google_tv_remote)
            else rememberVectorPainter(systemActionIcon(action)),
            contentDescription = stringResource(action.label),
            tint = if (selected) scheme.onPrimaryContainer else systemActionColor(action, scheme.onSurface, dark = scheme.background.luminance() < 0.5f),
            modifier = Modifier.size(32.dp),
        )
        // Something waiting here (an update on the settings button): a small dot at the top right.
        if (badge) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHigh)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(scheme.primary),
            )
        }
    }
}

/** Remote icon: Google's Material Symbols "google_tv_remote" (res/drawable/ic_google_tv_remote.xml). */
@Composable
fun StreamerRemoteIcon(tint: Color, modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.ic_google_tv_remote),
        contentDescription = stringResource(R.string.remote),
        tint = tint,
        modifier = modifier,
    )
}

/** Per-button accent colour, harmonized for both themes with AA contrast. */
private fun systemActionColor(action: SystemAction, neutral: Color, dark: Boolean): Color = when (action) {
    SystemAction.SEARCH -> if (dark) Color(0xFFF4A259) else Color(0xFFB85D00)
    SystemAction.PLAY_STORE -> if (dark) Color(0xFF7BD389) else Color(0xFF1B7D3E)
    SystemAction.INPUTS -> if (dark) Color(0xFFEF7B7B) else Color(0xFFB3261E)
    SystemAction.PROFILES -> if (dark) Color(0xFF7AA7F7) else Color(0xFF1A5FB4)
    SystemAction.REMOTES -> if (dark) Color(0xFF4DD0E1) else Color(0xFF00677F)
    SystemAction.SETTINGS, SystemAction.SCREENSAVER -> neutral
}

private fun systemActionIcon(action: SystemAction): ImageVector = when (action) {
    SystemAction.SEARCH -> Icons.Rounded.Search
    SystemAction.PLAY_STORE -> Icons.Rounded.Shop
    SystemAction.INPUTS -> Icons.Rounded.SettingsInputHdmi
    SystemAction.PROFILES -> Icons.Rounded.Person
    SystemAction.REMOTES -> Icons.Rounded.SettingsRemote
    SystemAction.SETTINGS -> Icons.Rounded.Settings
    SystemAction.SCREENSAVER -> Icons.Rounded.Bedtime
}

/** Footer height; screens reserve this much space for it. */
internal val FOOTER_HEIGHT = 76.dp

/**
 * Shared footer at the same spot on every screen: accessories on the left, key hints on the right. The background
 * fades in behind it (drawn directly, no layer) so hints stay readable over scrolling content.
 */
@Composable
fun ScreenFooter(
    devices: List<DeviceBattery>,
    modifier: Modifier = Modifier,
    hints: @Composable RowScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = scheme.background
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(FOOTER_HEIGHT)
            .drawWithCache {
                val fade = Brush.verticalGradient(0f to bg.copy(alpha = 0f), 0.4f to bg.copy(alpha = 0.92f), 1f to bg)
                onDrawBehind { drawRect(fade) }
            }
            .padding(start = ROW_PAD, end = ROW_PAD, top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccessoryStatus(devices)
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically, content = hints)
    }
}

/** Footer left side: the remote and any other connected accessories, with battery level when known. */
@Composable
private fun AccessoryStatus(devices: List<DeviceBattery>) {
    val scheme = MaterialTheme.colorScheme
    val remote = devices.firstOrNull { it.kind == DeviceBattery.Kind.REMOTE }
    val others = devices.filter { it.kind != DeviceBattery.Kind.REMOTE }
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StreamerRemoteIcon(tint = scheme.onSurfaceVariant, modifier = Modifier.size(34.dp))
            if (remote != null) BatteryLevel(remote)
        }
        others.forEach { device ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    imageVector = if (device.kind == DeviceBattery.Kind.HEADPHONES) Icons.Rounded.Headphones else Icons.Rounded.SportsEsports,
                    contentDescription = device.name,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp),
                )
                BatteryLevel(device)
            }
        }
    }
}

/** Battery level with semantic colours that work in both themes. */
@Composable
private fun BatteryLevel(device: DeviceBattery) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val color = when {
        device.charging || device.level > 50 -> if (dark) Color(0xFF7BD389) else Color(0xFF1B7D3E)
        device.level >= 20 -> if (dark) Color(0xFFF4C062) else Color(0xFF9A5B00)
        else -> scheme.error
    }
    Text("${device.level} %", style = MaterialTheme.typography.titleSmall, color = color)
}

/** Key hint: key label in a pill plus the action. */
@Composable
fun KeyHint(keyLabel: String, actionLabel: String) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = CircleShape, color = scheme.inverseSurface) {
            Text(
                text = keyLabel,
                style = type.labelMedium,
                color = scheme.inverseOnSurface,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        Text(text = actionLabel, style = type.titleSmall, color = scheme.onSurface)
    }
}
