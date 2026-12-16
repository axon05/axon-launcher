@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.axon.launcher.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon

/*
 * Motion and shapes, all from Material 3 Expressive (MaterialTheme.motionScheme and MaterialShapes).
 *
 * Performance note for the Google TV Streamer: never fade large areas. A layer with alpha < 1 is rendered into an
 * offscreen buffer every frame, which the Streamer's GPU can't afford full-screen. Large things move or scale;
 * fades are drawn as colour alpha (see [Scrim]) or kept to small elements.
 */

/** Animates 0 -> 1 when [selected] turns on, with the expressive spatial spring (slight overshoot). */
@Composable
fun selectionProgress(selected: Boolean): State<Float> =
    animateFloatAsState(if (selected) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "selection")

/**
 * Same animation, but [selected] is read only in a coroutine, never in composition: a selection change starts the
 * animation without recomposing the caller. Read the result in the layout or draw phase.
 */
@Composable
fun selectionProgress(selected: () -> Boolean): State<Float> {
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val latest = rememberUpdatedState(selected)
    val progress = remember { Animatable(if (Snapshot.withoutReadObservation { selected() }) 1f else 0f) }
    LaunchedEffect(progress) {
        snapshotFlow { latest.value() }.collectLatest { progress.animateTo(if (it) 1f else 0f, spec) }
    }
    return progress.asState()
}

/**
 * Shape morph behind a round control: a circle at rest that turns into [selectedShape] as [progress] goes to 1,
 * with the fill going from [rest] to [selectedFill] and an outline. Draw phase only, no recomposition or layers.
 */
@Composable
fun Modifier.morphBackground(
    progress: State<Float>,
    rest: Color,
    selectedFill: Color,
    outline: State<Color>? = null,
    selectedShape: RoundedPolygon = MaterialShapes.Cookie9Sided,
): Modifier {
    val morph = remember(selectedShape) { Morph(MaterialShapes.Circle, selectedShape) }
    return drawWithCache {
        val path = Path()
        val matrix = Matrix()
        onDrawBehind {
            val p = progress.value
            // At rest with a transparent fill there's nothing to draw: skip the morph.
            if (p <= 0.001f && rest.alpha == 0f) return@onDrawBehind
            path.reset()
            morph.toPath(p.coerceIn(0f, 1f), path)
            matrix.reset()
            matrix.scale(size.width, size.height)
            path.transform(matrix)
            drawPath(path, androidx.compose.ui.graphics.lerp(rest, selectedFill, p.coerceIn(0f, 1f)))
            if (outline != null && p > 0.01f) {
                drawPath(path, outline.value, alpha = p.coerceIn(0f, 1f), style = Stroke(width = 3f * density))
            }
        }
    }
}

/**
 * Container transform for all apps: the screen grows out of the tile at [anchor] and shrinks back into it.
 * Clip and scale only, no fade layer, so it needs no extra GPU memory.
 */
fun Modifier.revealFrom(anchor: State<Rect>, progress: State<Float>, tileColor: Color, startCorner: Dp = 20.dp): Modifier =
    graphicsLayer {
        val p = progress.value.coerceIn(0f, 1f)
        val a = anchor.value
        if (a != Rect.Zero && size.width > 0f && size.height > 0f) {
            transformOrigin = TransformOrigin(a.center.x / size.width, a.center.y / size.height)
        }
        val scale = 0.92f + 0.08f * p
        scaleX = scale
        scaleY = scale
    }.drawWithCache {
        val path = Path()
        onDrawWithContent {
            val p = progress.value.coerceIn(0f, 1f)
            if (p <= 0.001f) {
                // Hidden: draw nothing, but stay composed for the next open.
            } else if (p >= 0.999f) {
                drawContent()
            } else {
                val a = anchor.value.takeIf { it != Rect.Zero } ?: Rect(center, 1f)
                val r = lerp(a, Rect(Offset.Zero, size), p)
                path.reset()
                path.addRoundRect(RoundRect(r, CornerRadius(startCorner.toPx() * (1f - p))))
                clipPath(path) {
                    this@onDrawWithContent.drawContent()
                    val cover = (1f - p * 2f).coerceIn(0f, 1f)
                    if (cover > 0f) drawRect(tileColor, alpha = cover)
                }
            }
        }
    }

/** Side panels slide in from the right with the expressive spring. */
@Composable
fun panelEnter(): EnterTransition = slideInHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) { it }

@Composable
fun panelExit(): ExitTransition = slideOutHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) { it }

/** Scrim behind panels; alpha is animated in the draw phase, no layer. */
@Composable
fun Scrim(visible: Boolean, onTap: () -> Unit = LocalDismiss.current) {
    val m = MaterialTheme.motionScheme
    val color = MaterialTheme.colorScheme.scrim
    val alpha = animateFloatAsState(
        targetValue = if (visible) 0.6f else 0f,
        animationSpec = if (visible) m.defaultEffectsSpec() else m.fastEffectsSpec(),
        label = "scrim",
    )
    // While shown it also takes touches: a tap beside the panel or dialog closes it, and nothing below reacts.
    Box(
        Modifier
            .fillMaxSize()
            .then(if (visible) Modifier.tapOrHold(onTap = onTap) else Modifier)
            .drawBehind { if (alpha.value > 0.001f) drawRect(color, alpha = alpha.value) },
    )
}

/** Small elements grow slightly while fading in. */
@Composable
fun popEnter(): EnterTransition {
    val m = MaterialTheme.motionScheme
    return scaleIn(m.fastSpatialSpec(), initialScale = 0.92f) + fadeIn(m.fastEffectsSpec())
}

@Composable
fun popExit(): ExitTransition {
    val m = MaterialTheme.motionScheme
    return scaleOut(m.fastSpatialSpec(), targetScale = 0.96f) + fadeOut(m.fastEffectsSpec())
}
