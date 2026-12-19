@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package app.axon.launcher.ui

import app.axon.launcher.R
import androidx.compose.material3.Button
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MotionScheme
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.graphics.shapes.RoundedPolygon
import app.axon.launcher.AppArt
import app.axon.launcher.CatalogEntry
import app.axon.launcher.ContentOffer
import app.axon.launcher.ContentSearch
import app.axon.launcher.ContentTitle
import app.axon.launcher.GoogleTv
import app.axon.launcher.UiSounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val MAX_APP_HITS = 8
private const val TYPING_PAUSE_MS = 350L
private const val PLAY_STORE_ID = "com.android.vending"
/** Home top bar geometry (24 dp margins around the 68 dp player row); the search bar replaces the player. */
/** Search bar size matches the player (460 dp wide, 8 + 52 + 8 dp high). */
private val SEARCH_BAR_WIDTH = 460.dp
/** Corner radius large enough to make any chip a full pill. */
private val PILL = 200.dp
private val SEARCH_BAR_HEIGHT = 68.dp

/** Shares layout with the home screen: the search bar takes the player's spot, results take the app row and dock area. */
@Stable
class SearchBridge {
    var topBarBounds by mutableStateOf(Rect.Zero)
    var resultsBounds by mutableStateOf(Rect.Zero)
}

/** Vertical scroll for the results never moves on its own; rows are snapped one by one instead. */
private object NoBringIntoView : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/** Places content from the top of [bounds] (root coordinates) down to [bottomInset] above the screen bottom. */
private fun Modifier.inBounds(bottomInset: Dp, bounds: () -> Rect): Modifier = layout { measurable, constraints ->
    val top = bounds().top.roundToInt().coerceAtLeast(0)
    val bottom = constraints.maxHeight - bottomInset.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, (bottom - top).coerceAtLeast(0)))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, top) }
}

/** Card corners match the home tiles, focused or not. */
private val CardCorner = HomeTileCorner
private val CardCornerFocused = HomeTileCorner

private sealed interface Phase {
    data object Idle : Phase
    data object Loading : Phase
    data object Failed : Phase
    data object KeyRejected : Phase
    data class Done(val titles: List<ContentTitle>) : Phase
}

/**
 * The launcher's search. A search bar at the top (keyboard opens right away, mic starts voice search) with results
 * below while typing:
 *  - movies and shows from every streaming service (OK shows details and where to watch),
 *  - installed apps matching the name,
 *  - search inside one app.
 *
 * The focused card grows and gets the gradient frame, round controls morph into M3 shapes, and results rise in
 * one by one. All of it runs in the draw/layer phase, so moving the focus doesn't recompose.
 */
@Composable
fun SearchScreen(
    visible: Boolean,
    apps: List<CatalogEntry>,
    targets: List<GoogleTv.SearchTarget>,
    history: List<String>,
    appArt: AppArt,
    contentSearch: ContentSearch,
    sounds: UiSounds,
    onRemember: (String) -> Unit,
    onClearHistory: () -> Unit,
    onSearchIn: (target: String, query: String) -> Unit,
    onOpenOffer: (ContentTitle, ContentOffer) -> Unit,
    onLaunchApp: (CatalogEntry) -> Unit,
    onVoice: () -> Unit,
    bridge: SearchBridge,
    /** Speech recognizer text plus a counter (a new value means newly spoken). */
    spoken: Pair<Int, String>,
    /** Accessory batteries for the footer. */
    batteries: List<app.axon.launcher.DeviceBattery>,
    /** Stores a TMDB key entered from the banner. */
    onSaveKey: (String) -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    // The bar unfolds from the middle of the top bar, where the player was.
    AnimatedVisibility(visible = visible, enter = EnterTransition.None, exit = ExitTransition.None) {
        // Opening: the home's player, row and dock disappear at once and the search appears in front.
        // Closing: the search disappears at once and the home springs back. They never overlap.
        val bar = Modifier
            .zIndex(1f)
            .animateEnterExit(
                // Scale in place (expand animations would clip the rounded bar into a rectangle). Same size as
                // the player it replaces, so it's opaque from the first frame.
                enter = scaleIn(motion.defaultSpatialSpec(), initialScale = 0.92f),
                exit = ExitTransition.None,
            )
        // Results appear where the app row was (each card animates in).
        val body = Modifier.animateEnterExit(enter = EnterTransition.None, exit = ExitTransition.None)
        SearchContent(apps, targets, history, appArt, contentSearch, sounds, onRemember, onClearHistory, onSearchIn, onOpenOffer, onLaunchApp, onVoice, bar, body, bridge, spoken, batteries, onSaveKey)
    }
}

@Composable
private fun SearchContent(
    apps: List<CatalogEntry>,
    targets: List<GoogleTv.SearchTarget>,
    history: List<String>,
    appArt: AppArt,
    contentSearch: ContentSearch,
    sounds: UiSounds,
    onRemember: (String) -> Unit,
    onClearHistory: () -> Unit,
    onSearchIn: (String, String) -> Unit,
    onOpenOffer: (ContentTitle, ContentOffer) -> Unit,
    onLaunchApp: (CatalogEntry) -> Unit,
    onVoice: () -> Unit,
    barModifier: Modifier,
    bodyModifier: Modifier,
    bridge: SearchBridge,
    spoken: Pair<Int, String>,
    batteries: List<app.axon.launcher.DeviceBattery>,
    onSaveKey: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var fieldValue by remember { mutableStateOf(TextFieldValue("")) }
    val query = fieldValue.text
    val q = query.trim()
    val field = remember { FocusRequester() }
    val firstResult = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var phase by remember { mutableStateOf<Phase>(Phase.Idle) }
    var details by remember { mutableStateOf<ContentTitle?>(null) }
    // Kept while the details animate out.
    var shownDetails by remember { mutableStateOf<ContentTitle?>(null) }
    if (details != null) shownDetails = details
    val posterFocus = remember { HashMap<String, FocusRequester>() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { field.requestFocus() }
        keyboard?.show()
    }

    // Query the catalogue once typing pauses; earlier queries come from the cache. Without a TMDB key the search is
    // done right away (the banner explains why), so focus can move to the apps.
    var catalogue by remember { mutableStateOf(contentSearch.available) }
    LaunchedEffect(q, catalogue) {
        if (q.length < 2) { phase = Phase.Idle; return@LaunchedEffect }
        if (!catalogue) { phase = Phase.Done(emptyList()); return@LaunchedEffect }
        delay(TYPING_PAUSE_MS)
        if (phase !is Phase.Done) phase = Phase.Loading
        phase = try {
            Phase.Done(withContext(Dispatchers.IO) { contentSearch.search(q) })
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // cancelled by a newer keystroke, not an error
        } catch (_: ContentSearch.KeyRejected) {
            Phase.KeyRejected
        } catch (_: Exception) {
            Phase.Failed
        }
    }

    // The picked history chip is gone after searching, so move focus to the first result once it's there.
    var focusResults by remember { mutableStateOf(false) }
    LaunchedEffect(phase, focusResults) {
        if (!focusResults) return@LaunchedEffect
        if (phase is Phase.Done || phase == Phase.Failed || phase == Phase.KeyRejected) {
            withFrameNanos { }
            withFrameNanos { }
            if (runCatching { firstResult.requestFocus() }.isFailure) runCatching { field.requestFocus() }
            focusResults = false
        }
    }

    // Voice input: the recognized text goes into the field and is searched here.
    val spokenAtStart = remember { spoken.first }
    LaunchedEffect(spoken.first) {
        if (spoken.first != spokenAtStart && spoken.second.isNotBlank()) {
            val text = spoken.second.take(100)
            runCatching { field.requestFocus() }
            keyboard?.hide()
            fieldValue = TextFieldValue(text, TextRange(text.length))
            onRemember(text)
            focusResults = true
        }
    }

    val titles = (phase as? Phase.Done)?.titles.orEmpty()
    val appHits = remember(q, apps) {
        if (q.isEmpty()) emptyList()
        else apps.filter { it.kind == "app" && it.name.contains(q, ignoreCase = true) }
            .sortedBy { if (it.name.startsWith(q, ignoreCase = true)) 0 else 1 }
            .take(MAX_APP_HITS)
    }
    val appTargets = remember(targets) { targets.filter { it.id != GoogleTv.GOOGLE } }

    // Back on the poster after the details close. One frame later: until then the details still hold the focus.
    var refocus by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refocus) {
        val id = refocus ?: return@LaunchedEffect
        withFrameNanos { }
        posterFocus[id]?.let { runCatching { it.requestFocus() } }
        refocus = null
    }
    fun closeDetails() {
        sounds.playBack()
        refocus = details?.id
        details = null
    }
    BackHandler(enabled = details != null) { closeDetails() }

    // Restore focus to the card the user was on when coming back to the results.
    val resultsGroup = remember { FocusRequester() }

    Box(Modifier.fillMaxSize()) {
        SearchBar(
            value = fieldValue,
            onValue = { fieldValue = if (it.text.length > 100) it.copy(text = it.text.take(100)) else it },
            field = field,
            onSubmit = {
                // IME search key: close the keyboard and go to the first result.
                onRemember(q)
                keyboard?.hide()
                runCatching { firstResult.requestFocus() }
            },
            onShowKeyboard = { keyboard?.show() },
            onDown = { if (runCatching { firstResult.requestFocus() }.isFailure) focusManager.moveFocus(FocusDirection.Down) },
            onVoice = { sounds.playSelect(); onVoice() },
            // Same spot as the player, centred in the top bar. Position first, then animate.
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset {
                    val b = bridge.topBarBounds
                    IntOffset(0, (b.top + (b.height - SEARCH_BAR_HEIGHT.toPx()) / 2f).roundToInt().coerceAtLeast(0))
                }
                .width(SEARCH_BAR_WIDTH)
                .then(barModifier),
        )

        // Results sit where the app label and row are. Up/down move row by row; down after the last row goes to
        // the dock.
        BoxWithConstraints(
            bodyModifier
                // Down to the screen bottom; rows fade out behind the footer like in all apps.
                .inBounds(bottomInset = 0.dp) { bridge.resultsBounds }
                .focusRequester(resultsGroup)
                .focusRestorer()
                .focusGroup()
                .onPreviewKeyEvent { e ->
                    if (e.key == Key.DirectionDown && e.type == KeyEventType.KeyDown && details == null) {
                        if (!focusManager.moveFocus(FocusDirection.Down)) sounds.playEdge()
                        true
                    } else false
                },
        ) {
            val areaH = maxHeight
            // Compact cards: more rows and columns instead of bigger cards.
            val posterH = 150.dp
            val appSize = 96.dp
            if (q.isEmpty()) {
                if (history.isEmpty()) {
                    EmptyHint()
                } else {
                    RecentSearches(
                        history = history,
                        firstChip = firstResult,
                        onPick = { picked ->
                            sounds.playSelect()
                            // The chip disappears with the new query. Focus the field first (like typing) so it
                            // never gets focus with text that isn't laid out yet.
                            runCatching { field.requestFocus() }
                            keyboard?.hide()
                            onRemember(picked)
                            fieldValue = TextFieldValue(picked, TextRange(picked.length))
                            focusResults = true
                        },
                        onClear = { sounds.playBack(); onClearHistory(); runCatching { field.requestFocus() } },
                    )
                }
            } else {
                // Few sections, so compose all of them (up/down always find the next row). When focus moves to
                // another row, scroll just enough to show the whole row including its header.
                val scroll = rememberScrollState()
                val scope = rememberCoroutineScope()
                // Area above the footer; a selected row always fits here.
                val areaPx = with(LocalDensity.current) { (areaH - FOOTER_HEIGHT).toPx() }
                val sectionTop = remember { HashMap<Int, Pair<Int, Int>>() }
                // Standard spring without overshoot, otherwise the row above would flash in.
                val scrollSpec = remember { MotionScheme.standard().defaultSpatialSpec<Float>() }
                // Only this list controls vertical scrolling; the horizontal rows keep the default bring-into-view.
                val rowBringIntoView = LocalBringIntoViewSpec.current
                LaunchedEffect(q) { scroll.scrollTo(0) }
                @Composable
                fun Section(index: Int, header: @Composable () -> Unit, content: @Composable () -> Unit) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { c ->
                                val y = c.positionInParent().y.roundToInt()
                                sectionTop[index] = y to c.size.height
                            }
                            .onFocusChanged {
                                if (!it.hasFocus) return@onFocusChanged
                                val (top, h) = sectionTop[index] ?: return@onFocusChanged
                                // If everything up to this row fits, don't scroll; otherwise put the row's header
                                // at the top edge.
                                val target = (if (top + h <= areaPx) 0 else top).coerceIn(0, scroll.maxValue)
                                val now = scroll.value
                                if (target != now) scope.launch { scroll.animateScrollTo(target, scrollSpec) }
                            },
                    ) {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowBringIntoView) {
                            header()
                            content()
                        }
                    }
                }
                CompositionLocalProvider(LocalBringIntoViewSpec provides NoBringIntoView) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    var index = 0
                    if (!catalogue && q.isNotEmpty()) KeyBanner(firstResult, sounds) { k ->
                        onSaveKey(k)
                        catalogue = contentSearch.available
                        focusResults = true
                    }
                    if (catalogue) {
                        val titlesIndex = index++
                        Section(
                            titlesIndex,
                            { SectionHeader(stringResource(R.string.search_titles), MaterialShapes.Sunny, Icons.Rounded.Movie, titles.size.takeIf { it > 0 }?.toString()) },
                        ) {
                            when (val p = phase) {
                                // One letter: no search yet, so no spinner either.
                                Phase.Idle -> Notice(Icons.Rounded.Search, stringResource(R.string.search_one_more))
                                Phase.Loading -> Row(
                                    Modifier.padding(horizontal = 48.dp).height(posterH),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    // Expressive loading indicator, on its own surface: it keeps moving while results arrive.
                                    SurfaceLoadingIndicator(size = 56.dp)
                                    Text(stringResource(R.string.search_loading), style = type.bodyLargeEmphasized, color = scheme.onSurfaceVariant)
                                }
                                Phase.Failed -> Notice(Icons.Rounded.CloudOff, stringResource(R.string.search_failed))
                                Phase.KeyRejected -> Notice(Icons.Rounded.Key, stringResource(R.string.search_key_rejected))
                                is Phase.Done -> if (p.titles.isEmpty()) {
                                    Notice(Icons.Rounded.Movie, stringResource(R.string.search_no_titles, q))
                                } else {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
                                    ) {
                                        itemsIndexed(p.titles, key = { _, t -> t.id }) { i, t ->
                                            val fr = remember(t.id) { posterFocus.getOrPut(t.id) { FocusRequester() } }
                                            PosterCard(
                                                title = t,
                                                appArt = appArt,
                                                contentSearch = contentSearch,
                                                height = posterH,
                                                modifier = Modifier
                                                    .riseIn(i, t.id)
                                                    .focusRequester(fr)
                                                    .then(if (i == 0) Modifier.focusRequester(firstResult) else Modifier),
                                                onClick = { sounds.playMenu(); onRemember(q); details = t },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (appHits.isNotEmpty()) {
                        val appsIndex = index++
                        run {
                            Section(appsIndex, { SectionHeader(stringResource(R.string.search_apps), MaterialShapes.Cookie4Sided, Icons.Rounded.Apps) }) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
                                ) {
                                    itemsIndexed(appHits, key = { _, e -> e.appId }) { i, entry ->
                                        AppCard(
                                            appId = entry.appId,
                                            label = entry.name,
                                            appArt = appArt,
                                            size = appSize,
                                            modifier = Modifier
                                                .riseIn(i, "app:" + entry.appId)
                                                .then(if (i == 0 && titles.isEmpty() && catalogue) Modifier.focusRequester(firstResult) else Modifier),
                                        ) { sounds.playSelect(); onRemember(q); onLaunchApp(entry) }
                                    }
                                }
                            }
                        }
                    }
                    if (appTargets.isNotEmpty()) {
                        val inAppIndex = index++
                        run {
                            Section(inAppIndex, { SectionHeader(stringResource(R.string.search_in_app), MaterialShapes.Clover4Leaf, Icons.Rounded.Widgets) }) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
                                ) {
                                    itemsIndexed(appTargets, key = { _, t -> t.id }) { i, t ->
                                        AppCard(appId = t.id, label = "In ${t.name}", appArt = appArt, size = appSize, modifier = Modifier.riseIn(i, "in:" + t.id)) {
                                            sounds.playSelect(); onRemember(q); onSearchIn(t.id, q)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // Space below the last row so it can scroll up like the others.
                    Spacer(Modifier.height(areaH))
                }
                }
            }
        }

        // Shared footer (same spot as on the home screen), above the results.
        ScreenFooter(batteries, bodyModifier.align(Alignment.BottomCenter)) {
            KeyHint(keyLabel = stringResource(R.string.key_back), actionLabel = stringResource(R.string.act_close))
            KeyHint(keyLabel = "OK", actionLabel = stringResource(R.string.act_select))
        }

        // Details: scrim drawn as colour (no layer); the card springs up from below.
        Scrim(details != null, onTap = ::closeDetails)
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = details != null,
            enter = slideInVertically(motion.defaultSpatialSpec()) { it / 3 } +
                scaleIn(motion.defaultSpatialSpec(), initialScale = 0.86f) + fadeIn(motion.fastEffectsSpec()),
            exit = slideOutVertically(motion.fastSpatialSpec()) { it / 4 } +
                scaleOut(motion.fastSpatialSpec(), targetScale = 0.92f) + fadeOut(motion.fastEffectsSpec()),
            modifier = Modifier.align(Alignment.Center),
        ) {
            shownDetails?.let { t ->
                TitleDetails(
                    title = t,
                    appArt = appArt,
                    contentSearch = contentSearch,
                    onOpen = { offer -> sounds.playSelect(); onOpenOffer(t, offer) },
                    onClose = ::closeDetails,
                    holdFocus = details != null,
                )
            }
        }
    }
}

// ───────────────────────────── Motion & shape helpers ─────────────────────────────

/** Focus state of a control plus a 0 -> 1 spring progress for animations. */
@Composable
private fun focusProgress(interaction: MutableInteractionSource): Pair<Boolean, State<Float>> {
    val focused by interaction.collectIsFocusedAsState()
    val p = animateFloatAsState(if (focused) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "searchFocus")
    return focused to p
}

/** Focused card: grows by [grow], corners go from [rest] to [focusedCorner], gradient frame around it. Follows [p] in the draw phase. */
@Composable
private fun Modifier.expressiveFocus(p: State<Float>, rest: Dp = CardCorner, focusedCorner: Dp = CardCornerFocused, grow: Float = 0.07f): Modifier {
    val scheme = MaterialTheme.colorScheme
    return this
        .graphicsLayer { val s = 1f + grow * p.value; scaleX = s; scaleY = s }
        .drawWithCache {
            val brush = Brush.linearGradient(listOf(scheme.primary, scheme.tertiary))
            onDrawWithContent {
                drawContent()
                val v = p.value.coerceIn(0f, 1.2f)
                if (v > 0.01f) {
                    val w = 4.dp.toPx() * v.coerceAtMost(1f)
                    val o = 3.dp.toPx() * v + w / 2f
                    // Same radius as the clip below (more than half the height becomes a full pill).
                    val corner = minOf(lerp(rest, focusedCorner, v.coerceIn(0f, 1f)).toPx(), size.minDimension / 2f)
                    drawRoundRect(
                        brush = brush,
                        alpha = v.coerceAtMost(1f),
                        topLeft = Offset(-o, -o),
                        size = Size(size.width + 2 * o, size.height + 2 * o),
                        cornerRadius = CornerRadius(corner + o),
                        style = Stroke(w),
                    )
                }
            }
        }
        .graphicsLayer {
            shape = RoundedCornerShape(lerp(rest, focusedCorner, p.value.coerceIn(0f, 1f)))
            clip = true
        }
}

/** Results animate in one after another (staggered by [index]), once per [key]. */
@Composable
private fun Modifier.riseIn(index: Int, key: Any): Modifier {
    val progress = remember(key) { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(key) {
        delay(index.coerceAtMost(8) * 45L)
        progress.animateTo(1f, spec)
    }
    return graphicsLayer {
        val v = progress.value
        translationY = (1f - v) * 36.dp.toPx()
        val s = 0.9f + 0.1f * v
        scaleX = s
        scaleY = s
        // Card-sized layer only while animating.
        alpha = v.coerceIn(0f, 1f)
    }
}

/** Round control whose background morphs from a circle into [shape] when focused (like the dock buttons). */
@Composable
private fun MorphButton(icon: ImageVector, label: String, shape: RoundedPolygon, size: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val (focused, p) = focusProgress(interaction)
    val tint by animateColorAsState(if (focused) scheme.onPrimary else scheme.onSurfaceVariant, MaterialTheme.motionScheme.fastEffectsSpec(), label = "morphTint")
    Box(
        modifier
            .size(size)
            .graphicsLayer { val s = 1f + 0.1f * p.value; scaleX = s; scaleY = s }
            .morphBackground(p, rest = scheme.surfaceContainerHigh, selectedFill = scheme.primary, selectedShape = shape)
            .ignoreForeignOkPress()
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(size * 0.44f)) }
}

// ───────────────────────────── Parts ─────────────────────────────

/**
 * Search bar in the top bar. The search icon morphs into a sunny shape while the field is focused, the mic into a
 * cookie. Right at the end of the text goes to the mic, left goes back; down goes to the results.
 */
@Composable
private fun SearchBar(
    value: TextFieldValue,
    onValue: (TextFieldValue) -> Unit,
    field: FocusRequester,
    onSubmit: () -> Unit,
    onShowKeyboard: () -> Unit,
    onDown: () -> Unit,
    onVoice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val motion = MaterialTheme.motionScheme
    val mic = remember { FocusRequester() }
    val interaction = remember { MutableInteractionSource() }
    val (focused, p) = focusProgress(interaction)
    val container by animateColorAsState(
        if (focused) scheme.surfaceContainerHighest else scheme.surfaceContainerHigh, motion.defaultEffectsSpec(), label = "barColor",
    )
    Surface(
        // Same container shape as the player (extra large).
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        modifier = modifier
            .height(SEARCH_BAR_HEIGHT)
            .graphicsLayer { val s = 1f + 0.015f * p.value; scaleX = s; scaleY = s },
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(44.dp).morphBackground(p, rest = Color.Transparent, selectedFill = scheme.primaryContainer, selectedShape = MaterialShapes.Sunny),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = if (focused) scheme.onPrimaryContainer else scheme.onSurfaceVariant)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                val searchHint = stringResource(R.string.search_hint)
                if (value.text.isEmpty()) {
                    Text(searchHint, style = type.titleMedium, color = scheme.onSurfaceVariant, maxLines = 1)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValue,
                    singleLine = true,
                    textStyle = type.titleLargeEmphasized.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    interactionSource = interaction,
                    modifier = Modifier
                        // TalkBack names the empty field like the hint shown in it.
                        .semantics { contentDescription = searchHint }
                        .fillMaxWidth()
                        .focusRequester(field)
                        .onPreviewKeyEvent { e ->
                            val down = e.type == KeyEventType.KeyDown
                            when {
                                // OK reopens the keyboard after it was closed with Back.
                                e.key in OK_KEYS -> { if (e.type == KeyEventType.KeyUp) onShowKeyboard(); true }
                                // Down leaves the field for the results (the field would keep the key otherwise).
                                e.key == Key.DirectionDown -> { if (down) onDown(); true }
                                // Right at the end of the text: move to the mic.
                                e.key == Key.DirectionRight && value.selection.collapsed && value.selection.end >= value.text.length -> {
                                    if (down) runCatching { mic.requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        },
                )
            }
            MorphButton(
                Icons.Rounded.Mic, stringResource(R.string.voice_search), MaterialShapes.Cookie9Sided, 44.dp,
                modifier = Modifier
                    .focusRequester(mic)
                    .onPreviewKeyEvent { e ->
                        val down = e.type == KeyEventType.KeyDown
                        when (e.key) {
                            Key.DirectionLeft -> { if (down) runCatching { field.requestFocus() }; true }
                            Key.DirectionDown -> { if (down) onDown(); true }
                            Key.DirectionUp, Key.DirectionRight -> true
                            else -> false
                        }
                    },
                onClick = onVoice,
            )
        }
    }
}

/** Empty state before typing: a shape that morphs from circle to cookie once, plus a short hint. */
/**
 * Shown instead of the movies and shows row while the TV has no TMDB key: what the key is for, where to get one for
 * free, and a field to enter it right here. It springs in, and the shape behind the key keeps turning and morphing
 * slowly (draw phase only, no recomposition).
 */
@Composable
private fun KeyBanner(field: FocusRequester, sounds: UiSounds, onSave: (String) -> Unit) {
    var key by remember { mutableStateOf("") }
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val enter = remember { Animatable(0f) }
    val spring = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { enter.animateTo(1f, spring) }
    val loop = rememberInfiniteTransition(label = "key")
    val turn by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "turn")
    val morph = loop.animateFloat(0f, 1f, infiniteRepeatable(tween(2_400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "morph")
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer,
        modifier = Modifier
            .padding(horizontal = 48.dp, vertical = 12.dp)
            .fillMaxWidth()
            .graphicsLayer {
                val e = enter.value
                alpha = e.coerceIn(0f, 1f)
                scaleX = 0.92f + 0.08f * e
                scaleY = 0.92f + 0.08f * e
                translationY = (1f - e) * 40f
            },
    ) {
        Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = turn }
                        .morphBackground(morph, rest = scheme.primary, selectedFill = scheme.primary, selectedShape = MaterialShapes.Cookie9Sided),
                )
                Icon(Icons.Rounded.Key, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(36.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.search_key_title), style = type.titleLargeEmphasized)
                Text(stringResource(R.string.search_key_text), style = type.bodyLarge)
                Row(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.OutlinedTextField(
                        value = key,
                        onValueChange = { key = it.filterNot(Char::isWhitespace).take(400) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.tmdb_key_hint)) },
                        textStyle = type.bodyLarge.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                        // No suggestions or autocorrect: the key has to arrive exactly as typed.
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                            autoCorrectEnabled = false,
                            imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (key.length >= 20) { sounds.playSelect(); onSave(key) } }),
                        modifier = Modifier.weight(1f).focusRequester(field),
                    )
                    Button(onClick = { sounds.playSelect(); onSave(key) }, enabled = key.length >= 20) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.save))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHint() {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val morph = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { morph.animateTo(1f, spec) }
    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(96.dp)
                .graphicsLayer { rotationZ = (1f - morph.value) * -40f }
                .morphBackground(morph.asState(), rest = scheme.secondaryContainer, selectedFill = scheme.primaryContainer, selectedShape = MaterialShapes.Cookie9Sided),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Search, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(42.dp)) }
        Text(stringResource(R.string.search_empty_title), style = type.headlineSmallEmphasized, color = scheme.onSurface)
        Text(stringResource(R.string.search_empty_text), style = type.bodyLarge, color = scheme.onSurfaceVariant)
    }
}

/** Recent searches as chips (OK searches again) plus a chip to clear the history. */
@Composable
private fun RecentSearches(history: List<String>, firstChip: FocusRequester, onPick: (String) -> Unit, onClear: () -> Unit) {
    Column {
        SectionHeader(stringResource(R.string.recent_searches), MaterialShapes.Cookie7Sided, Icons.Rounded.History)
        FlowRow(
            Modifier.padding(horizontal = 48.dp, vertical = 14.dp),
            // Room for the focus frame (7 dp outside the chip) between chips.
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            history.forEachIndexed { i, h ->
                HistoryChip(
                    icon = Icons.Rounded.History,
                    text = h,
                    modifier = Modifier.riseIn(i, "h:$h").then(if (i == 0) Modifier.focusRequester(firstChip) else Modifier),
                ) { onPick(h) }
            }
            HistoryChip(icon = Icons.Rounded.DeleteSweep, text = stringResource(R.string.clear_history), subtle = true, modifier = Modifier.riseIn(history.size, "h:clear"), onClick = onClear)
        }
    }
}

/** Chip: a pill that fills and grows slightly when focused, with the gradient frame. */
@Composable
private fun HistoryChip(icon: ImageVector, text: String, modifier: Modifier = Modifier, subtle: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val (focused, p) = focusProgress(interaction)
    val rest = if (subtle) scheme.surfaceContainer else scheme.surfaceContainerHigh
    val container by animateColorAsState(if (focused) scheme.secondaryContainer else rest, MaterialTheme.motionScheme.fastEffectsSpec(), label = "chipColor")
    val content = if (focused) scheme.onSecondaryContainer else if (subtle) scheme.onSurfaceVariant else scheme.onSurface
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RectangleShape,
        color = container,
        modifier = modifier
            // 48 dp is Android's minimum touch target; a smaller chip gets laid out at 48 dp anyway and the pill
            // would be cut off at the top and bottom.
            .height(48.dp)
            .ignoreForeignOkPress()
            // Stays a pill when focused and only grows a little, so it doesn't run into its neighbours.
            .expressiveFocus(p, rest = PILL, focusedCorner = PILL, grow = 0.03f),
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.labelLargeEmphasized, color = content, maxLines = 1)
        }
    }
}

/** Section header with a small shape icon, emphasized type and an optional count. */
@Composable
private fun SectionHeader(text: String, shape: RoundedPolygon, icon: ImageVector, count: String? = null) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.padding(start = 48.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(28.dp).clip(shape.toShape()).background(scheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(16.dp)) }
        Text(text, style = MaterialTheme.typography.titleMediumEmphasized, color = scheme.onSurface)
        if (count != null) {
            Box(Modifier.clip(CircleShape).background(scheme.secondaryContainer).padding(horizontal = 8.dp, vertical = 2.dp)) {
                Text(count, style = MaterialTheme.typography.labelMedium, color = scheme.onSecondaryContainer)
            }
        }
    }
}

@Composable
private fun Notice(icon: ImageVector, text: String) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 48.dp).height(80.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(scheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
        Text(text, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
    }
}

/** Movie or show: poster (2:3), title and year, with icons of the installed apps that have it. */
@Composable
private fun PosterCard(title: ContentTitle, appArt: AppArt, contentSearch: ContentSearch, height: Dp, modifier: Modifier, onClick: () -> Unit) {
    val width = height * 2f / 3f
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val (focused, p) = focusProgress(interaction)
    Column(modifier.width(width), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            shape = RectangleShape,
            color = scheme.surfaceContainerHigh,
            modifier = Modifier
                .size(width, height)
                .ignoreForeignOkPress()
                .expressiveFocus(p),
        ) {
            Box {
                Poster(title.posterUrl, contentSearch, Modifier.fillMaxSize())
                if (title.offers.isNotEmpty()) {
                    Row(Modifier.align(Alignment.BottomStart).padding(6.dp), horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                        title.offers.take(3).forEach { o ->
                            Box(Modifier.size(26.dp).clip(CircleShape).background(scheme.surface).padding(2.dp)) {
                                AppThumb(o.appId, appArt, 22.dp, CircleShape)
                            }
                        }
                    }
                }
            }
        }
        Text(
            title.title,
            style = if (focused) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
            color = if (focused) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            listOfNotNull(title.year.takeIf { it > 0 }?.toString(), if (title.show) stringResource(R.string.kind_show) else stringResource(R.string.kind_movie)).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.offset(y = (-4).dp),
        )
    }
}

@Composable
private fun Poster(url: String, contentSearch: ContentSearch, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val image by produceState(initialValue = null as ImageBitmap?, key1 = url) {
        value = withContext(Dispatchers.IO) { contentSearch.poster(url)?.asImageBitmap() }
    }
    Box(modifier.background(scheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        val bmp = image
        if (bmp != null) Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Rounded.Movie, contentDescription = null, tint = scheme.onSurfaceVariant)
    }
}

/** App tile with a label below, for the Apps and Search in an app rows. */
@Composable
private fun AppCard(appId: String, label: String, appArt: AppArt, size: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val (focused, p) = focusProgress(interaction)
    Column(modifier.width(size), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            shape = RectangleShape,
            color = scheme.secondaryContainer,
            modifier = Modifier
                .size(size)
                .ignoreForeignOkPress()
                .expressiveFocus(p),
        ) { AppThumb(appId, appArt, size, RectangleShape) }
        Text(
            label,
            style = if (focused) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
            color = if (focused) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Focusable row: the leading icon morphs from circle to cookie and the row lifts slightly. */
@Composable
private fun ResultRow(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val (focused, p) = focusProgress(interaction)
    val container by animateColorAsState(
        if (focused) scheme.secondaryContainer else scheme.surfaceContainer, MaterialTheme.motionScheme.fastEffectsSpec(), label = "rowColor",
    )
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RectangleShape,
        color = container,
        modifier = modifier
            .fillMaxWidth()
            .ignoreForeignOkPress()
            .expressiveFocus(p, rest = 16.dp, focusedCorner = 28.dp, grow = 0.015f),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                Modifier.size(44.dp).morphBackground(p, rest = scheme.primaryContainer, selectedFill = scheme.primary, selectedShape = MaterialShapes.Cookie9Sided),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, contentDescription = null, tint = if (focused) scheme.onPrimary else scheme.onPrimaryContainer) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMediumEmphasized, color = if (focused) scheme.onSecondaryContainer else scheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = if (focused) scheme.onSecondaryContainer else scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Details over the results: poster, year, description and one button per installed app that has the title
 * (subscription, free, rent...). The first button gets focus; Back returns to the results.
 */
@Composable
private fun TitleDetails(
    title: ContentTitle,
    appArt: AppArt,
    contentSearch: ContentSearch,
    onOpen: (ContentOffer) -> Unit,
    onClose: () -> Unit,
    /** While open, focus stays inside; when closing, it may go back to the results. */
    holdFocus: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val first = remember(title.id) { FocusRequester() }
    LaunchedEffect(title.id) { withFrameNanos { }; runCatching { first.requestFocus() } }

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = scheme.surfaceContainerHigh,
        // Keep focus inside the details (Back closes them).
        modifier = Modifier
            .width(800.dp)
            .focusProperties { onExit = { if (holdFocus) cancelFocusChange() } }
            .focusGroup(),
    ) {
        Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Poster(title.posterUrl, contentSearch, Modifier.size(180.dp, 270.dp).clip(MaterialTheme.shapes.extraLarge))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title.title, style = type.headlineMediumEmphasized, color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOfNotNull(title.year.takeIf { it > 0 }?.toString(), if (title.show) stringResource(R.string.kind_show) else stringResource(R.string.kind_movie)).forEach { chip ->
                        Box(Modifier.clip(CircleShape).background(scheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 4.dp)) {
                            Text(chip, style = type.labelLarge, color = scheme.onSecondaryContainer)
                        }
                    }
                }
                if (title.description.isNotBlank()) {
                    Text(title.description, style = type.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(4.dp))
                if (title.offers.isNotEmpty()) {
                    Text(stringResource(R.string.watch_with), style = type.titleSmallEmphasized, color = scheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        title.offers.forEachIndexed { i, offer ->
                            OfferButton(offer, appArt, if (i == 0) Modifier.focusRequester(first) else Modifier) { onOpen(offer) }
                        }
                    }
                } else {
                    Text(stringResource(R.string.not_available), style = type.bodyLarge, color = scheme.onSurface)
                    Box(Modifier.width(380.dp)) {
                        HistoryChip(Icons.Rounded.Close, stringResource(R.string.act_close), modifier = Modifier.focusRequester(first), onClick = onClose)
                    }
                }
                if (title.elsewhere.isNotEmpty()) {
                    Text(stringResource(R.string.also_on, title.elsewhere.joinToString(", ")), style = type.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Offer button ("Netflix · Subscription"): morphs from a pill to a rounder square when focused and fills with primary. */
@Composable
private fun OfferButton(offer: ContentOffer, appArt: AppArt, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val (focused, p) = focusProgress(interaction)
    val container by animateColorAsState(if (focused) scheme.primary else scheme.secondaryContainer, MaterialTheme.motionScheme.fastEffectsSpec(), label = "offerColor")
    val content = if (focused) scheme.onPrimary else scheme.onSecondaryContainer
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RectangleShape,
        color = container,
        modifier = modifier
            .ignoreForeignOkPress()
            .expressiveFocus(p, rest = 26.dp, focusedCorner = 14.dp, grow = 0.06f),
    ) {
        Row(
            Modifier.padding(start = 6.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AppThumb(offer.appId, appArt, 40.dp, CircleShape)
            Column {
                Text(offer.service, style = MaterialTheme.typography.labelLargeEmphasized, color = content)
                Text(stringResource(offer.kind.label), style = MaterialTheme.typography.labelSmall, color = content)
            }
        }
    }
}

/** The app's tile art from the shared cache. The Play Store icon is transparent, so it's centred on white. */
@Composable
private fun AppThumb(appId: String, appArt: AppArt, size: Dp, shape: Shape) {
    val scheme = MaterialTheme.colorScheme
    if (appId == PLAY_STORE_ID) {
        val context = LocalContext.current
        val px = with(androidx.compose.ui.platform.LocalDensity.current) { (size * 0.62f).roundToPx() }.coerceAtLeast(16)
        val icon by produceState(initialValue = null as ImageBitmap?, key1 = px) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val d = context.packageManager.getApplicationIcon(appId)
                    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                    d.setBounds(0, 0, px, px)
                    d.draw(Canvas(bmp))
                    bmp.asImageBitmap()
                }.getOrNull()
            }
        }
        Box(Modifier.size(size).clip(shape).background(Color.White), contentAlignment = Alignment.Center) {
            icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(size * 0.62f)) }
        }
        return
    }
    val image by produceState(initialValue = appArt.cached(appId)?.image as ImageBitmap?, key1 = appId) {
        if (value == null) value = withContext(Dispatchers.IO) { runCatching { appArt.load(appId).image }.getOrNull() }
    }
    Box(Modifier.size(size).clip(shape).background(scheme.secondaryContainer), contentAlignment = Alignment.Center) {
        val bmp = image
        if (bmp != null) Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Rounded.Apps, contentDescription = null, tint = scheme.onSecondaryContainer)
    }
}
