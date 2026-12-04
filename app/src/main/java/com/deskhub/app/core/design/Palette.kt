package com.deskhub.app.core.design

import androidx.compose.ui.graphics.Color

/**
 * Raw color palette. Screens never reference these directly. They flow into
 * [DeskHubColors] through [LightDeskHubColors] and [DarkDeskHubColors], and
 * screens consume the semantic tokens instead.
 */
internal object Palette {
    val WarmOffWhite = Color(0xFFE9E8E2)
    val SoftGray = Color(0xFFD4D6CE)
    val Sage = Color(0xFFA8B5A0)
    val BlueGray = Color(0xFF788B99)
    val Graphite = Color(0xFF343936)

    // Derived shades kept close to the core five so the aesthetic stays cohesive.
    val WarmOffWhiteMuted = Color(0xFFDCDBD5)
    val GraphiteSoft = Color(0xFF454A47)
    val GraphiteDeep = Color(0xFF2A2E2B)
    val SageDim = Color(0xFF8A9684)
    val BlueGrayDim = Color(0xFF627481)
}
