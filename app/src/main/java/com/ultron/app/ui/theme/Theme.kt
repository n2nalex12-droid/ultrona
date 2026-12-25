package com.ultron.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Shared palette. Other UI files can import these directly from this file.
val UltronAccent: Color = Color(0xFF52D8FF)
val UltronAccentDark: Color = Color(0xFF006782)
val UltronRed: Color = Color(0xFFFF5A6B)
val UltronGreen: Color = Color(0xFF4ADE80)
val UltronAmber: Color = Color(0xFFFBBF24)
val UltronBackground: Color = Color(0xFF07090C)
val UltronSurface: Color = Color(0xFF0F141A)
val UltronText: Color = Color(0xFFE8EEF4)
val UltronMuted: Color = Color(0xFF9AA8B6)

/** Deep near-black surfaces, cyan accent, high contrast text. */
val UltronDarkColors = darkColorScheme(
    primary = UltronAccent,
    onPrimary = Color(0xFF00202B),
    primaryContainer = Color(0xFF0B3A4A),
    onPrimaryContainer = Color(0xFFB8ECFF),
    inversePrimary = UltronAccentDark,
    secondary = Color(0xFF8FC7FF),
    onSecondary = Color(0xFF002F52),
    secondaryContainer = Color(0xFF123A57),
    onSecondaryContainer = Color(0xFFD3E8FF),
    tertiary = UltronRed,
    onTertiary = Color(0xFF3A0008),
    tertiaryContainer = Color(0xFF5A1620),
    onTertiaryContainer = Color(0xFFFFD9DD),
    background = UltronBackground,
    onBackground = UltronText,
    surface = UltronSurface,
    onSurface = UltronText,
    surfaceVariant = Color(0xFF1A232D),
    onSurfaceVariant = Color(0xFFB8C4D0),
    outline = Color(0xFF3A4856),
    outlineVariant = Color(0xFF26323D),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3A0000),
    errorContainer = Color(0xFF5C1A1A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = UltronText,
    inverseOnSurface = Color(0xFF10161C),
    scrim = Color.Black
)

/** Clean light surfaces with a deeper cyan accent for good contrast. */
val UltronLightColors = lightColorScheme(
    primary = UltronAccentDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB8ECFF),
    onPrimaryContainer = Color(0xFF001F29),
    inversePrimary = UltronAccent,
    secondary = Color(0xFF3A6785),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFE5FF),
    onSecondaryContainer = Color(0xFF001D33),
    tertiary = Color(0xFFB3261E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDAD6),
    onTertiaryContainer = Color(0xFF410002),
    background = Color(0xFFF6F9FC),
    onBackground = Color(0xFF11181F),
    surface = Color.White,
    onSurface = Color(0xFF11181F),
    surfaceVariant = Color(0xFFE0E8F0),
    onSurfaceVariant = Color(0xFF3F4A56),
    outline = Color(0xFF6F7B88),
    outlineVariant = Color(0xFFC4CED8),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF2B3138),
    inverseOnSurface = Color(0xFFEDF1F6),
    scrim = Color.Black
)

val UltronTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.5.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.5.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.4.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.6.sp
    )
)

/**
 * Ultron theme. Dynamic colour is off: Ultron always uses its own dark or light scheme.
 * The activity background comes from res/values/themes.xml.
 */
@Composable
fun UltronTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) UltronDarkColors else UltronLightColors,
        typography = UltronTypography,
        content = content
    )
}
