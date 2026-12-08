package com.deskhub.app.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue

/**
 * Top-level theme. [colors] ja vem resolvido para a fase do dia atual (ver
 * [ThemePhase] e [colorsFor]); aqui so animamos cada token semantico para que o
 * app deslize entre as fases em vez de saltar. Telas nunca ramificam no tema:
 * leem os tokens por [DeskHubTheme.colors].
 */
@Composable
fun DeskHubTheme(
    colors: DeskHubColors,
    content: @Composable () -> Unit,
) {
    val transition = tween<androidx.compose.ui.graphics.Color>(durationMillis = 900)

    val background by animateColorAsState(colors.background, transition, label = "bg")
    val surface by animateColorAsState(colors.surface, transition, label = "surface")
    val surfaceMuted by animateColorAsState(colors.surfaceMuted, transition, label = "surfaceMuted")
    val divider by animateColorAsState(colors.divider, transition, label = "divider")
    val textPrimary by animateColorAsState(colors.textPrimary, transition, label = "textPrimary")
    val textSecondary by animateColorAsState(colors.textSecondary, transition, label = "textSecondary")
    val textMuted by animateColorAsState(colors.textMuted, transition, label = "textMuted")
    val accent by animateColorAsState(colors.accent, transition, label = "accent")
    val accentSecondary by animateColorAsState(colors.accentSecondary, transition, label = "accentSecondary")

    val animatedColors = DeskHubColors(
        background = background,
        surface = surface,
        surfaceMuted = surfaceMuted,
        divider = divider,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        textMuted = textMuted,
        accent = accent,
        accentSecondary = accentSecondary,
        isDark = colors.isDark,
    )

    val materialScheme = if (colors.isDark) {
        darkColorScheme(
            background = animatedColors.background,
            surface = animatedColors.surface,
            onBackground = animatedColors.textPrimary,
            onSurface = animatedColors.textPrimary,
            primary = animatedColors.accent,
            onPrimary = animatedColors.background,
        )
    } else {
        lightColorScheme(
            background = animatedColors.background,
            surface = animatedColors.surface,
            onBackground = animatedColors.textPrimary,
            onSurface = animatedColors.textPrimary,
            primary = animatedColors.accent,
            onPrimary = animatedColors.background,
        )
    }

    CompositionLocalProvider(
        LocalDeskHubColors provides animatedColors,
        LocalDeskHubTypography provides DefaultDeskHubTypography,
        LocalDeskHubSpacing provides DeskHubSpacing(),
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = MaterialBridgeTypography,
            content = content,
        )
    }
}

object DeskHubTheme {
    val colors: DeskHubColors
        @Composable get() = LocalDeskHubColors.current
    val typography: DeskHubTypography
        @Composable get() = LocalDeskHubTypography.current
    val spacing: DeskHubSpacing
        @Composable get() = LocalDeskHubSpacing.current
}
