package com.psi.proofmewrong.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PsiDarkColors = darkColorScheme(
    primary = Color(0xFF7C8CFF),
    onPrimary = Color(0xFF0A1033),
    primaryContainer = Color(0xFF1F2A5A),
    onPrimaryContainer = Color(0xFFDDE2FF),
    secondary = Color(0xFF38D9A9),
    onSecondary = Color(0xFF00291D),
    secondaryContainer = Color(0xFF0C3D2E),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = Color(0xFFFFB74D),
    background = Color(0xFF0B0F19),
    onBackground = Color(0xFFE6EAF5),
    surface = Color(0xFF121826),
    onSurface = Color(0xFFE6EAF5),
    surfaceVariant = Color(0xFF1C2438),
    onSurfaceVariant = Color(0xFFA4B0C9),
    error = Color(0xFFFF6B6B)
)

@Composable
fun PsiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PsiDarkColors,
        content = content
    )
}
