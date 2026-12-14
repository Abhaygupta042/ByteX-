package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = InkIndigo,
    onPrimary = Color.White,
    primaryContainer = InkIndigoContainer,
    onPrimaryContainer = OnInkIndigoContainer,
    secondary = SaffronGold,
    onSecondary = Color.White,
    secondaryContainer = SaffronContainer,
    onSecondaryContainer = OnSaffronContainer,
    tertiary = ChalkTeal,
    onTertiary = Color.White,
    tertiaryContainer = ChalkTealContainer,
    onTertiaryContainer = OnChalkTealContainer,
    background = PaperIvory,
    onBackground = InkTextPrimary,
    surface = PaperCard,
    onSurface = InkTextPrimary,
    surfaceVariant = PaperWarmVariant,
    onSurfaceVariant = InkTextSecondary,
    outline = PaperOutline,
    error = ArRedBorder,
    onError = Color.White,
    errorContainer = ArRedSurface,
    onErrorContainer = ArRedText
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF93B4FF),
    onPrimary = Color(0xFF0A1936),
    primaryContainer = InkIndigoLight,
    onPrimaryContainer = Color(0xFFE6EEFF),
    secondary = SaffronBright,
    onSecondary = Color(0xFF2E1500),
    secondaryContainer = Color(0xFF533000),
    onSecondaryContainer = SaffronContainer,
    tertiary = Color(0xFF2DD4BF),
    onTertiary = Color(0xFF042F2E),
    tertiaryContainer = Color(0xFF115E59),
    onTertiaryContainer = ChalkTealContainer,
    background = SlateNight,
    onBackground = ChalkTextPrimary,
    surface = SlateCard,
    onSurface = ChalkTextPrimary,
    surfaceVariant = SlateVariant,
    onSurfaceVariant = ChalkTextSecondary,
    outline = SlateOutline,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

@Composable
fun LipiGuruTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
