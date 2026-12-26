package com.yrlwa.spacelingo.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yrlwa.spacelingo.R
import com.yrlwa.spacelingo.model.AppFont
import com.yrlwa.spacelingo.model.AppSettings

// iOS system colors (light appearance).
val IosGroupedBackground = Color(0xFFF2F2F7)
val IosSecondaryGroupedBackground = Color(0xFFFFFFFF)
val IosLabel = Color(0xFF000000)
val IosSecondaryLabel = Color(0x993C3C43)
val IosTertiaryLabel = Color(0x4D3C3C43)
val IosQuaternaryLabel = Color(0x2E3C3C43)
val IosSeparator = Color(0x4D3C3C43)
val IosOpaqueSeparator = Color(0xFFC6C6C8)
val IosSystemBlue = Color(0xFF007AFF)
val IosSystemGreen = Color(0xFF34C759)
val IosSystemRed = Color(0xFFFF3B30)
val IosSystemOrange = Color(0xFFFF9500)
val IosSystemGray = Color(0xFF8E8E93)
val IosSystemGray2 = Color(0xFFAEAEB2)
val IosSystemGray3 = Color(0xFFC7C7CC)
val IosSystemGray4 = Color(0xFFD1D1D6)
val IosSystemGray5 = Color(0xFFE5E5EA)
val IosSystemGray6 = Color(0xFFF2F2F7)
val IosFill = Color(0x1F787880)

val IosCardShape = RoundedCornerShape(12.dp)
val IosButtonShape = RoundedCornerShape(12.dp)
val IosSegmentShape = RoundedCornerShape(9.dp)
val IosPillShape = RoundedCornerShape(percent = 50)

// Compatibility aliases for still-referenced internal names.
val PaperCanvas = IosGroupedBackground
val CardSurface = IosSecondaryGroupedBackground
val MutedSurface = IosSystemGray6
val SubduedSurface = IosSystemGray6
val Ink = IosLabel
val InkSoft = IosSecondaryLabel
val InkFaint = IosTertiaryLabel
val Hairline = IosSeparator
val Accent = IosSystemBlue
val AccentSoft = Color(0x1F007AFF)
val Danger = IosSystemRed
val DangerSoft = Color(0x1FFF3B30)
val Warning = IosSystemOrange
val WarningSoft = Color(0x1FFF9500)
val Muted = IosSecondaryLabel
val Dim = IosTertiaryLabel
val BgTop = IosGroupedBackground
val BgBottom = IosGroupedBackground
val Card = IosSecondaryGroupedBackground
val CardHigh = IosSystemGray6
val Line = IosSeparator
val Violet = IosSystemBlue
val VioletDeep = IosSystemBlue
val Cyan = IosSystemBlue
val Green = IosSystemGreen
val Red = IosSystemRed
val Amber = IosSystemOrange
val CardShape = IosCardShape
val ButtonShape = IosButtonShape
val RowShape = IosCardShape
val PillShape = IosPillShape

private val IosColors = lightColorScheme(
    primary = IosSystemBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E8FF),
    onPrimaryContainer = IosSystemBlue,
    secondary = IosSystemBlue,
    onSecondary = Color.White,
    secondaryContainer = IosSystemGray6,
    onSecondaryContainer = IosLabel,
    tertiary = IosSystemGreen,
    onTertiary = Color.White,
    background = IosGroupedBackground,
    onBackground = IosLabel,
    surface = IosSecondaryGroupedBackground,
    onSurface = IosLabel,
    surfaceVariant = IosSystemGray6,
    onSurfaceVariant = IosSecondaryLabel,
    outline = IosSeparator,
    outlineVariant = IosSeparator,
    error = IosSystemRed,
    onError = Color.White,
    errorContainer = Color(0xFFFFE5E3),
    onErrorContainer = IosSystemRed,
)

private fun iosColors(background: Color) = IosColors.copy(
    background = background,
    onBackground = IosLabel,
)

private val LoliFontFamily = FontFamily(Font(R.font.loli))

private fun fontFamilyFor(font: AppFont): FontFamily = when (font) {
    AppFont.SYSTEM -> FontFamily.SansSerif
    AppFont.SERIF -> FontFamily.Serif
    AppFont.MONO -> FontFamily.Monospace
    AppFont.LOLI -> LoliFontFamily
}

private fun iosTypography(fontFamily: FontFamily): Typography {
    fun style(weight: FontWeight, size: TextUnit, lineHeight: TextUnit) = TextStyle(
        fontFamily = fontFamily,
        fontWeight = weight,
        fontSize = size,
        lineHeight = lineHeight,
    )

    return Typography(
        displayLarge = style(FontWeight.Bold, 34.sp, 41.sp),
        displaySmall = style(FontWeight.Bold, 34.sp, 41.sp),
        headlineLarge = style(FontWeight.Bold, 28.sp, 34.sp),
        headlineMedium = style(FontWeight.Bold, 22.sp, 28.sp),
        headlineSmall = style(FontWeight.SemiBold, 20.sp, 25.sp),
        titleLarge = style(FontWeight.SemiBold, 17.sp, 22.sp),
        titleMedium = style(FontWeight.Normal, 17.sp, 22.sp),
        titleSmall = style(FontWeight.SemiBold, 15.sp, 20.sp),
        bodyLarge = style(FontWeight.Normal, 17.sp, 22.sp),
        bodyMedium = style(FontWeight.Normal, 15.sp, 20.sp),
        bodySmall = style(FontWeight.Normal, 13.sp, 18.sp),
        labelLarge = style(FontWeight.SemiBold, 17.sp, 22.sp),
        labelMedium = style(FontWeight.Medium, 15.sp, 20.sp),
        labelSmall = style(FontWeight.Normal, 13.sp, 18.sp),
    )
}

private val SpaceShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun SpaceLingoTheme(
    settings: AppSettings = AppSettings(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = iosColors(Color(settings.background.argb)),
        typography = iosTypography(fontFamilyFor(settings.fontOption)),
        shapes = SpaceShapes,
        content = content,
    )
}
