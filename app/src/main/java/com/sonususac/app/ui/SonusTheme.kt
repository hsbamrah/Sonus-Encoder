package com.sonususac.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object SonusColors {
    val Canvas = Color(0xFFF6F6F3)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceMuted = Color(0xFFF0F0EC)
    val Border = Color(0xFFE5E5E0)
    val Ink = Color(0xFF141518)
    val InkMuted = Color(0xFF5A5F6B)
    val Accent = Color(0xFFD94E18)
    val AccentSoft = Color(0xFFFFF3ED)
    val Success = Color(0xFF15803D)
    val SuccessSoft = Color(0xFFF0FDF4)
    val Error = Color(0xFFDC2626)
    val ErrorSoft = Color(0xFFFEF2F2)
}

private val SonusLightColorScheme = lightColorScheme(
    primary = SonusColors.Accent,
    onPrimary = Color.White,
    secondary = SonusColors.Ink,
    onSecondary = Color.White,
    background = SonusColors.Canvas,
    onBackground = SonusColors.Ink,
    surface = SonusColors.Surface,
    onSurface = SonusColors.Ink,
    surfaceVariant = SonusColors.SurfaceMuted,
    onSurfaceVariant = SonusColors.InkMuted,
    outline = SonusColors.Border,
    error = SonusColors.Error,
    onError = Color.White
)

@Composable
fun SonusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SonusLightColorScheme,
        content = content
    )
}
