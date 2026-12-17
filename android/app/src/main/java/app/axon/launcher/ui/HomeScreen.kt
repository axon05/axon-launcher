@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.axon.launcher.ui

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.res.stringResource
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.coroutineScope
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
/** How far the label above the row rises while an app is moved (its tile is lifted 10 dp and 8 % larger). */
private val MOVING_LABEL_RAISE = 16.dp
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
    TraceRecompose("HomeScreen")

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

    // Handlers (remote, touch, effects) run after the composition that created them: they read the newest state
    // and selection when they run. The composition itself doesn't read the selection, so moving it recomposes only
    // the parts that show it (two tiles, the label, the footer hints), not the whole screen.
    val liveState = rememberUpdatedState(state)
    fun now() = HomeNow(liveState.value, selection)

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

    // Keep the selected tile fully visible, scrolling only as much as needed (a new move cancels the last scroll).
    LaunchedEffect(tileCount) {
        snapshotFlow { tileIdx.coerceIn(0, tileCount - 1) }.collectLatest { tile ->
            // Checked until it holds: moving a tile changes the order and asks the row to keep its place, which
            // is measured in the next frame and stops a running scroll. Measured from before that, fast moves
            // left the row half scrolled with the tile cut off at the edge.
            repeat(4) {
                withFrameNanos { }
                val info = listState.layoutInfo
                val item = info.visibleItemsInfo.firstOrNull { it.index == tile }
                if (item == null) {
                    listState.scrollToItem((tile - 1).coerceAtLeast(0))
                    return@repeat
                }
                val end = info.viewportEndOffset - info.afterContentPadding
                val delta = when {
                    item.offset < 0 -> item.offset.toFloat()
                    item.offset + item.size > end -> (item.offset + item.size - end).toFloat()
                    else -> 0f
                }
                if (delta == 0f) return@collectLatest
                listState.animateScrollBy(delta, scrollSpec)
            }
        }
    }

    fun move(newZone: Zone) { zone = newZone; sounds.playMove() }

    // The player works like earbuds: presses (OK or taps) are counted until a short pause, then 1 plays or
    // pauses, 2 skips to the next track and 3 or more go back (most apps restart the track first).
    var playerPresses by remember { mutableStateOf(PlayerPresses()) }
    fun pressPlayer() {
        sounds.playSelect()
        playerPresses.job?.cancel()
        val count = playerPresses.count + 1
        val job = scope.launch {
            delay(liveState.value.dev.playerPressGap)
            playerPresses = PlayerPresses()
            onMediaAction(when (count) { 1 -> "toggle"; 2 -> "next"; else -> "prev" })
        }
        playerPresses = PlayerPresses(count, job)
    }

    fun activate() {
        val n = now()
        when (zone) {
            Zone.APPS -> { sounds.playSelect(); if (n.tile < n.entries.size) onLaunchEntry(n.entries[n.tile]) else onOpenAllApps() }
            Zone.SYSTEM -> if (n.sys >= 0) { sounds.playSelect(); onSystemAction(n.actions[n.sys]) }
            Zone.TOP -> if (n.top == 1 && n.hasPlayer) pressPlayer() else { sounds.playSelect(); onOpenProfiles() }
        }
    }

    /**
     * Moves the lifted tile from one place to another. The row keeps its scroll position by place, not by app:
     * a lazy row otherwise keeps its first visible app in view, so moving that app would scroll the row with it
     * and push its neighbour out at the left.
     */
    fun moveTile(from: Int, to: Int) {
        listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        onMoveBy(to - from)
        tileIdx = to
    }

    // Touch (a phone as devkit): a tap selects like the remote and acts at once; holding a tile opens its options.
    // Only while the home screen itself shows: the search and all apps leave parts of it under their gaps.
    fun touchable() = liveState.value.let { it.screen == Screen.HOME && it.overlay == Overlay.None }
    fun tapTile(i: Int) {
        if (!touchable()) return
        val n = now()
        val movingNow = liveState.value.movingAppId
        if (movingNow != null) {
            // Moving a tile: tap where it should go, tap the tile itself to finish. Its place is the selection.
            val from = tileIdx.coerceIn(0, n.entries.lastIndex)
            if (i == from || i >= n.entries.size || from < 0) { sounds.playSelect(); onFinishMoving() } else { sounds.playMove(); moveTile(from, i) }
            return
        }
        zone = Zone.APPS
        tileIdx = i
        activate()
    }
    fun holdTile(i: Int) {
        val n = now()
        if (!touchable() || liveState.value.movingAppId != null || i >= n.entries.size) return
        zone = Zone.APPS
        tileIdx = i
        sounds.playMenu()
        onOpenOptions(n.entries[i])
    }
    fun tapSystem(i: Int) {
        if (!touchable() || liveState.value.movingAppId != null || i !in now().actions.indices) return
        zone = Zone.SYSTEM
        sysIdx = i
        activate()
    }
    fun tapTop(player: Boolean, hold: Boolean) {
        if (!touchable() || liveState.value.movingAppId != null || (player && !now().hasPlayer)) return
        zone = Zone.TOP
        topIdx = if (player) 1 else 0
        if (player && hold) { sounds.playSelect(); onMediaAction("open") } else activate()
    }
    // Created once: the top bar and tiles keep the same callbacks and don't recompose for them.
    val avatarSelected = remember { { zone == Zone.TOP && now().top == 0 } }
    val playerSelected = remember { { zone == Zone.TOP && now().top == 1 && now().hasPlayer } }
    val onProfileTap = remember { { tapTop(player = false, hold = false) } }
    val onPlayerTap = remember { { tapTop(player = true, hold = false) } }
    val onPlayerHold = remember { { tapTop(player = true, hold = true) } }

    // Edit mode: the selection starts on the tile being moved and then moves with it (moveTile). Not keyed on the
    // order: that is the last composition's and lags behind fast keys, so it would pull the selection back.
    val movingId = state.movingAppId
    LaunchedEffect(movingId, entries.size) {
        val i = entries.indexOfFirst { it.appId == movingId }
        if (movingId != null && i >= 0) { zone = Zone.APPS; tileIdx = i }
    }

    /** Keys while moving a tile: left/right moves it, OK finishes (Back is handled by LauncherApp). */
    fun onMoveKey(e: KeyEvent): Boolean {
        val n = now()
        // The selection is the tile's place: it changes with every key at once, while the entries here are those
        // of the last composition and lag behind when keys come faster than frames.
        val i = tileIdx.coerceIn(0, n.entries.lastIndex)
        if (e.key in OK_KEYS) {
            if (e.type == KeyEventType.KeyUp) { sounds.playSelect(); onFinishMoving() }
            return true
        }
        if (e.type != KeyEventType.KeyDown) return false
        // Held key: repeats that queued up while a frame took long are dropped, as on the row, so the tile
        // stops where it is when the key is let go instead of running on.
        if (e.nativeKeyEvent.repeatCount > 0 && SystemClock.uptimeMillis() - e.nativeKeyEvent.eventTime > STALE_REPEAT_MS) return true
        when (e.key) {
            // The new order is set at once, so the selection moves with the tile in the same frame. Left to the
            // effect above, it would follow a frame later, and the label would show the neighbour's name meanwhile.
            Key.DirectionLeft -> if (i > 0) { sounds.playMove(); moveTile(i, i - 1) } else bump(rowShake, -1f)
            Key.DirectionRight -> if (i in 0 until n.entries.lastIndex) { sounds.playMove(); moveTile(i, i + 1) } else bump(rowShake, 1f)
            Key.DirectionUp, Key.DirectionDown -> sounds.playEdge()
            else -> return false
        }
        return true
    }

    fun onKey(e: KeyEvent): Boolean {
        val live = liveState.value
        // While searching, the search handles the remote.
        if (live.overlay == Overlay.Search) return false
        if (live.movingAppId != null) return onMoveKey(e)
        val n = now()
        if (e.key in OK_KEYS) {
            when (e.type) {
                KeyEventType.KeyDown -> {
                    if (e.nativeKeyEvent.repeatCount == 0) { okDownAt = SystemClock.uptimeMillis(); longFired = false }
                    else if (!longFired && okDownAt >= 0 &&
                        (e.nativeKeyEvent.isLongPress || SystemClock.uptimeMillis() - okDownAt >= LONG_PRESS_MS)
                    ) {
                        when {
                            zone == Zone.APPS && n.tile < n.entries.size -> {
                                // Opens while OK is still held. The menu only reacts to presses that start on
                                // it, so this hold's repeats and release can't trigger an item.
                                longFired = true
                                sounds.playMenu()
                                onOpenOptions(n.entries[n.tile])
                            }
                            zone == Zone.TOP && n.top == 1 && n.hasPlayer -> {
                                longFired = true
                                playerPresses.job?.cancel()
                                playerPresses = PlayerPresses()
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
        val (tile, top, sys) = Triple(n.tile, n.top, n.sys)
        when (e.key) {
            Key.DirectionLeft -> when (zone) {
                Zone.APPS -> if (tile > 0) { tileIdx = tile - 1; sounds.playMove() } else bump(rowShake, -1f)
                Zone.SYSTEM -> if (sys > 0) { sysIdx = sys - 1; sounds.playMove() } else bump(sysShake, -1f)
                Zone.TOP -> if (top > 0) { topIdx = 0; sounds.playMove() } else sounds.playEdge()
            }
            Key.DirectionRight -> when (zone) {
                Zone.APPS -> if (tile < n.tileCount - 1) { tileIdx = tile + 1; sounds.playMove() } else bump(rowShake, 1f)
                Zone.SYSTEM -> if (sys < n.actions.lastIndex) { sysIdx = sys + 1; sounds.playMove() } else bump(sysShake, 1f)
                Zone.TOP -> if (n.hasPlayer && top == 0) { topIdx = 1; sounds.playMove() } else sounds.playEdge()
            }
            Key.DirectionUp -> when (zone) {
                Zone.APPS -> { topIdx = if (n.hasPlayer && tile > 0) 1 else 0; move(Zone.TOP) }
                Zone.SYSTEM -> move(Zone.APPS)
                Zone.TOP -> sounds.playEdge()
            }
            Key.DirectionDown -> when (zone) {
                Zone.TOP -> move(Zone.APPS)
                Zone.APPS -> if (n.actions.isNotEmpty()) { sysIdx = n.actions.size / 2; move(Zone.SYSTEM) } else sounds.playEdge()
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
            avatarSelected = avatarSelected,
            pulse = pulse,
            // While searching, the search bar takes the player's spot.
            nowPlaying = state.nowPlaying,
            playerSuppressed = searching,
            playerSelected = playerSelected,
            playerBarDetached = state.visible && state.screen == Screen.HOME && state.overlay == Overlay.None && state.movingAppId == null,
            onProfileTap = onProfileTap,
            onPlayerTap = onPlayerTap,
            onPlayerHold = onPlayerHold,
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

        // No name above the loading indicator while loading is simulated.
        if (!state.dev.loadingTest) RowLabel(selection, entries, listState, moving = movingId != null)
        // Only while the home screen itself is shown: search, all apps and dialogs name their own controls.
        if (state.screen == Screen.HOME && state.overlay == Overlay.None && LocalAccessibilityInUse.current) {
            SelectionAnnouncer(selection, entries, actions, state.profile.name, state.nowPlaying)
        }

        if ((entries.isEmpty() && state.allEntries.isEmpty()) || state.dev.loadingTest) {
            // First start: apps are still loading, show a loading indicator.
            Box(Modifier.fillMaxWidth().height(TILE + 40.dp), contentAlignment = Alignment.Center) {
                // On its own surface, so it keeps moving while the apps load. A panel or dialog above it: drawn in place.
                SurfaceLoadingIndicator(size = 64.dp, covered = state.overlay != Overlay.None)
            }
        } else {
            LazyRow(
                state = listState,
                // Swipes scroll the row (touch); the remote scrolls it through the selection.
                userScrollEnabled = true,
                contentPadding = PaddingValues(horizontal = ROW_PAD, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
                modifier = Modifier.fillMaxWidth().offset { IntOffset(rowShake.value.roundToInt(), 0) },
            ) {
                itemsIndexed(entries, key = { _, e -> e.appId }) { i, e ->
                    val moving = e.appId == movingId
                    // Reads selection, not the local delegates, so the lambda stays equal and unchanged tiles skip.
                    val isSelected = { selection.zone == Zone.APPS && selection.tile.coerceIn(0, tileCount - 1) == i }
                    HomeTile(
                        entry = e,
                        appArt = appArt,
                        selected = isSelected,
                        running = state.runningAppId == e.appId,
                        pulse = pulse,
                        tileSize = TILE,
                        moving = moving,
                        canMoveStart = moving && i > 0,
                        canMoveEnd = moving && i < entries.lastIndex,
                        // Lifted and selected tiles draw above their neighbours.
                        modifier = Modifier
                            // Like zIndex, but the selection is read while placing, so a move recomposes nothing.
                            .layout { measurable, constraints ->
                                val tile = measurable.measure(constraints)
                                layout(tile.width, tile.height) {
                                    tile.place(0, 0, zIndex = when { moving -> 2f; isSelected() -> 1f; else -> 0f })
                                }
                            }
                            .animateItem(placementSpec = motion.defaultSpatialSpec())
                            .tapOrHold({ tapTile(i) }, { holdTile(i) }),
                    )
                }
                item(key = "__all_apps__") {
                    HomeTile(
                        entry = null,
                        appArt = appArt,
                        selected = { selection.zone == Zone.APPS && selection.tile.coerceIn(0, tileCount - 1) == entries.size },
                        running = false,
                        pulse = pulse,
                        tileSize = TILE,
                        // All apps grows out of this tile and shrinks back into it.
                        modifier = Modifier
                            .onGloballyPositioned { onAllAppsBounds(it.boundsInRoot()) }
                            .tapOrHold({ tapTile(entries.size) }),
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
                DockLabel(selection, actions)
                Spacer(Modifier.height(6.dp))
                // The system buttons in one pill (surfaceContainerHigh).
                Surface(shape = CircleShape, color = scheme.surfaceContainerHigh) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        actions.forEachIndexed { i, action ->
                            SystemButton(
                                // Reads selection, not the local delegates: those are new objects in every
                                // composition, so a lambda holding them would make every button recompose.
                                action = action, selected = { selection.zone == Zone.SYSTEM && selection.sys.coerceIn(0, actions.lastIndex) == i }, pulse = pulse,
                                badge = action == SystemAction.SETTINGS && state.update != null,
                                modifier = Modifier.tapOrHold({ tapSystem(i) }),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.weight(0.35f))

        // Leave room for the footer so it never covers a tile or button.
        Spacer(Modifier.height(FOOTER_HEIGHT))
    }
        val activeMedia = state.nowPlaying
        // While searching, the search draws the same footer above its results.
        if (!searching) ScreenFooter(state.batteries, Modifier.align(Alignment.BottomCenter)) {
            // Every set of hints stays laid out; a move only changes which set is drawn, so it needs no
            // recomposition and no text layout (read in the draw phase).
            val hints: () -> Hints = {
                val n = now()
                when {
                    movingId != null -> Hints.MOVE
                    zone == Zone.TOP && n.top == 1 && activeMedia != null -> Hints.PLAYER
                    zone == Zone.APPS && n.tile < n.entries.size -> Hints.APP
                    else -> Hints.OPEN
                }
            }
            Box(contentAlignment = Alignment.CenterEnd) {
                HintSet({ hints() == Hints.APP }) {
                    KeyHint(keyLabel = stringResource(R.string.key_hold_ok), actionLabel = stringResource(R.string.act_options))
                    KeyHint(keyLabel = "OK", actionLabel = stringResource(R.string.act_launch))
                }
                HintSet({ hints() == Hints.OPEN }) {
                    KeyHint(keyLabel = "OK", actionLabel = stringResource(R.string.act_open))
                }
                if (activeMedia != null) HintSet({ hints() == Hints.PLAYER }) {
                    KeyHint(keyLabel = stringResource(R.string.key_hold_ok), actionLabel = stringResource(R.string.act_open))
                    KeyHint(keyLabel = "2× OK", actionLabel = stringResource(R.string.act_next))
                    KeyHint(keyLabel = "OK", actionLabel = if (activeMedia.playing) stringResource(R.string.act_pause) else stringResource(R.string.act_play))
                }
                if (movingId != null) HintSet({ hints() == Hints.MOVE }) {
                    KeyHint(keyLabel = "◀ ▶", actionLabel = stringResource(R.string.act_move))
                    KeyHint(keyLabel = "OK", actionLabel = stringResource(R.string.act_done))
                }
            }
        }
    }
}

/**
 * Name of the selected tile above the row. It reads the selection itself, so moving it recomposes this label and
 * the two tiles involved, not the home screen.
 */
@Composable
private fun RowLabel(selection: HomeSelection, entries: List<CatalogEntry>, listState: LazyListState, moving: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    // Standard spatial spring for the label (no bounce, which looks restless on text).
    val calm = remember { MotionScheme.standard() }
    val labelSpec = calm.defaultSpatialSpec<Float>()
    val labelFade = calm.defaultEffectsSpec<Float>()
    val pitchPx = with(LocalDensity.current) { (TILE + TILE_GAP).toPx() }
    // Label above the row: glides from the old tile to the new one, cross-fading the names.
    val tile = selection.tile.coerceIn(0, entries.size)
    val allApps = stringResource(R.string.all_apps)
    val title = if (tile < entries.size) entries[tile].name else allApps
    // Outside the row the label only fades out and keeps its text, so moving to the dock and back needs no text
    // layout.
    val inRow = selection.zone == Zone.APPS
    val rowShown = remember { Animatable(if (inRow) 1f else 0f) }
    LaunchedEffect(inRow) { rowShown.animateTo(if (inRow) 1f else 0f, labelFade) }
    // While an app is being moved its tile is lifted and larger, and would cover the label: the label rises
    // out of its way with the tile's spring.
    val raise = remember { Animatable(if (moving) 1f else 0f) }
    val liftSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(moving) { raise.animateTo(if (moving) 1f else 0f, liftSpec) }
    val raisePx = with(LocalDensity.current) { MOVING_LABEL_RAISE.toPx() }
    val movingNow = rememberUpdatedState(moving)
    val tileSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val labelShift = remember { Animatable(0f) }
    val labelFadeIn = remember { Animatable(1f) }
    var labelTile by remember { mutableIntStateOf(tile) }
    var shownTitle by remember { mutableStateOf(title) }
    var previousTitle by remember { mutableStateOf("") }
    var labelDir by remember { mutableIntStateOf(1) }
    // The glide and the fade run in their own scope: a new tile while they run must not cancel them halfway,
    // which left the label off its tile or the old name faintly showing. A new one replaces the running one.
    val labelScope = rememberCoroutineScope()
    LaunchedEffect(title, tile) {
        val steps = labelTile - tile
        labelTile = tile
        if (title != shownTitle) {
            previousTitle = shownTitle
            shownTitle = title
            labelDir = if (steps > 0) -1 else 1
            labelScope.launch { labelFadeIn.snapTo(0f); labelFadeIn.animateTo(1f, labelFade) }
        }
        if (steps == 0) return@LaunchedEffect
        labelShift.snapTo((labelShift.value + steps * pitchPx).coerceIn(-2 * pitchPx, 2 * pitchPx))
        // While moving, the label rides on the lifted tile: the same spring as the tile's placement, so it
        // doesn't trail behind it.
        labelScope.launch { labelShift.animateTo(0f, if (movingNow.value) tileSpec else labelSpec) }
    }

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
                        p.place(x, -(raise.value * raisePx).roundToInt())
                    }
                },
            )
        }
        // Outgoing label: fades out quickly and drifts back.
        TitleText(
            previousTitle,
            alpha = { (1f - labelFadeIn.value * 1.6f) * rowShown.value },
            offset = { -labelDir * drift * labelFadeIn.value },
        )
        // Incoming label: fades in from the direction of travel.
        TitleText(
            shownTitle,
            alpha = { labelFadeIn.value * rowShown.value },
            offset = { labelDir * drift * (1f - labelFadeIn.value) },
        )
    }

}

/** A button in the dock: just the icon at rest; when selected a shape (circle -> cookie) morphs in behind it and it grows. */
@Composable
private fun SystemButton(action: SystemAction, selected: () -> Boolean, pulse: State<Color>, badge: Boolean = false, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    TraceRecompose("SystemButton")
    // The selection is read only by the animation and in the draw phase, so a move recomposes no button.
    val progress = selectionProgress(selected)
    Box(
        modifier = modifier
            .size(54.dp)
            // Grows to 1.12 with the same spring as the background.
            .graphicsLayer { val s = 1f + 0.12f * progress.value; scaleX = s; scaleY = s }
            .morphBackground(progress, rest = Color.Transparent, selectedFill = scheme.primaryContainer, outline = pulse),
        contentAlignment = Alignment.Center,
    ) {
        // Accessories uses Google's remote icon (same as in the footer).
        val painter = if (action == SystemAction.REMOTES) painterResource(R.drawable.ic_google_tv_remote)
        else rememberVectorPainter(systemActionIcon(action))
        val label = stringResource(action.label)
        val selectedTint = ColorFilter.tint(scheme.onPrimaryContainer)
        val restTint = ColorFilter.tint(systemActionColor(action, scheme.onSurface, dark = scheme.background.luminance() < 0.5f))
        // An Icon whose tint is chosen while drawing.
        Box(
            Modifier
                .size(32.dp)
                .semantics { contentDescription = label; role = Role.Image }
                .drawBehind { with(painter) { draw(size, colorFilter = if (selected()) selectedTint else restTint) } },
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
    TraceRecompose("ScreenFooter")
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

/** Which key hints the home screen's footer shows. */
private enum class Hints { APP, OPEN, PLAYER, MOVE }

/** A set of key hints, laid out always and drawn only while [shown]. */
@Composable
private fun HintSet(shown: () -> Boolean, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.drawWithContent { if (shown()) drawContent() },
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** The home screen as a handler sees it when it runs: the newest state and selection, clamped to what exists. */
private class HomeNow(state: LauncherState, selection: HomeSelection) {
    val entries = state.homeEntries
    val actions = state.systemActions
    val hasPlayer = state.nowPlaying != null
    val tileCount = entries.size + 1 // + all apps
    val tile = selection.tile.coerceIn(0, tileCount - 1)
    val top = if (hasPlayer) selection.top.coerceIn(0, 1) else 0
    val sys = if (actions.isEmpty()) -1 else selection.sys.coerceIn(0, actions.lastIndex)
}

/** Presses on the player counted so far, and the pending action that fires after the press gap. */
private class PlayerPresses(val count: Int = 0, val job: kotlinx.coroutines.Job? = null)

/**
 * Name of the selected dock button above the dock (empty outside it). Its own composable, so a selection change
 * recomposes only this label.
 */
@Composable
private fun DockLabel(selection: HomeSelection, actions: List<SystemAction>) {
    val labelFade = remember { MotionScheme.standard() }.defaultEffectsSpec<Float>()
    val color = MaterialTheme.colorScheme.primary
    val style = MaterialTheme.typography.titleSmall
    // One label per button, all laid out once: a move only fades them in and out in the draw phase, with no
    // recomposition and no text layout.
    val alphas = remember(actions) { actions.map { Animatable(0f) } }
    LaunchedEffect(alphas) {
        snapshotFlow { if (selection.zone == Zone.SYSTEM && actions.isNotEmpty()) selection.sys.coerceIn(0, actions.lastIndex) else -1 }
            .collectLatest { selected ->
                coroutineScope { alphas.forEachIndexed { i, a -> launch { a.animateTo(if (i == selected) 1f else 0f, labelFade) } } }
            }
    }
    // The selection announcer names the button for TalkBack.
    Box(Modifier.height(24.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        actions.forEachIndexed { i, action ->
            BasicText(text = stringResource(action.label), style = style, color = { color.copy(alpha = alphas[i].value) })
        }
    }
}

/**
 * Tells TalkBack what is selected on the home screen. The home screen moves its own selection (one focusable area
 * for the whole screen), so TalkBack wouldn't know about it; this invisible node names the selected tile, button,
 * profile or player and announces each change while TalkBack is on. Its own composable: a move recomposes only this.
 */
@Composable
private fun SelectionAnnouncer(selection: HomeSelection, entries: List<CatalogEntry>, actions: List<SystemAction>, profile: String, player: NowPlaying?) {
    val allApps = stringResource(R.string.all_apps)
    val actionLabels = actions.map { stringResource(it.label) }
    val label by remember(entries, actionLabels, profile, player, allApps) {
        derivedStateOf {
            when (selection.zone) {
                Zone.APPS -> entries.getOrNull(selection.tile)?.name ?: allApps
                Zone.SYSTEM -> actionLabels.getOrNull(selection.sys.coerceIn(0, (actionLabels.size - 1).coerceAtLeast(0))).orEmpty()
                Zone.TOP -> if (selection.top == 1 && player != null) listOf(player.title, player.artist).filter { it.isNotBlank() }.joinToString(", ") else profile
            }
        }
    }
    // A live region isn't read on the TV (the home screen keeps the accessibility focus), so the name is announced
    // while a screen reader (a spoken-feedback service such as TalkBack) is on.
    val view = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(label) {
        val a11y = view.context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        @Suppress("DEPRECATION")
        val speaking = a11y?.isEnabled == true && a11y.getEnabledAccessibilityServiceList(
            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_SPOKEN,
        ).isNotEmpty()
        if (label.isNotEmpty() && speaking) view.announceForAccessibility(label)
    }
    Box(Modifier.size(1.dp).semantics { contentDescription = label })
}
