@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.axon.launcher.ui

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import app.axon.launcher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.withFrameMillis
import android.os.SystemClock
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.axon.launcher.AppArt
import app.axon.launcher.frameClockMs
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.SideEffect
import app.axon.launcher.WavyBar
import app.axon.launcher.ProgressTrack
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The player in the middle of the top bar: cover, title, artist and app, a progress bar, and play/pause
 * (plus a cast icon for casts). Selected like the other top bar items; OK plays/pauses, holding OK opens the app.
 * Progress is extrapolated from the last position and speed; only the bar redraws.
 */
@Composable
fun NowPlayingCard(
    np: NowPlaying,
    appArt: AppArt,
    selected: Boolean,
    modifier: Modifier = Modifier,
    /** Nothing covers the player: its progress bar may move to its own surface. */
    barOnOwnSurface: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val motion = MaterialTheme.motionScheme

    val cover by produceState(initialValue = null as ImageBitmap?, key1 = np.cover, key2 = np.appId) {
        value = withContext(Dispatchers.IO) {
            when {
                np.cover.isNotBlank() -> appArt.loadProfileAvatar(np.cover)
                np.appId.isNotBlank() -> appArt.load(np.appId).image
                else -> null
            }
        }
    }

    val lift = animateFloatAsState(if (selected) 1f else 0f, motion.fastSpatialSpec(), label = "playerLift")
    // Play/pause button morphs between a rounded square (playing) and a circle (paused).
    val playBtnCorner by animateDpAsState(
        targetValue = if (np.playing) 14.dp else 22.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "playBtnCorner",
    )
    val shape = MaterialTheme.shapes.extraLarge // 28 dp container
    val frameBrush = remember(scheme.primary, scheme.tertiary) { Brush.linearGradient(listOf(scheme.primary, scheme.tertiary)) }

    Surface(
        shape = shape,
        color = if (selected) scheme.surfaceContainerHighest else scheme.surfaceContainerHigh,
        modifier = modifier
            .width(460.dp)
            .graphicsLayer { val s = 1f + 0.04f * lift.value; scaleX = s; scaleY = s }
            .drawWithContent {
                drawContent()
                val p = lift.value.coerceIn(0f, 1f)
                if (p > 0.01f) {
                    val w = 3.dp.toPx() * p
                    val o = 3.dp.toPx() * p + w / 2
                    drawRoundRect(
                        brush = frameBrush, alpha = p,
                        topLeft = Offset(-o, -o), size = Size(size.width + 2 * o, size.height + 2 * o),
                        cornerRadius = CornerRadius(28.dp.toPx() + o), style = Stroke(w),
                    )
                }
            },
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(scheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = cover
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = scheme.onSecondaryContainer)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(np.title, style = type.titleSmall, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOf(np.artist, if (np.cast) stringResource(R.string.casting) else np.appName).filter { it.isNotBlank() }.joinToString(" · ")
                Text(sub, style = type.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (np.durationMs > 0) {
                    Spacer(Modifier.height(6.dp))
                    ProgressBar(np, ownSurfaceAllowed = barOnOwnSurface && !selected)
                }
            }
            if (np.cast) Icon(Icons.Rounded.Cast, contentDescription = stringResource(R.string.casting), tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Box(
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(42.dp)
                    .clip(RoundedCornerShape(playBtnCorner))
                    .background(if (selected) scheme.primary else scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (np.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (np.playing) stringResource(R.string.act_pause) else stringResource(R.string.act_play),
                    tint = if (selected) scheme.onPrimary else scheme.onPrimaryContainer,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/** How long the player must sit still before its bar moves to its own surface (entrance, lift, home growing back). */
private const val SURFACE_SETTLE_MS = 700L

/**
 * The progress bar. While playing it changes every frame, so where it may ([ownSurfaceAllowed] and an activity
 * that offers a [ProgressHost]) it moves to its own surface and thread, and the launcher stops redrawing for it.
 * Otherwise (the player selected, something over it, just animated) the launcher draws it here, the same way.
 */
@Composable
private fun ProgressBar(np: NowPlaying, ownSurfaceAllowed: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current.density
    val bar = remember(density) { WavyBar(density) }
    val host = LocalProgressHost.current
    val track = ProgressTrack(
        np.positionMs, np.durationMs, np.readAt, np.speed, np.playing,
        scheme.primary.toArgb(), scheme.secondaryContainer.toArgb(),
        rtl = LocalLayoutDirection.current == LayoutDirection.Rtl,
    )
    // The surface follows the bar's layout position, not animations: wait until the player has settled.
    val settled by produceState(false, ownSurfaceAllowed && host != null) {
        value = false
        if (ownSurfaceAllowed && host != null) { delay(SURFACE_SETTLE_MS); value = true }
    }
    var bounds by remember { mutableStateOf<android.graphics.RectF?>(null) }
    // The surface is on screen: only then this bar stops drawing (in the very frame the surface appears).
    var onSurface by remember(host) { mutableStateOf(false) }
    val useSurface = settled && bounds != null && host != null
    val drawHere = !(useSurface && onSurface)
    // Position and track go to the surface after every composition that changed them.
    SideEffect {
        if (host == null) return@SideEffect
        bounds?.let(host::place)
        host.update(track)
        // Taken back in the same frame in which this bar draws again.
        if (!useSurface && onSurface) { host.detach(); onSurface = false }
    }
    LaunchedEffect(useSurface, host) {
        if (useSurface) host?.attach { onSurface = true }
    }
    DisposableEffect(host) { onDispose { host?.detach() } }
    // Ticks every frame while this bar draws a playing track; stops when paused or on the surface.
    val tick = produceState(0L, np.playing, drawHere) {
        while (np.playing && drawHere) value = withFrameNanos { it }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(10.dp)
            .onGloballyPositioned { c ->
                val r = c.boundsInWindow()
                val next = android.graphics.RectF(r.left, r.top, r.right, r.bottom)
                if (next != bounds) bounds = next
            }
            // Own layer: the moving wave only re-records the bar.
            .graphicsLayer { }
            .drawBehind {
                if (!drawHere) return@drawBehind
                // This frame's time, as the surface uses it, so the wave is in the same place on both. Right after
                // taking the bar back the ticker hasn't run yet: then the current time, less than a frame off.
                val frame = tick.value
                val nowNanos = System.nanoTime()
                val now = frameClockMs(if (nowNanos - frame < 20_000_000L) frame else nowNanos)
                drawIntoCanvas { bar.draw(it.nativeCanvas, size.width, size.height, track, now) }
            },
    )
}
