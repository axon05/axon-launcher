@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.axon.launcher.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.axon.launcher.BuildConfig
import app.axon.launcher.R
import app.axon.launcher.UiSounds
import app.axon.launcher.UpdateInfo
import kotlinx.coroutines.launch

/**
 * Fullscreen update window, opened by the automatic offer and from the settings. Left: a turning cookie shape
 * with the update icon, the versions, "Later" as selectable text and the main button below it. Right: the
 * changelog. The button becomes a progress bar while downloading. Back does nothing; only Later closes it, and
 * Later is gone while downloading.
 */
@Composable
fun UpdateScreen(
    visible: Boolean,
    update: UpdateInfo?,
    updating: Boolean,
    progress: Float,
    sounds: UiSounds,
    onInstall: () -> Unit,
    onLater: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible && update != null,
        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
            scaleIn(MaterialTheme.motionScheme.defaultSpatialSpec(), initialScale = 0.96f),
        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
    ) {
        val info = update ?: return@AnimatedVisibility
        BackHandler(enabled = true) { }
        val scheme = MaterialTheme.colorScheme
        val type = MaterialTheme.typography
        val installFocus = remember { FocusRequester() }
        var installFocused by remember { mutableStateOf(false) }
        // Every time the window opens, focus starts on Update. It can open over a home screen that still holds
        // focus, and the button isn't laid out in the first frame; meanwhile focus may land on the changelog. So
        // ask each frame until Update itself has focus (keyed on visible, because the content stays composed
        // while it fades out and can reopen).
        LaunchedEffect(visible) {
            if (!visible) return@LaunchedEffect
            repeat(FOCUS_TRIES) {
                withFrameNanos { }
                if (installFocused) return@LaunchedEffect
                runCatching { installFocus.requestFocus() }
            }
            if (!installFocused) android.util.Log.w(app.axon.launcher.Axon.TAG, "Update window: Update button got no focus")
        }
        Box(Modifier.fillMaxSize().background(scheme.surface)) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(48.dp),
            ) {
                // Left: what this is and the action.
                Column(Modifier.weight(0.42f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    UpdateHero()
                    Text(stringResource(R.string.update_title), style = type.headlineLargeEmphasized, color = scheme.onSurface)
                    VersionChips(BuildConfig.VERSION_NAME, info.version)
                    Text(
                        stringResource(R.string.update_text, info.version),
                        style = type.bodyLarge,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    // "Later" sits above the button, the same size but without a fill (up from Update); it is
                    // gone while downloading. Both keep their full height, the space above gives way instead.
                    if (!updating) LaterText(sounds, onLater, Modifier.requiredHeight(56.dp))
                    InstallButton(
                        updating, progress, sounds, onInstall,
                        Modifier.focusRequester(installFocus).onFocusChanged { installFocused = it.isFocused }.requiredHeight(74.dp),
                    )
                }
                // Right: the changelog.
                Changelog(info.notes, Modifier.weight(0.58f).fillMaxHeight())
            }
        }
    }
}

/** A large cookie shape turning slowly behind the update icon. */
@Composable
private fun UpdateHero() {
    val scheme = MaterialTheme.colorScheme
    val turn by rememberInfiniteTransition(label = "hero").animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart),
        label = "turn",
    )
    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(96.dp)
                .graphicsLayer { rotationZ = turn }
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .background(scheme.primaryContainer),
        )
        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(44.dp))
    }
}

/** Installed version -> new version, as two pills. */
@Composable
private fun VersionChips(current: String, next: String) {
    val scheme = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Pill(current, scheme.surfaceContainerHighest, scheme.onSurfaceVariant)
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Pill(next, scheme.primary, scheme.onPrimary)
    }
}

@Composable
private fun Pill(text: String, container: Color, content: Color) {
    Box(Modifier.clip(CircleShape).background(container).padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(text, style = MaterialTheme.typography.titleMediumEmphasized, color = content)
    }
}

/**
 * The main button. At rest a primary pill that grows a little when focused; while downloading it fills from the
 * left with the progress and shows the percentage.
 */
@Composable
private fun InstallButton(updating: Boolean, progress: Float, sounds: UiSounds, onInstall: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "scale")
    val shown by animateFloatAsState(progress, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "progress")
    val label = if (updating) "${stringResource(R.string.update_downloading)} ${(progress * 100).toInt()} %"
    else stringResource(R.string.update_install)
    // Fills from the start edge: from the right in right-to-left languages.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .width(310.dp)
            // Clear focus indicator: an outline around the pill while it has focus.
            .border(3.dp, if (focused && !updating) scheme.onSurface else Color.Transparent, CircleShape)
            .padding(5.dp)
            .clip(CircleShape)
            .background(if (updating) scheme.surfaceContainerHighest else scheme.primary)
            .drawBehind {
                if (!updating) return@drawBehind
                val w = size.width * shown
                drawRect(scheme.primary, topLeft = Offset(if (rtl) size.width - w else 0f, 0f), size = size.copy(width = w))
            }
            .tapOrHold({ if (!updating) { sounds.playSelect(); onInstall() } })
            .ignoreForeignOkPress()
            .onPreviewKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (ok && e.type == KeyEventType.KeyUp && !updating) { sounds.playSelect(); onInstall() }
                ok
            }
            .focusable(interactionSource = interaction),
        contentAlignment = Alignment.Center,
    ) {
        val style = MaterialTheme.typography.titleMediumEmphasized
        if (!updating) {
            Text(label, style = style, color = scheme.onPrimary)
        } else {
            // The text twice, exactly on top of each other: plain over the empty part, and inverted clipped to the
            // filled part, so every pixel of the text switches colour right at the edge of the progress bar.
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                Text(label, style = style, color = scheme.onSurface)
            }
            Box(
                Modifier
                    .matchParentSize()
                    .drawWithContent {
                        val w = size.width * shown
                        if (rtl) clipRect(left = size.width - w) { this@drawWithContent.drawContent() }
                        else clipRect(right = w) { this@drawWithContent.drawContent() }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = style, color = scheme.onPrimary)
            }
        }
    }
}

/** "Later" as selectable text: plain at rest, primary and underlined while it has focus. */
@Composable
private fun LaterText(sounds: UiSounds, onLater: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    // Same width as the Update button, text centred, no fill.
    Box(
        modifier
            .width(300.dp)
            .tapOrHold({ sounds.playBack(); onLater() })
            .ignoreForeignOkPress()
            .onPreviewKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (ok && e.type == KeyEventType.KeyUp) { sounds.playBack(); onLater() }
                ok
            }
            .focusable(interactionSource = interaction),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(R.string.later),
            style = MaterialTheme.typography.titleMediumEmphasized.copy(
                textDecoration = if (focused) androidx.compose.ui.text.style.TextDecoration.Underline else null,
            ),
            color = if (focused) scheme.primary else scheme.onSurfaceVariant,
        )
    }
}

/**
 * The changelog in a large rounded card. "# " lines are headings, "• " lines bullets. While focused, up and down
 * scroll it; at the ends focus moves on. While not focused it drifts very slowly down and back up, so a long
 * changelog shows itself without anyone scrolling.
 */
@Composable
private fun Changelog(notes: String, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    val idleSpeed = with(LocalDensity.current) { IDLE_SCROLL_SPEED.toPx() }
    val canScroll = scroll.maxValue > 0
    val resolver = LocalContext.current.contentResolver
    // Idle drift: stops as soon as the card has focus (the remote scrolls it then) and starts again from where it
    // is after focus leaves. A swipe on a touch screen takes over too; the drift waits and goes on. Off when the
    // system's animations are off.
    LaunchedEffect(focused, canScroll) {
        if (focused || !canScroll || animationsOff(resolver)) return@LaunchedEffect
        delay(IDLE_SCROLL_WAIT_MS)
        var down = scroll.value < scroll.maxValue
        while (true) {
            val target = if (down) scroll.maxValue else 0
            val ms = (abs(target - scroll.value) / idleSpeed * 1000).toInt().coerceAtLeast(1)
            try {
                scroll.animateScrollTo(target, tween(ms, easing = EaseInOutSine))
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                delay(IDLE_SCROLL_WAIT_MS)
                continue
            }
            down = !down
            delay(IDLE_SCROLL_PAUSE_MS)
        }
    }
    Column(
        modifier
            .clip(MaterialTheme.shapes.extraLarge)
            .background(if (focused) scheme.surfaceContainerHigh else scheme.surfaceContainerLow)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionDown -> if (scroll.value < scroll.maxValue) { scope.launch { scroll.animateScrollBy(160f) }; true } else false
                    Key.DirectionUp -> if (scroll.value > 0) { scope.launch { scroll.animateScrollBy(-160f) }; true } else false
                    else -> false
                }
            }
            .focusable()
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(MaterialShapes.Sunny.toShape()).background(scheme.tertiaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = scheme.onTertiaryContainer, modifier = Modifier.size(20.dp))
            }
            Text(stringResource(R.string.update_whats_new), style = type.titleLargeEmphasized, color = scheme.onSurface)
        }
        Column(Modifier.fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (notes.isBlank()) {
                Text(stringResource(R.string.update_settings_sub), style = type.bodyLarge, color = scheme.onSurfaceVariant)
            }
            // The card already says "What's new": a heading at the very top of the notes would repeat it.
            // The notes are English: in a right-to-left language each line still takes its direction from its own
            // text, so a full stop stays at the end of the sentence.
            val notesStyle = type.bodyLarge.copy(textDirection = TextDirection.Content)
            val lines = notes.lines().dropWhile { it.isBlank() }.let { if (it.firstOrNull()?.startsWith("# ") == true) it.drop(1) else it }
            for (line in lines) {
                when {
                    line.isBlank() -> Spacer(Modifier.height(6.dp))
                    line.startsWith("# ") -> Text(line.removePrefix("# "), style = type.titleMediumEmphasized.copy(textDirection = TextDirection.Content), color = scheme.primary)
                    line.startsWith("• ") -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val tag = TAG.find(line)
                        if (tag != null) {
                            TagChip(fix = tag.groupValues[1] == "Fix")
                        } else {
                            Box(Modifier.padding(top = 9.dp).size(6.dp).clip(CircleShape).background(scheme.primary))
                        }
                        val text = if (tag != null) line.substring(tag.range.last + 1) else line.removePrefix("• ")
                        Text(boldParts(text, scheme.onSurface), style = notesStyle, color = scheme.onSurfaceVariant)
                    }
                    else -> Text(boldParts(line, scheme.onSurface), style = notesStyle, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** An entry's tag from [ReleaseNotes.forTv]: "• [New] " or "• [Fix] ". */
private val TAG = Regex("^• \\[(New|Fix)] ")

/** New or Fix in front of a changelog entry, as a small chip in two colours; all chips have one width. */
@Composable
private fun TagChip(fix: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .widthIn(min = 76.dp)
            .clip(CircleShape)
            .background(if (fix) scheme.tertiaryContainer else scheme.primaryContainer)
            .padding(horizontal = 10.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(if (fix) R.string.update_tag_fix else R.string.update_tag_new),
            style = MaterialTheme.typography.labelLarge,
            color = if (fix) scheme.onTertiaryContainer else scheme.onPrimaryContainer,
            maxLines = 1,
        )
    }
}

/** "**Title.** text" -> the part between the stars in semibold and [strong] colour. */
private fun boldParts(text: String, strong: Color): androidx.compose.ui.text.AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        val parts = text.split("**")
        parts.forEachIndexed { i, part ->
            if (i % 2 == 1) {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = strong))
                append(part)
                pop()
            } else {
                append(part)
            }
        }
    }

/** Frames to keep asking for focus on the Update button (about a second at 60 Hz). */
private const val FOCUS_TRIES = 60

/**
 * The system's animations are turned off. Read from the setting itself (missing means on), as Compose does:
 * ValueAnimator's own flag can keep an old value after the setting is deleted.
 */
private fun animationsOff(resolver: android.content.ContentResolver): Boolean =
    android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/** The changelog's idle drift: speed, pause at each end, and wait before it starts or after a swipe. */
private val IDLE_SCROLL_SPEED = 14.dp
private const val IDLE_SCROLL_PAUSE_MS = 4000L
private const val IDLE_SCROLL_WAIT_MS = 3000L
