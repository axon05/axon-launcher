@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.axon.launcher.ui

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import app.axon.launcher.R
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import app.axon.launcher.ThemeMode

/* Material 3 colour schemes generated from one cyan seed (#00B4D8). Dark is the default. */
private val DarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF5AD5F9),
    onPrimary = Color(0xFF003544),
    primaryContainer = Color(0xFF004E61),
    onPrimaryContainer = Color(0xFFB8EAFF),
    inversePrimary = Color(0xFF00677F),
    secondary = Color(0xFFB3CAD4),
    onSecondary = Color(0xFF1E333B),
    secondaryContainer = Color(0xFF354A52),
    onSecondaryContainer = Color(0xFFCFE6F1),
    tertiary = Color(0xFFC4C3EA),
    onTertiary = Color(0xFF2D2D4D),
    tertiaryContainer = Color(0xFF444465),
    onTertiaryContainer = Color(0xFFE2DFFF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1416),
    onBackground = Color(0xFFDEE3E6),
    surface = Color(0xFF0F1416),
    onSurface = Color(0xFFDEE3E6),
    surfaceVariant = Color(0xFF3F484C),
    onSurfaceVariant = Color(0xFFBFC8CC),
    surfaceTint = Color(0xFF5AD5F9),
    inverseSurface = Color(0xFFDEE3E6),
    inverseOnSurface = Color(0xFF2C3133),
    outline = Color(0xFF899296),
    outlineVariant = Color(0xFF3F484C),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF353A3C),
    surfaceDim = Color(0xFF0F1416),
    surfaceContainerLowest = Color(0xFF0A0F11),
    surfaceContainerLow = Color(0xFF171C1E),
    surfaceContainer = Color(0xFF1B2022),
    surfaceContainerHigh = Color(0xFF252B2D),
    surfaceContainerHighest = Color(0xFF303638),
)

private val LightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF00677F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB8EAFF),
    onPrimaryContainer = Color(0xFF001F28),
    inversePrimary = Color(0xFF5AD5F9),
    secondary = Color(0xFF4C626A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFE6F1),
    onSecondaryContainer = Color(0xFF071E25),
    tertiary = Color(0xFF5B5B7D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE2DFFF),
    onTertiaryContainer = Color(0xFF181836),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF5FAFD),
    onBackground = Color(0xFF171C1E),
    surface = Color(0xFFF5FAFD),
    onSurface = Color(0xFF171C1E),
    surfaceVariant = Color(0xFFDBE4E8),
    onSurfaceVariant = Color(0xFF3F484C),
    surfaceTint = Color(0xFF00677F),
    inverseSurface = Color(0xFF2C3133),
    inverseOnSurface = Color(0xFFEDF1F4),
    outline = Color(0xFF6F797C),
    outlineVariant = Color(0xFFBFC8CC),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFF5FAFD),
    surfaceDim = Color(0xFFD5DBDE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF4F7),
    surfaceContainer = Color(0xFFE9EFF1),
    surfaceContainerHigh = Color(0xFFE3E9EC),
    surfaceContainerHighest = Color(0xFFDEE3E6),
)

/** Window background per theme, so nothing flashes on start or between screens. */
fun windowBackground(mode: ThemeMode): Int =
    (if (mode == ThemeMode.DARK) DarkScheme.background else LightScheme.background).let {
        android.graphics.Color.argb((it.alpha * 255).toInt(), (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt())
    }

/** Google Sans Flex (SIL Open Font License 1.1), a variable font: each weight is a setting of the wght axis. */
@OptIn(ExperimentalTextApi::class)
private val GoogleSansFlex = FontFamily(
    listOf(FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(R.font.google_sans_flex, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    },
)

/** The same type scale in [family], including the emphasized styles. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun Typography.withFont(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
    displayLargeEmphasized = displayLargeEmphasized.copy(fontFamily = family),
    displayMediumEmphasized = displayMediumEmphasized.copy(fontFamily = family),
    displaySmallEmphasized = displaySmallEmphasized.copy(fontFamily = family),
    headlineLargeEmphasized = headlineLargeEmphasized.copy(fontFamily = family),
    headlineMediumEmphasized = headlineMediumEmphasized.copy(fontFamily = family),
    headlineSmallEmphasized = headlineSmallEmphasized.copy(fontFamily = family),
    titleLargeEmphasized = titleLargeEmphasized.copy(fontFamily = family),
    titleMediumEmphasized = titleMediumEmphasized.copy(fontFamily = family),
    titleSmallEmphasized = titleSmallEmphasized.copy(fontFamily = family),
    bodyLargeEmphasized = bodyLargeEmphasized.copy(fontFamily = family),
    bodyMediumEmphasized = bodyMediumEmphasized.copy(fontFamily = family),
    bodySmallEmphasized = bodySmallEmphasized.copy(fontFamily = family),
    labelLargeEmphasized = labelLargeEmphasized.copy(fontFamily = family),
    labelMediumEmphasized = labelMediumEmphasized.copy(fontFamily = family),
    labelSmallEmphasized = labelSmallEmphasized.copy(fontFamily = family)
)

private val BaseTypography = Typography().withFont(GoogleSansFlex)

/** M3 Expressive type scale tuned for TV distance (stronger headings, tabular numbers). */
private val TvTypography = BaseTypography.copy(
    headlineMedium = BaseTypography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    headlineSmall = BaseTypography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.Medium),
    titleSmall = BaseTypography.titleSmall.copy(fontWeight = FontWeight.Medium),
    labelLarge = BaseTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

/** The colour scheme for a theme mode and accent colour. */
internal fun colorScheme(mode: ThemeMode, accent: app.axon.launcher.Accent): ColorScheme {
    val dark = mode == ThemeMode.DARK
    return when (accent) {
        app.axon.launcher.Accent.CYAN -> if (dark) DarkScheme else LightScheme
        app.axon.launcher.Accent.VIOLET -> if (dark) VioletDark else VioletLight
        app.axon.launcher.Accent.GREEN -> if (dark) GreenDark else GreenLight
        app.axon.launcher.Accent.ORANGE -> if (dark) OrangeDark else OrangeLight
        app.axon.launcher.Accent.ROSE -> if (dark) RoseDark else RoseLight
    }
}

/** The app theme: M3 colours, type and shapes, and expressive motion. */
@Composable
fun LauncherTheme(mode: ThemeMode, accent: app.axon.launcher.Accent = app.axon.launcher.Accent.CYAN, content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = colorScheme(mode, accent),
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes(),
        typography = TvTypography,
        content = content,
    )
}

/** Selection frame colour (M3 primary). The frame only animates while the selection moves. */
@Composable
fun rememberSelectionColor(): State<Color> {
    val primary = MaterialTheme.colorScheme.primary
    return remember(primary) { mutableStateOf(primary) }
}
