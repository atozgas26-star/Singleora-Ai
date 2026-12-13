package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class SignaloraExtendedColors(
    val buy: Color,
    val buyContainer: Color,
    val sell: Color,
    val sellContainer: Color,
    val hold: Color,
    val holdContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val electricBlue: Color,
    val royalIndigo: Color,
    val royalIndigoContainer: Color,
    val cyan: Color,
    val cyanContainer: Color,
    val optionsPurple: Color,
    val optionsPurpleContainer: Color,
    val cardBorder: Color,
    val elevatedSurface: Color,
    val heroGradientStart: Color,
    val heroGradientEnd: Color,
    val glassSurface: Color,
    val glassSurfaceTop: Color,
    val navyGradientTop: Color,
    val navyGradientBottom: Color,
    val isDark: Boolean
)

private val DarkExtendedColors = SignaloraExtendedColors(
    buy = BuyGreen,
    buyContainer = BuyGreenContainerDark,
    sell = SellRed,
    sellContainer = SellRedContainerDark,
    hold = HoldGrey,
    holdContainer = HoldContainerDark,
    warning = WarningAmber,
    warningContainer = WarningContainerDark,
    electricBlue = ElectricBlue,
    royalIndigo = RoyalIndigoLight,
    royalIndigoContainer = RoyalIndigoContainerDark,
    cyan = HighlightCyan,
    cyanContainer = HighlightCyanContainer,
    optionsPurple = OptionsPurple,
    optionsPurpleContainer = OptionsPurpleContainer,
    cardBorder = CharcoalBorder,
    elevatedSurface = CharcoalSurfaceElevated,
    heroGradientStart = Color(0xFF0E1D42),
    heroGradientEnd = Color(0xFF1A2D63),
    glassSurface = Color(0xE60D172E),
    glassSurfaceTop = Color(0xF2152447),
    navyGradientTop = CharcoalBg,
    navyGradientBottom = NavyGradientBottom,
    isDark = true
)

private val LightExtendedColors = SignaloraExtendedColors(
    buy = BuyGreenDark,
    buyContainer = BuyGreenContainerLight,
    sell = SellRedDark,
    sellContainer = SellRedContainerLight,
    hold = HoldGrey,
    holdContainer = HoldContainerLight,
    warning = WarningAmberDark,
    warningContainer = WarningContainerLight,
    electricBlue = ElectricBlue,
    royalIndigo = RoyalIndigo,
    royalIndigoContainer = RoyalIndigoContainerLight,
    cyan = Color(0xFF0284C7),
    cyanContainer = Color(0xFFE0F2FE),
    optionsPurple = OptionsPurpleDark,
    optionsPurpleContainer = Color(0xFFEDE9FE),
    cardBorder = LightBorder,
    elevatedSurface = LightSurfaceElevated,
    heroGradientStart = Color(0xFF1D4ED8),
    heroGradientEnd = Color(0xFF4F46E5),
    glassSurface = Color(0xF5FFFFFF),
    glassSurfaceTop = Color(0xFFF4F8FF),
    navyGradientTop = LightBg,
    navyGradientBottom = Color(0xFFEAF0FA),
    isDark = false
)

val LocalSignaloraColors = staticCompositionLocalOf { DarkExtendedColors }

private val SignaloraDarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = PureWhite,
    primaryContainer = ElectricBlueContainer,
    onPrimaryContainer = PureWhite,
    secondary = OptionsPurple,
    onSecondary = PureWhite,
    secondaryContainer = OptionsPurpleContainer,
    onSecondaryContainer = PureWhite,
    tertiary = HighlightCyan,
    onTertiary = CharcoalBg,
    background = CharcoalBg,
    onBackground = TextPrimaryDark,
    surface = CharcoalSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = CharcoalSurfaceElevated,
    onSurfaceVariant = TextSecondaryDark,
    outline = CharcoalBorder,
    error = SellRed,
    onError = PureWhite,
    errorContainer = SellRedContainerDark,
    onErrorContainer = PureWhite
)

private val SignaloraLightColorScheme = lightColorScheme(
    primary = RoyalIndigo,
    onPrimary = PureWhite,
    primaryContainer = RoyalIndigoContainerLight,
    onPrimaryContainer = RoyalIndigoDark,
    secondary = ElectricBlue,
    onSecondary = PureWhite,
    secondaryContainer = Color(0xFFDBEAFE),
    onSecondaryContainer = Color(0xFF1E3A8A),
    tertiary = BuyGreenDark,
    onTertiary = PureWhite,
    background = LightBg,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = TextSecondaryLight,
    outline = LightBorder,
    error = SellRedDark,
    onError = PureWhite,
    errorContainer = SellRedContainerLight,
    onErrorContainer = Color(0xFF7F1D1D)
)

val SignaloraShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

enum class AppThemeMode {
    SYSTEM, DARK, LIGHT
}

@Composable
fun SignaloraTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    val colorScheme = if (useDarkTheme) SignaloraDarkColorScheme else SignaloraLightColorScheme
    val extendedColors = if (useDarkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalSignaloraColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SignaloraTypography,
            shapes = SignaloraShapes,
            content = content
        )
    }
}
