package com.deskhub.app.core.design

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Typography is intentionally restrained: a single sans-serif family with
 * clear hierarchy. The clock gets its own display style so it keeps the
 * same weight across the app.
 */
@Immutable
data class DeskHubTypography(
    val clock: TextStyle,
    val date: TextStyle,
    val headline: TextStyle,
    val title: TextStyle,
    val body: TextStyle,
    val bodySmall: TextStyle,
    val label: TextStyle,
)

private val family = FontFamily.SansSerif

internal val DefaultDeskHubTypography = DeskHubTypography(
    clock = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Light,
        fontSize = 140.sp,
        letterSpacing = (-4).sp,
    ),
    date = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        letterSpacing = 0.5.sp,
    ),
    headline = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
    ),
    title = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
    ),
    body = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
    ),
    label = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 1.sp,
    ),
)

val LocalDeskHubTypography = staticCompositionLocalOf { DefaultDeskHubTypography }

internal val MaterialBridgeTypography = Typography(
    bodyLarge = DefaultDeskHubTypography.body,
    bodyMedium = DefaultDeskHubTypography.bodySmall,
    titleLarge = DefaultDeskHubTypography.title,
    titleMedium = DefaultDeskHubTypography.title,
    labelLarge = DefaultDeskHubTypography.label,
)
