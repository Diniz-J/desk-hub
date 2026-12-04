package com.deskhub.app.core.design

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.deskhub.app.R

/**
 * Typography is intentionally restrained: Rubik as a single family with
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

// Rubik e uma fonte variavel: um unico arquivo serve todos os pesos via eixo wght.
// variationSettings ainda e API experimental do Compose, dai o opt-in.
@OptIn(ExperimentalTextApi::class)
private val Rubik = FontFamily(
    Font(R.font.rubik_variable, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.rubik_variable, weight = FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
)

private val family = Rubik

internal val DefaultDeskHubTypography = DeskHubTypography(
    clock = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Medium,
        fontSize = 200.sp,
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
