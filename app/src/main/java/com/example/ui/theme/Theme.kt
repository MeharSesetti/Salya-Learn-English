package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class TutorExtendedColors(
    val perfectGreen: Color,
    val perfectGreenContainer: Color,
    val correctionAccent: Color,
    val correctionContainer: Color,
    val onCorrectionContainer: Color,
    val tipAccent: Color,
    val tipContainer: Color,
    val onTipContainer: Color,
)

private val LightExtendedColors = TutorExtendedColors(
    perfectGreen = PerfectGreenLight,
    perfectGreenContainer = PerfectGreenContainerLight,
    correctionAccent = AmberSecondaryLight,
    correctionContainer = AmberContainerLight,
    onCorrectionContainer = OnAmberContainerLight,
    tipAccent = SlateTertiaryLight,
    tipContainer = SlateContainerLight,
    onTipContainer = OnSlateContainerLight,
)

private val DarkExtendedColors = TutorExtendedColors(
    perfectGreen = PerfectGreenDark,
    perfectGreenContainer = PerfectGreenContainerDark,
    correctionAccent = AmberSecondaryDark,
    correctionContainer = AmberContainerDark,
    onCorrectionContainer = OnAmberContainerDark,
    tipAccent = SlateTertiaryDark,
    tipContainer = SlateContainerDark,
    onTipContainer = OnSlateContainerDark,
)

val LocalTutorColors = staticCompositionLocalOf { LightExtendedColors }

private val DarkColorScheme = darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = TealOnPrimaryDark,
    primaryContainer = TealContainerDark,
    onPrimaryContainer = OnTealContainerDark,
    secondary = AmberSecondaryDark,
    onSecondary = OnAmberSecondaryDark,
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = OnAmberContainerDark,
    tertiary = SlateTertiaryDark,
    onTertiary = OnSlateTertiaryDark,
    tertiaryContainer = SlateContainerDark,
    onTertiaryContainer = OnSlateContainerDark,
    background = EspressoBackgroundDark,
    onBackground = IvoryOnBackgroundDark,
    surface = EspressoSurfaceDark,
    onSurface = IvoryOnBackgroundDark,
    surfaceVariant = EspressoSurfaceVariantDark,
    onSurfaceVariant = WarmMutedOnSurfaceVariantDark,
    surfaceContainerLowest = CardSurfaceLowestDark,
    surfaceContainerLow = CardSurfaceLowDark,
    surfaceContainer = CardSurfaceLowDark,
    surfaceContainerHigh = CardSurfaceHighDark,
    outline = WarmOutlineDark,
    outlineVariant = WarmOutlineVariantDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
)

private val LightColorScheme = lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = TealOnPrimaryLight,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = OnTealContainerLight,
    secondary = AmberSecondaryLight,
    onSecondary = OnAmberSecondaryLight,
    secondaryContainer = AmberContainerLight,
    onSecondaryContainer = OnAmberContainerLight,
    tertiary = SlateTertiaryLight,
    onTertiary = OnSlateTertiaryLight,
    tertiaryContainer = SlateContainerLight,
    onTertiaryContainer = OnSlateContainerLight,
    background = IvoryBackgroundLight,
    onBackground = EspressoOnBackgroundLight,
    surface = SandSurfaceLight,
    onSurface = EspressoOnBackgroundLight,
    surfaceVariant = SandSurfaceVariantLight,
    onSurfaceVariant = WarmSlateOnSurfaceVariantLight,
    surfaceContainerLowest = CardSurfaceLowestLight,
    surfaceContainerLow = CardSurfaceLowLight,
    surfaceContainer = CardSurfaceLowLight,
    surfaceContainerHigh = CardSurfaceHighLight,
    outline = WarmOutlineLight,
    outlineVariant = WarmOutlineVariantLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
)

@Composable
fun LinguaVoiceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalTutorColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LinguaTypography,
            shapes = LinguaShapes,
            content = content,
        )
    }
}
