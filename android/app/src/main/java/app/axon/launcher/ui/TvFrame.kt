package app.axon.launcher.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/** Width of a TV screen in dp: 1920 × 1080 at xhdpi, 3840 × 2160 at xxxhdpi. The launcher is laid out for it. */
private const val TV_WIDTH_DP = 960f
private const val TV_HEIGHT_DP = 540f

/** Whether Android runs as a TV (Google TV, Android TV, Fire TV). Anything else is a devkit, such as a phone. */
fun isTv(context: Context): Boolean =
    context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION

/**
 * On a TV, shows [content] as it is. On any other device (a phone used as a devkit), shows it in the largest 16:9
 * area that fits, with black bars around it, and scales it so the area is exactly 960 × 540 dp: the layout matches
 * a TV pixel for pixel, only smaller.
 */
@Composable
fun TvFrame(tv: Boolean, content: @Composable () -> Unit) {
    if (tv) return content()
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        val outer = LocalDensity.current
        val widthPx = minOf(constraints.maxWidth.toFloat(), constraints.maxHeight * TV_WIDTH_DP / TV_HEIGHT_DP)
        val scale = widthPx / TV_WIDTH_DP
        CompositionLocalProvider(LocalDensity provides Density(scale, outer.fontScale)) {
            Box(Modifier.requiredSize(TV_WIDTH_DP.dp, TV_HEIGHT_DP.dp)) { content() }
        }
    }
}
