package com.psi.proofmewrong.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val PsiDarkColors = darkColorScheme(
    primary = Color(0xFF8192FF),
    onPrimary = Color(0xFF0A1033),
    primaryContainer = Color(0xFF1B254B),
    onPrimaryContainer = Color(0xFFE3E7FF),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF00291D),
    secondaryContainer = Color(0xFF0E392C),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = Color(0xFFFBBF24),
    background = Color(0xFF090D16),
    onBackground = Color(0xFFEDF1FA),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFEDF1FA),
    surfaceVariant = Color(0xFF1A2236),
    onSurfaceVariant = Color(0xFF9BA8C4),
    outline = Color(0xFF2B3654),
    error = Color(0xFFFF6B6B)
)

private val PsiShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp)
)

@Composable
fun PsiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PsiDarkColors,
        shapes = PsiShapes,
        content = content
    )
}
