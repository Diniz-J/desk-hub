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
 * Top-level theme. The transition between day and night animates every
 * semantic color token so the app slides between identities instead of
 * snapping. Screens never branch on the active theme; they read tokens
 * through [DeskHubTheme.colors].
 */
@Composable
fun DeskHubTheme(
    useDarkTheme: Boolean,
    palette: ColorPalette = ColorPalette.DEFAULT,
    softLightBackground: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme = palette.scheme()
    // O fundo pastel so se aplica no modo claro; no escuro o fundo ja e suave.
    val target = when {
        useDarkTheme -> scheme.dark
        softLightBackground -> scheme.light.toSoftLight()
        else -> scheme.light
    }
    val transition = tween<androidx.compose.ui.graphics.Color>(durationMillis = 900)

    val background by animateColorAsState(target.background, transition, label = "bg")
    val surface by animateColorAsState(target.surface, transition, label = "surface")
    val surfaceMuted by animateColorAsState(target.surfaceMuted, transition, label = "surfaceMuted")
    val divider by animateColorAsState(target.divider, transition, label = "divider")
    val textPrimary by animateColorAsState(target.textPrimary, transition, label = "textPrimary")
    val textSecondary by animateColorAsState(target.textSecondary, transition, label = "textSecondary")
    val textMuted by animateColorAsState(target.textMuted, transition, label = "textMuted")
    val accent by animateColorAsState(target.accent, transition, label = "accent")
    val accentSecondary by animateColorAsState(target.accentSecondary, transition, label = "accentSecondary")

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
        isDark = target.isDark,
    )

    val materialScheme = if (useDarkTheme) {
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
