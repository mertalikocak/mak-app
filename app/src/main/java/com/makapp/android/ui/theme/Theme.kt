package com.makapp.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val MakAppColorScheme = darkColorScheme(
    primary = TextPrimary,
    onPrimary = BgPage,
    secondary = AccentAmber,
    onSecondary = BgPage,
    background = BgPage,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceRaised,
    onSurfaceVariant = TextSecondary,
    outline = HairlineBorder,
    outlineVariant = HairlineBorder,
    error = SemanticNegative,
    onError = TextPrimary,
)

@Composable
fun MakAppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MakAppColorScheme,
        typography = MakAppTypography,
        content = content,
    )
}
