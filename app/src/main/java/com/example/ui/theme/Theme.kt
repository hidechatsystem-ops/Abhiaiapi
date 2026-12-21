package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val AbhiDarkColorScheme = darkColorScheme(
    primary = NeonPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2C164A),
    onPrimaryContainer = SoftLavender,
    secondary = ElectricMagenta,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF3B1646),
    onSecondaryContainer = Color(0xFFF5D0FE),
    tertiary = ElectricCyan,
    onTertiary = Color(0xFF04262C),
    tertiaryContainer = Color(0xFF0E333C),
    onTertiaryContainer = Color(0xFFCFFAFE),
    background = VoidBlack,
    onBackground = FrostWhite,
    surface = ObsidianSurface,
    onSurface = FrostWhite,
    surfaceVariant = VelvetContainer,
    onSurfaceVariant = MutedLilac,
    surfaceContainerLowest = Color(0xFF040307),
    surfaceContainerLow = VelvetContainerLow,
    surfaceContainer = VelvetContainer,
    surfaceContainerHigh = VelvetContainerHigh,
    surfaceContainerHighest = VelvetContainerHighest,
    outline = VioletOutline,
    outlineVariant = VioletOutlineVariant,
    error = SignalErrorDark,
    onError = Color(0xFF3B0000),
    errorContainer = SignalErrorContainerDark,
    onErrorContainer = SignalErrorContainerLight,
)

private val AbhiLightColorScheme = lightColorScheme(
    primary = VividViolet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = ElectricMagenta,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFAE8FF),
    onSecondaryContainer = Color(0xFF701A75),
    tertiary = Color(0xFF0891B2),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCFFAFE),
    onTertiaryContainer = Color(0xFF164E63),
    background = LightLavenderBg,
    onBackground = InkVoid,
    surface = LightSurface,
    onSurface = InkVoid,
    surfaceVariant = LightContainer,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightContainerLow,
    surfaceContainer = LightContainer,
    surfaceContainerHigh = LightContainerHigh,
    surfaceContainerHighest = Color(0xFFD2C4EB),
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = SignalErrorLight,
    onError = Color.White,
    errorContainer = SignalErrorContainerLight,
    onErrorContainer = Color(0xFF7F1D1D),
)

val AbhiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun AbhiAiTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) AbhiDarkColorScheme else AbhiLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AbhiShapes,
        content = content
    )
}
