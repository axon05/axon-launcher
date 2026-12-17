package app.axon.launcher.ui

import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import app.axon.launcher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.SettingsInputHdmi
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.axon.launcher.AppArt
import app.axon.launcher.CatalogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Corner radii from the M3 shape scale: large (16 dp) for home tiles, medium (12 dp) for grid tiles. */
/** Home tile corner radius, also used for search posters and app cards. */
internal val HomeTileCorner = 16.dp
private val GridTileCorner = 12.dp

/** Tile artwork filling the whole card. Loaded once per app and cached by [AppArt]. */
@Composable
private fun TileArtwork(entry: CatalogEntry, appArt: AppArt, tileSize: Dp) {
    val scheme = MaterialTheme.colorScheme
    if (entry.kind == "input") {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.SettingsInputHdmi,
                contentDescription = null,
                tint = scheme.onSecondaryContainer,
                modifier = Modifier.size(tileSize * 0.42f),
            )
        }
        return
    }
    val art by produceState(initialValue = appArt.cached(entry.appId), key1 = entry.appId, key2 = appArt.generation.intValue) {
        if (value == null || value !== appArt.cached(entry.appId)) value = withContext(Dispatchers.IO) { appArt.load(entry.appId) }
    }
    val image = art?.image
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = entry.name,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.Low,
            modifier = Modifier.fillMaxSize(),
        )
    } else if (art != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = entry.name.take(1).uppercase(),
                style = MaterialTheme.typography.displayMedium,
                color = scheme.onSecondaryContainer,
            )
        }
    }
}

/** Selection frame around the card (primary -> tertiary gradient), draw phase only. Animates only while the selection moves. */
internal fun Modifier.selectionFrame(progress: State<Float>, primary: Color, tertiary: Color, corner: Dp, width: Dp = 4.dp, gap: Dp = 3.dp): Modifier =
    drawWithCache {
        val brush = Brush.linearGradient(listOf(primary, tertiary))
        onDrawWithContent {
        drawContent()
        val p = progress.value.coerceIn(0f, 1.2f)
        if (p <= 0.01f) return@onDrawWithContent
        val w = width.toPx() * p.coerceAtMost(1f)
        val o = gap.toPx() * p + w / 2f
        drawRoundRect(
            brush = brush,
            alpha = p.coerceAtMost(1f),
            topLeft = Offset(-o, -o),
            size = Size(size.width + 2 * o, size.height + 2 * o),
            cornerRadius = CornerRadius(corner.toPx() + o),
            style = Stroke(width = w),
        )
        }
    }

@Composable
private fun RunningBadge(modifier: Modifier) {
    Badge(
        modifier = modifier.padding(8.dp),
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) { Text(stringResource(R.string.running), style = MaterialTheme.typography.labelSmall) }
}

/** Home row tile. Not focusable; the home screen owns the selection and passes [selected]. */
@Composable
fun HomeTile(
    entry: CatalogEntry?,
    appArt: AppArt,
    /** Read only by the animation and in the draw phase, so a move doesn't recompose the tile. */
    selected: () -> Boolean,
    running: Boolean,
    pulse: State<Color>,
    tileSize: Dp,
    modifier: Modifier = Modifier,
    /** Edit mode: the tile is lifted (bigger, with shadow) while it's being moved. */
    moving: Boolean = false,
    /** While moving: arrows on the sides it can still go to (towards the start, towards the end). */
    canMoveStart: Boolean = false,
    canMoveEnd: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val lift = animateFloatAsState(if (moving) 1f else 0f, motion.fastSpatialSpec(), label = "tileLift")
    TraceRecompose("HomeTile")
    val frame = selectionProgress(selected)
    Box(
        modifier = modifier
            .size(tileSize)
            .graphicsLayer {
                val l = lift.value
                val s = 1f + 0.025f * frame.value.coerceAtLeast(0f) + 0.08f * l
                scaleX = s
                scaleY = s
                translationY = -10.dp.toPx() * l
                shadowElevation = 18.dp.toPx() * l.coerceAtLeast(0f)
                shape = RoundedCornerShape(HomeTileCorner)
                clip = false
            },
    ) {
        // The frame belongs to the card; the move arrows come after it, so they are drawn on top of the frame.
        Box(Modifier.fillMaxSize().selectionFrame(frame, scheme.primary, scheme.tertiary, HomeTileCorner)) {
            Card(
                modifier = Modifier.fillMaxSize(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = if (entry == null) scheme.surfaceContainerHigh else scheme.secondaryContainer,
                ),
            ) {
                if (entry == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        // An Icon whose tint is chosen while drawing.
                        val painter = rememberVectorPainter(Icons.Rounded.Apps)
                        val label = stringResource(R.string.all_apps)
                        val selectedTint = ColorFilter.tint(scheme.primary)
                        val restTint = ColorFilter.tint(scheme.onSurfaceVariant)
                        Box(
                            Modifier
                                .size(tileSize * 0.4f)
                                .semantics { contentDescription = label; role = Role.Image }
                                .drawBehind { with(painter) { draw(size, colorFilter = if (selected()) selectedTint else restTint) } },
                        )
                    }
                } else {
                    TileArtwork(entry, appArt, tileSize)
                }
            }
        }
        if (moving || lift.value > 0f) {
            MoveArrow(start = true, shown = canMoveStart, lift = lift, modifier = Modifier.align(Alignment.CenterStart))
            MoveArrow(start = false, shown = canMoveEnd, lift = lift, modifier = Modifier.align(Alignment.CenterEnd))
        }
    }
}

/**
 * A round handle on the edge of a lifted tile, pointing where it can still be moved. It comes in with the lift
 * and fades out at the end of the row. Decorative: the label and the hints already say what the keys do.
 */
@Composable
private fun MoveArrow(start: Boolean, shown: Boolean, lift: State<Float>, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val visible = animateFloatAsState(if (shown) 1f else 0f, MaterialTheme.motionScheme.fastEffectsSpec(), label = "moveArrow")
    Box(
        modifier
            // Centred on the tile's edge, half over the gap to the neighbour.
            .offset(x = if (start) -MOVE_ARROW / 2 else MOVE_ARROW / 2)
            .size(MOVE_ARROW)
            .graphicsLayer {
                val a = (visible.value * lift.value).coerceIn(0f, 1f)
                alpha = a
                scaleX = 0.6f + 0.4f * a
                scaleY = 0.6f + 0.4f * a
            }
            .background(scheme.primary, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (start) Icons.AutoMirrored.Rounded.KeyboardArrowLeft else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = scheme.onPrimary,
            modifier = Modifier.size(MOVE_ARROW * 0.75f),
        )
    }
}

private val MOVE_ARROW = 40.dp

/**
 * Focusable card for the all apps grid. OK is handled on release: a menu opened on key down would get the
 * key up and trigger its first item.
 */
@Composable
fun AppTileCard(
    entry: CatalogEntry,
    appArt: AppArt,
    isRunning: Boolean,
    pulse: State<Color>,
    tileSize: Dp,
    focusable: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val frame = animateFloatAsState(if (focused) 1f else 0f, motion.fastSpatialSpec(), label = "gridFrame")
    var okDownAt by remember { mutableLongStateOf(-1L) }
    var longPress by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(tileSize)
            .selectionFrame(frame, scheme.primary, scheme.tertiary, GridTileCorner),
    ) {
        Card(
            onClick = onClick,
            interactionSource = interaction,
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = scheme.secondaryContainer),
            modifier = Modifier
                .fillMaxSize()
                .tapOrHold(onTap = null, onHold = onLongClick)
                .focusProperties { canFocus = focusable }
                .onPreviewKeyEvent { e ->
                    if (e.key !in OK_KEYS) return@onPreviewKeyEvent false
                    val native = e.nativeKeyEvent
                    when (e.type) {
                        KeyEventType.KeyDown -> if (native.repeatCount == 0) {
                            okDownAt = SystemClock.uptimeMillis(); longPress = false
                        } else if (!longPress && okDownAt >= 0 && (native.isLongPress || SystemClock.uptimeMillis() - okDownAt >= 500)) {
                            longPress = true
                            onLongClick() // opens while still held, like on the home row
                        }
                        KeyEventType.KeyUp -> {
                            if (okDownAt >= 0 && !longPress) onClick()
                            okDownAt = -1L
                            longPress = false
                        }
                    }
                    true
                },
        ) {
            TileArtwork(entry, appArt, tileSize)
        }
    }
}
