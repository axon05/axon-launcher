@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.axon.launcher.ui

import app.axon.launcher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.axon.launcher.AppArt
import app.axon.launcher.UiSounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Profile switcher for the TV's system accounts. One focusable root: row 0 = accounts, row 1 = actions. */
@Composable
fun ProfileSwitcherOverlay(
    visible: Boolean,
    activeProfile: ProfileUi,
    profiles: List<ProfileUi>,
    appArt: AppArt,
    sounds: UiSounds,
    onSelectProfile: (ProfileUi) -> Unit,
    onOpenGoogleProfiles: () -> Unit,
    onManageAccounts: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val pulse = rememberSelectionColor()
    val focus = remember { FocusRequester() }

    // Row 0 = profile avatars, row 1 = actions (Google TV profile, manage accounts).
    var row by remember { mutableIntStateOf(0) }
    var col by remember { mutableIntStateOf(0) }

    val displayProfiles = remember(profiles, activeProfile) {
        if (profiles.isNotEmpty()) profiles
        else if (activeProfile.name.isNotBlank() || activeProfile.account.isNotBlank()) listOf(activeProfile)
        else emptyList()
    }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        val activeIdx = displayProfiles.indexOfFirst { it.account.equals(activeProfile.account, ignoreCase = true) }
        row = if (displayProfiles.isNotEmpty()) 0 else 1
        col = if (activeIdx >= 0) activeIdx else 0
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }

    fun activate() {
        sounds.playSelect()
        if (row == 0 && col in displayProfiles.indices) {
            onSelectProfile(displayProfiles[col])
        } else if (row == 1) {
            if (col == 0) onOpenGoogleProfiles() else onManageAccounts()
        }
    }

    fun onKey(e: KeyEvent): Boolean {
        if (e.key in OK_KEYS) {
            if (e.type == KeyEventType.KeyUp) activate()
            return true
        }
        if (e.type != KeyEventType.KeyDown) return false
        val maxCol = if (row == 0) (displayProfiles.size - 1).coerceAtLeast(0) else 1
        when (e.key) {
            Key.DirectionLeft -> if (col > 0) { col -= 1; sounds.playMove() } else sounds.playEdge()
            Key.DirectionRight -> if (col < maxCol) { col += 1; sounds.playMove() } else sounds.playEdge()
            Key.DirectionDown -> if (row == 0) { row = 1; col = 0; sounds.playMove() } else sounds.playEdge()
            Key.DirectionUp -> if (row == 1 && displayProfiles.isNotEmpty()) {
                row = 0
                col = col.coerceIn(0, displayProfiles.lastIndex)
                sounds.playMove()
            } else sounds.playEdge()
            else -> return false
        }
        return true
    }

    Scrim(visible = visible)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(visible = visible, enter = popEnter(), exit = popExit()) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = scheme.surfaceContainerLow,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .widthIn(min = 500.dp, max = 760.dp)
                    .focusRequester(focus)
                    .onKeyEvent(::onKey)
                    .focusable(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 36.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text = stringResource(R.string.profile_switch), style = type.headlineMedium, color = scheme.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (displayProfiles.size > 1) "${displayProfiles.size} Systemkonten auf diesem Gerät" else stringResource(R.string.profile_system_account),
                        style = type.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )

                    Spacer(Modifier.height(28.dp))

                    if (displayProfiles.isEmpty()) {
                        Text(
                            text = stringResource(R.string.profile_no_accounts),
                            style = type.bodyLarge,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.Top,
                        ) {
                            displayProfiles.forEachIndexed { idx, profile ->
                                val isActive = profile.account.equals(activeProfile.account, ignoreCase = true)
                                ProfileCardItem(
                                    profile = profile,
                                    appArt = appArt,
                                    active = isActive,
                                    selected = row == 0 && col == idx,
                                    pulse = pulse,
                                    modifier = Modifier.tapOrHold({ row = 0; col = idx; activate() }),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(26.dp))
                    HorizontalDivider(color = scheme.outlineVariant, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(20.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SwitcherActionChip(
                            label = stringResource(R.string.profile_switch_google),
                            icon = Icons.Rounded.SwitchAccount,
                            selected = row == 1 && col == 0,
                            modifier = Modifier.tapOrHold({ row = 1; col = 0; activate() }),
                        )
                        SwitcherActionChip(
                            label = stringResource(R.string.profile_manage),
                            icon = Icons.Rounded.ManageAccounts,
                            selected = row == 1 && col == 1,
                            modifier = Modifier.tapOrHold({ row = 1; col = 1; activate() }),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileCardItem(
    profile: ProfileUi,
    appArt: AppArt,
    active: Boolean,
    selected: Boolean,
    pulse: State<Color>,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val p = selectionProgress(selected)
    val scale = animateFloatAsState(if (selected) 1.07f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "profScale")

    val avatar by produceState(initialValue = null as ImageBitmap?, key1 = profile.avatarPath) {
        value = if (profile.avatarPath.isNotBlank()) withContext(Dispatchers.IO) { appArt.loadProfileAvatar(profile.avatarPath) } else null
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.width(156.dp),
    ) {
        Box(
            modifier = Modifier
                .size(106.dp)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .morphBackground(
                    progress = p,
                    rest = Color.Transparent,
                    selectedFill = scheme.primaryContainer,
                    outline = pulse,
                    selectedShape = MaterialShapes.Sunny,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(84.dp)) {
                Box(Modifier.fillMaxSize().clip(CircleShape), contentAlignment = Alignment.Center) {
                    val bmp = avatar
                    if (bmp != null) {
                        Image(bitmap = bmp, contentDescription = profile.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Box(Modifier.fillMaxSize().background(scheme.primaryContainer), contentAlignment = Alignment.Center) {
                            Text(
                                text = profile.name.trim().firstOrNull()?.uppercase() ?: "P",
                                style = type.headlineMedium,
                                color = scheme.onPrimaryContainer,
                            )
                        }
                    }
                }
                // Axon's mark on the active profile (it also covers Google's own checkmark).
                if (active) ActiveProfileBadge(84.dp, Modifier.align(Alignment.BottomEnd))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = profile.name.ifBlank { stringResource(R.string.profile) },
            style = type.titleMedium,
            color = if (selected) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (profile.account.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = profile.account,
                style = type.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SwitcherActionChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val scale = animateFloatAsState(if (selected) 1.05f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "chipScale")
    Surface(
        shape = CircleShape,
        color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh,
        modifier = modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = type.labelLarge,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
            )
        }
    }
}

/** Shown briefly while switching profiles: large avatar with a wavy progress ring. */
@Composable
fun ProfileSwitchTransition(
    profile: ProfileUi?,
    appArt: AppArt,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val motion = MaterialTheme.motionScheme
    val visible = profile != null
    val remembered = remember { androidx.compose.runtime.mutableStateOf<ProfileUi?>(null) }
    if (profile != null) remembered.value = profile
    val shown = remembered.value

    Scrim(visible = visible, onTap = {})
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = visible && shown != null,
            enter = scaleIn(motion.defaultSpatialSpec(), initialScale = 0.84f) + fadeIn(motion.defaultEffectsSpec()),
            exit = scaleOut(motion.fastSpatialSpec(), targetScale = 1.08f) + fadeOut(motion.fastEffectsSpec()),
        ) {
            val target = shown ?: return@AnimatedVisibility
            val avatar by produceState(initialValue = null as ImageBitmap?, key1 = target.avatarPath) {
                value = if (target.avatarPath.isNotBlank()) withContext(Dispatchers.IO) { appArt.loadProfileAvatar(target.avatarPath) } else null
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier.size(176.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularWavyProgressIndicator(
                        modifier = Modifier.size(176.dp),
                        color = scheme.primary,
                        trackColor = scheme.primaryContainer.copy(alpha = 0.35f),
                        wavelength = 24.dp,
                        waveSpeed = 28.dp,
                    )
                    Box(
                        modifier = Modifier
                            .size(132.dp)
                            .clip(CircleShape)
                            .background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = avatar
                        if (bmp != null) {
                            Image(
                                bitmap = bmp,
                                contentDescription = target.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(
                                text = target.name.trim().firstOrNull()?.uppercase() ?: "P",
                                style = type.displayMedium,
                                color = scheme.onPrimaryContainer,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = target.name.ifBlank { stringResource(R.string.profile) },
                    style = type.headlineMedium,
                    color = scheme.onSurface,
                )
            }
        }
    }
}
