package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.model.ThemeMode

private val MiraDarkColorScheme = darkColorScheme(
    primary = CyanGlow,
    onPrimary = Color(0xFF001F2E),
    primaryContainer = CyanGlowContainer,
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = VioletNeural,
    onSecondary = Color(0xFF1E1042),
    secondaryContainer = VioletContainer,
    onSecondaryContainer = Color(0xFFEDE9FE),
    tertiary = MintBio,
    onTertiary = Color(0xFF00291B),
    background = ObsidianBg,
    onBackground = StarlightText,
    surface = ObsidianSurface,
    onSurface = StarlightText,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = MutedSlateDark,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutline.copy(alpha = 0.5f),
    error = ErrorRoseDark,
    onError = Color(0xFF3F0010)
)

private val MiraLightColorScheme = lightColorScheme(
    primary = CobaltCyan,
    onPrimary = Color.White,
    primaryContainer = CobaltContainer,
    onPrimaryContainer = Color(0xFF082F49),
    secondary = IndigoNeural,
    onSecondary = Color.White,
    secondaryContainer = IndigoContainer,
    onSecondaryContainer = Color(0xFF2E1065),
    tertiary = EmeraldBio,
    onTertiary = Color.White,
    background = PearlBg,
    onBackground = DeepInk,
    surface = PearlSurface,
    onSurface = DeepInk,
    surfaceVariant = PearlSurfaceVariant,
    onSurfaceVariant = MutedSlateLight,
    outline = PearlOutline,
    outlineVariant = PearlOutline.copy(alpha = 0.6f),
    error = ErrorRoseLight,
    onError = Color.White
)

private val MiraShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun MiraTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val colorScheme = if (useDark) MiraDarkColorScheme else MiraLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MiraTypography,
        shapes = MiraShapes,
        content = content
    )
}
