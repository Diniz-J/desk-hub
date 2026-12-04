package com.deskhub.app.core.design

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Semantic color tokens. Screens read these; they do not touch [Palette].
 * The same token names exist in both day and night, so screens stay identical
 * and only the resolved values differ.
 */
@Immutable
data class DeskHubColors(
    val background: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val divider: Color,

    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,

    val accent: Color,
    val accentSecondary: Color,

    val isDark: Boolean,
)

internal val LightDeskHubColors = DeskHubColors(
    background = Palette.WarmOffWhite,
    surface = Palette.SoftGray,
    surfaceMuted = Palette.WarmOffWhiteMuted,
    divider = Palette.SoftGray,
    textPrimary = Palette.Graphite,
    textSecondary = Palette.GraphiteSoft,
    textMuted = Palette.BlueGrayDim,
    accent = Palette.Sage,
    accentSecondary = Palette.BlueGray,
    isDark = false,
)

internal val DarkDeskHubColors = DeskHubColors(
    background = Palette.Graphite,
    surface = Palette.GraphiteSoft,
    surfaceMuted = Palette.GraphiteDeep,
    divider = Palette.GraphiteSoft,
    textPrimary = Palette.WarmOffWhite,
    textSecondary = Palette.SoftGray,
    textMuted = Palette.BlueGray,
    accent = Palette.SageDim,
    accentSecondary = Palette.BlueGrayDim,
    isDark = true,
)

val LocalDeskHubColors = staticCompositionLocalOf { LightDeskHubColors }
