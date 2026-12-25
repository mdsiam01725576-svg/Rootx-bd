package com.rootxadmin.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AdminBg = Color(0xFF020008)
val AdminSurface = Color(0xFF0C0518)
val AdminSurfaceHigh = Color(0xFF160B2B)
val AdminWhite = Color(0xFFF6F2FF)
val AdminMuted = Color(0xFF9F96B5)
val AdminCyan = Color(0xFF00E5FF)
val AdminMagenta = Color(0xFFFF2BD6)
val AdminPurple = Color(0xFF9D4EDD)
val AdminGreen = Color(0xFF00F5A0)
val AdminAmber = Color(0xFFFFB703)
val AdminRed = Color(0xFFFF3864)
val AdminBorder = Color(0xFF2D1E4F)

private val AdminDarkColors = darkColorScheme(
    primary = AdminCyan,
    onPrimary = AdminBg,
    secondary = AdminMagenta,
    onSecondary = AdminWhite,
    tertiary = AdminPurple,
    background = AdminBg,
    onBackground = AdminWhite,
    surface = AdminSurface,
    onSurface = AdminWhite,
    surfaceVariant = AdminSurfaceHigh,
    onSurfaceVariant = AdminMuted,
    error = AdminRed,
    onError = AdminWhite,
    outline = AdminBorder
)

@Composable
fun RootxAdminTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AdminDarkColors,
        content = content
    )
}
