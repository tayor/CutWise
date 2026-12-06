package app.cutwise.android.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import app.cutwise.android.core.model.BlueprintThemeMode

private val LightPaperColorScheme = lightColorScheme(
    primary = BlueprintNavy,
    onPrimary = DraftingSurface,
    primaryContainer = BlueprintNavyContainer,
    onPrimaryContainer = BlueprintNavy,
    secondary = SawAmber,
    onSecondary = DraftingSurface,
    secondaryContainer = SawAmberContainer,
    onSecondaryContainer = InkDark,
    tertiary = WorkshopGreen,
    onTertiary = DraftingSurface,
    tertiaryContainer = WorkshopGreenContainer,
    onTertiaryContainer = WorkshopGreen,
    error = CutCrimson,
    onError = DraftingSurface,
    errorContainer = CutCrimsonContainer,
    onErrorContainer = CutCrimson,
    background = DraftingPaper,
    onBackground = InkDark,
    surface = DraftingSurface,
    onSurface = InkDark,
    surfaceVariant = DraftingSurfaceVariant,
    onSurfaceVariant = InkMuted,
    outline = HairlineLight,
    outlineVariant = Color(0xFFE3DEC8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF9F7F2),
    surfaceContainer = Color(0xFFF2EFE7),
    surfaceContainerHigh = Color(0xFFEBE7DC),
    surfaceContainerHighest = Color(0xFFE3DEC8)
)

private val DarkWorkshopColorScheme = darkColorScheme(
    primary = BlueprintSky,
    onPrimary = WorkshopBgDark,
    primaryContainer = BlueprintSkyContainer,
    onPrimaryContainer = InkLight,
    secondary = SafetyAmber,
    onSecondary = WorkshopBgDark,
    secondaryContainer = SafetyAmberContainer,
    onSecondaryContainer = SafetyAmber,
    tertiary = YieldMint,
    onTertiary = WorkshopBgDark,
    tertiaryContainer = Color(0xFF133A26),
    onTertiaryContainer = Color(0xFFBBF7D0),
    error = Color(0xFFF87171),
    onError = WorkshopBgDark,
    errorContainer = Color(0xFF4C1414),
    onErrorContainer = Color(0xFFFECACA),
    background = WorkshopBgDark,
    onBackground = InkLight,
    surface = WorkshopSurfaceDark,
    onSurface = InkLight,
    surfaceVariant = WorkshopSurfaceVariantDark,
    onSurfaceVariant = InkMutedLight,
    outline = HairlineDark,
    outlineVariant = Color(0xFF253242),
    surfaceContainerLowest = Color(0xFF0A0E14),
    surfaceContainerLow = Color(0xFF131A23),
    surfaceContainer = Color(0xFF1A232E),
    surfaceContainerHigh = Color(0xFF222D3B),
    surfaceContainerHighest = Color(0xFF2B3848)
)

private val HighContrastBlueprintColorScheme = darkColorScheme(
    primary = TechCyan,
    onPrimary = TechBlueprintBg,
    primaryContainer = TechBlueprintSurfaceVariant,
    onPrimaryContainer = TechWhite,
    secondary = TechYellow,
    onSecondary = TechBlueprintBg,
    secondaryContainer = Color(0xFF423107),
    onSecondaryContainer = TechYellow,
    tertiary = Color(0xFF34D399),
    onTertiary = TechBlueprintBg,
    tertiaryContainer = Color(0xFF0A3A2E),
    onTertiaryContainer = Color(0xFFA7F3D0),
    error = Color(0xFFFF6B6B),
    onError = TechBlueprintBg,
    errorContainer = Color(0xFF521218),
    onErrorContainer = Color(0xFFFFD6D6),
    background = TechBlueprintBg,
    onBackground = TechWhite,
    surface = TechBlueprintSurface,
    onSurface = TechWhite,
    surfaceVariant = TechBlueprintSurfaceVariant,
    onSurfaceVariant = Color(0xFFBAE6FD),
    outline = TechGrid,
    outlineVariant = Color(0xFF173D66),
    surfaceContainerLowest = Color(0xFF041221),
    surfaceContainerLow = Color(0xFF0A2138),
    surfaceContainer = Color(0xFF0F2C4A),
    surfaceContainerHigh = Color(0xFF16385C),
    surfaceContainerHighest = Color(0xFF1E4670)
)

val CutWiseShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

val LocalBlueprintThemeMode = staticCompositionLocalOf { BlueprintThemeMode.LIGHT_PAPER }

@Composable
fun CutWiseTheme(
    themeMode: BlueprintThemeMode = BlueprintThemeMode.LIGHT_PAPER,
    content: @Composable () -> Unit
) {
    val isDark = themeMode != BlueprintThemeMode.LIGHT_PAPER
    val colorScheme = when (themeMode) {
        BlueprintThemeMode.LIGHT_PAPER -> LightPaperColorScheme
        BlueprintThemeMode.DARK_WORKSHOP -> DarkWorkshopColorScheme
        BlueprintThemeMode.HIGH_CONTRAST_BLUEPRINT -> HighContrastBlueprintColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    CompositionLocalProvider(LocalBlueprintThemeMode provides themeMode) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CutWiseTypography,
            shapes = CutWiseShapes,
            content = content
        )
    }
}
