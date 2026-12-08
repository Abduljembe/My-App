package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val NjiaDarkColorScheme = darkColorScheme(
    primary = ElectricTeal,
    onPrimary = CockpitDeepWell,
    primaryContainer = Color(0xFF0A3D39),
    onPrimaryContainer = ElectricTeal,
    secondary = InfoCyan,
    onSecondary = CockpitDeepWell,
    secondaryContainer = Color(0xFF0E2C45),
    onSecondaryContainer = InfoCyan,
    tertiary = CautionGold,
    onTertiary = CockpitDeepWell,
    tertiaryContainer = Color(0xFF332609),
    onTertiaryContainer = CautionGold,
    background = CockpitCanvas,
    onBackground = TextPrimary,
    surface = CockpitCard,
    onSurface = TextPrimary,
    surfaceVariant = CockpitCardElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = CockpitDeepWell,
    surfaceContainerLow = CockpitWell,
    surfaceContainer = CockpitCard,
    surfaceContainerHigh = CockpitCardElevated,
    outline = CockpitBorder,
    outlineVariant = CockpitBorderSubtle,
    error = BearishRed,
    onError = Color.White,
    errorContainer = Color(0xFF3B101C),
    onErrorContainer = BearishRed
)

val NjiaShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun NjiaFedhaTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = NjiaDarkColorScheme,
        typography = NjiaTypography,
        shapes = NjiaShapes,
        content = content
    )
}
