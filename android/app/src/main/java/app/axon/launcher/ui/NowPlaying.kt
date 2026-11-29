@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.axon.launcher.ui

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
import androidx.compose.material3.LinearWavyProgressIndicator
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The player in the middle of the top bar: cover, title, artist and app, a progress bar, and play/pause
 * (plus a cast icon for casts). Selected like the other top bar items; OK plays/pauses, holding OK opens the app.
 * Progress is extrapolated from the last position and speed; only the bar redraws.
 */
@Composable
fun NowPlayingCard(np: NowPlaying, appArt: AppArt, selected: Boolean, modifier: Modifier = Modifier) {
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
                    // Ticks every frame while playing so the bar moves smoothly; stops when paused. Only the
                    // bar's draw lambda reads [tick].
                    val tick = produceState(SystemClock.elapsedRealtime(), np.playing, np.readAt) {
                        while (np.playing) {
                            withFrameMillis { }
                            value = SystemClock.elapsedRealtime()
                        }
                    }
                    LinearWavyProgressIndicator(
                        progress = {
                            val now = tick.value
                            val elapsed = if (np.playing) (now - np.readAt) * np.speed else 0f
                            ((np.positionMs + elapsed) / np.durationMs).coerceIn(0f, 1f)
                        },
                        // Own layer, so the moving wave only redraws the bar.
                        modifier = Modifier.fillMaxWidth().height(10.dp).graphicsLayer { },
                        color = scheme.primary,
                        trackColor = scheme.secondaryContainer,
                        amplitude = { if (np.playing) 1f else 0f },
                        wavelength = 18.dp,
                        // Wave moves while playing, stays still when paused.
                        waveSpeed = if (np.playing) 14.dp else 0.dp,
                        gapSize = 4.dp,
                        stopSize = 0.dp,
                    )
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
