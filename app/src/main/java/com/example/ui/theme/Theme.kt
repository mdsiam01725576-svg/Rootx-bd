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

private val RootxDarkScheme = darkColorScheme(
    primary = RootxGold,
    onPrimary = Color(0xFF1A1405),
    primaryContainer = RootxCardMid,
    onPrimaryContainer = RootxGoldLight,
    secondary = RootxGoldLight,
    onSecondary = Color(0xFF1A1405),
    secondaryContainer = Color(0xFF282012),
    onSecondaryContainer = RootxWhite,
    tertiary = RootxGreen,
    onTertiary = Color(0xFF022014),
    background = RootxBg,
    onBackground = RootxWhite,
    surface = RootxCardDark,
    onSurface = RootxWhite,
    surfaceVariant = RootxCardMid,
    onSurfaceVariant = RootxMuted,
    outline = RootxBorderGlow,
    outlineVariant = RootxBorderSubtle,
    error = RootxRed,
    onError = Color.White
)

private val RootxShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MiForgeTheme(
    darkTheme: Boolean = true,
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
        colorScheme = RootxDarkScheme,
        typography = Typography,
        shapes = RootxShapes,
        content = content
    )
}
