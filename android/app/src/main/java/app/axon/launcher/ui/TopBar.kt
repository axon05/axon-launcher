@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.axon.launcher.ui

import app.axon.launcher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.MutableTransitionState
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Dehaze
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FilterDrama
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.axon.launcher.AppArt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Date

/** Profile on the left, network and clock on the right. Not focusable; the home screen handles selection. */
@Composable
fun TopBar(
    profile: ProfileUi,
    appArt: AppArt,
    network: NetworkKind,
    /** Read inside the top bar, so a selection change elsewhere doesn't recompose it. */
    avatarSelected: () -> Boolean,
    pulse: State<Color>,
    nowPlaying: NowPlaying?,
    playerSelected: () -> Boolean,
    /** Search bar takes the player's spot: hide the player immediately, no exit animation. */
    playerSuppressed: Boolean = false,
    /** Fixed time "HH:mm" instead of the clock (demo view and developer tools), or null. */
    fixedTime: String? = null,
    /** Weather next to the clock, or null to leave it out. */
    weather: app.axon.launcher.WeatherNow? = null,
    /** Nothing covers the player: its progress bar may run on its own surface. */
    playerBarDetached: Boolean = false,
    /** Touch: tap on the profile, tap and hold on the player. */
    onProfileTap: () -> Unit = {},
    onPlayerTap: () -> Unit = {},
    onPlayerHold: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val context = LocalContext.current

    val avatar by produceState(initialValue = null as ImageBitmap?, key1 = profile.avatarPath) {
        value = if (profile.avatarPath.isNotBlank()) withContext(Dispatchers.IO) { appArt.loadProfileAvatar(profile.avatarPath) } else null
    }

    var clock by remember { mutableStateOf(DateFormat.getTimeFormat(context).format(Date())) }
    LaunchedEffect(context) {
        while (true) {
            clock = DateFormat.getTimeFormat(context).format(Date())
            delay((60_000L - System.currentTimeMillis() % 60_000L).coerceIn(1_000L, 60_000L))
        }
    }

    // Derived: the top bar recomposes only when its own selection changes, not on every move elsewhere.
    val avatarOn by remember { derivedStateOf(avatarSelected) }
    val playerOn by remember { derivedStateOf(playerSelected) }
    val avatarP = selectionProgress(avatarOn)
    TraceRecompose("TopBar")

    // Widths of the bar and of both sides, so the centred player can get shorter instead of covering them.
    var barPx by remember { mutableIntStateOf(0) }
    var leftPx by remember { mutableIntStateOf(0) }
    var rightPx by remember { mutableIntStateOf(0) }
    Box(modifier = modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 18.dp).onSizeChanged { barPx = it.width }) {
    Row(
        modifier = Modifier.fillMaxWidth().align(Alignment.Center),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.onSizeChanged { leftPx = it.width }.tapOrHold(onProfileTap), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // Round profile picture; when selected, a shape morph (circle -> "sunny") appears behind it.
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .morphBackground(avatarP, rest = Color.Transparent, selectedFill = scheme.primaryContainer, outline = pulse, selectedShape = MaterialShapes.Sunny),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = avatar
                Box(Modifier.size(48.dp)) {
                    Box(Modifier.fillMaxSize().clip(CircleShape), contentAlignment = Alignment.Center) {
                        if (bmp != null) {
                            Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Box(Modifier.fillMaxSize().background(scheme.primaryContainer), contentAlignment = Alignment.Center) {
                                Text(
                                    text = profile.name.trim().firstOrNull()?.uppercase() ?: "P",
                                    style = type.titleMedium,
                                    color = scheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                    // The top bar always shows the active profile.
                    if (bmp != null) ActiveProfileBadge(48.dp, Modifier.align(Alignment.BottomEnd))
                }
            }
            Text(
                text = profile.name.ifBlank { stringResource(R.string.profile) },
                style = type.titleMedium,
                color = if (avatarOn) scheme.primary else scheme.onSurface,
            )
        }

        Row(Modifier.onSizeChanged { rightPx = it.width }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Icon(
                imageVector = when (network) {
                    NetworkKind.ETHERNET -> Icons.Rounded.Lan
                    NetworkKind.WIFI -> Icons.Rounded.Wifi
                    NetworkKind.NONE -> Icons.Rounded.WifiOff
                },
                contentDescription = when (network) {
                    NetworkKind.ETHERNET -> stringResource(R.string.net_ethernet)
                    NetworkKind.WIFI -> stringResource(R.string.net_wifi)
                    NetworkKind.NONE -> stringResource(R.string.net_none)
                },
                tint = if (network != NetworkKind.NONE) scheme.onSurface else scheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            val demoTime = remember(fixedTime) {
                fixedTime?.split(':')?.let { parts ->
                    val h = parts.getOrNull(0)?.toIntOrNull() ?: return@let null
                    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    DateFormat.getTimeFormat(context).format(
                        java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, h); set(java.util.Calendar.MINUTE, m) }.time,
                    )
                }
            }
            if (weather != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(weatherIcon(weather), contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(22.dp))
                    Text(text = weather.label, style = type.titleLarge, color = scheme.onSurface)
                }
            }
            Text(text = demoTime ?: clock, style = type.titleLarge, color = scheme.onSurface)
        }
    }
    // The player sits in the middle of the top bar while something plays.
    val motion = MaterialTheme.motionScheme
    val lastNowPlaying = remember { mutableStateOf<NowPlaying?>(null) }
    if (nowPlaying != null) lastNowPlaying.value = nowPlaying
    // New state each time the search opens or closes: hidden immediately while searching, animated back after.
    val playerState = remember(playerSuppressed) { MutableTransitionState(false) }
    playerState.targetState = nowPlaying != null && !playerSuppressed
    if (!playerSuppressed) AnimatedVisibility(
        visibleState = playerState,
        enter = scaleIn(motion.defaultSpatialSpec(), initialScale = 0.88f) + fadeIn(motion.defaultEffectsSpec()),
        exit = scaleOut(motion.fastSpatialSpec(), targetScale = 0.92f) + fadeOut(motion.fastEffectsSpec()),
        modifier = Modifier.align(Alignment.Center),
    ) {
        lastNowPlaying.value?.let { np ->
            // Centred on the screen, at most 460 dp, and only as wide as the space between both sides allows.
            val density = LocalDensity.current
            val gapPx = with(density) { PLAYER_GAP.roundToPx() }
            val roomPx = barPx - 2 * maxOf(leftPx, rightPx) - 2 * gapPx
            val room: androidx.compose.ui.unit.Dp = with(density) { roomPx.coerceAtLeast(0).toDp() }
            val width = if (barPx == 0) PLAYER_MAX else room.coerceIn(PLAYER_MIN, PLAYER_MAX)
            NowPlayingCard(np, appArt, playerOn, Modifier.width(width).tapOrHold(onPlayerTap, onPlayerHold), barOnOwnSurface = playerBarDetached)
        }
    }
    }
}

private val PLAYER_MAX = 460.dp
private val PLAYER_MIN = 280.dp
/** Space kept between the player and the profile or the status icons. */
private val PLAYER_GAP = 20.dp

/**
 * Axon's own mark for the active profile: an accent-coloured disc with a check, ringed in the background colour.
 * It sits where Google draws its blue checkmark into the active account's picture and covers it completely.
 */
@Composable
internal fun ActiveProfileBadge(avatarSize: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val size = avatarSize * 0.44f
    Box(
        modifier
            .offset(x = avatarSize * 0.04f, y = avatarSize * 0.02f)
            .size(size)
            .clip(CircleShape)
            .background(scheme.background)
            .padding(size * 0.1f)
            .clip(CircleShape)
            .background(scheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            androidx.compose.material.icons.Icons.Rounded.Check,
            contentDescription = null,
            tint = scheme.onPrimary,
            modifier = Modifier.size(size * 0.62f),
        )
    }
}

/** Material Symbols for the kinds of weather (clear sky has a night version). */
private fun weatherIcon(w: app.axon.launcher.WeatherNow): androidx.compose.ui.graphics.vector.ImageVector = when (w.kind) {
    app.axon.launcher.WeatherKind.CLEAR -> if (w.day) Icons.Rounded.WbSunny else Icons.Rounded.NightsStay
    app.axon.launcher.WeatherKind.PARTLY_CLOUDY -> if (w.day) Icons.Rounded.FilterDrama else Icons.Rounded.Cloud
    app.axon.launcher.WeatherKind.CLOUDY -> Icons.Rounded.Cloud
    app.axon.launcher.WeatherKind.FOG -> Icons.Rounded.Dehaze
    app.axon.launcher.WeatherKind.DRIZZLE -> Icons.Rounded.Grain
    app.axon.launcher.WeatherKind.RAIN -> Icons.Rounded.WaterDrop
    app.axon.launcher.WeatherKind.SNOW -> Icons.Rounded.AcUnit
    app.axon.launcher.WeatherKind.THUNDER -> Icons.Rounded.Thunderstorm
}
