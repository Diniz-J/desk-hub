package com.deskhub.app.core.design

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorPalettesTest {

    @Test fun `every palette resolves to a scheme with the right isDark flags`() {
        ColorPalette.values().forEach { palette ->
            val scheme = palette.scheme()
            assertFalse("${palette.name} light.isDark", scheme.light.isDark)
            assertTrue("${palette.name} dark.isDark", scheme.dark.isDark)
        }
    }

    @Test fun `body text stays legible over the background in both modes`() {
        ColorPalette.values().forEach { palette ->
            val scheme = palette.scheme()
            assertAaContrast(palette, "light", scheme.light.textPrimary, scheme.light.background)
            assertAaContrast(palette, "dark", scheme.dark.textPrimary, scheme.dark.background)
        }
    }

    @Test fun `soft light background keeps body text legible`() {
        ColorPalette.values().forEach { palette ->
            val soft = palette.scheme().light.toSoftLight()
            assertFalse("${palette.name} soft.isDark", soft.isDark)
            assertAaContrast(palette, "soft", soft.textPrimary, soft.background)
        }
    }

    @Test fun `fromName falls back to default and round-trips known names`() {
        assertEquals(ColorPalette.DEFAULT, ColorPalette.fromName(null))
        assertEquals(ColorPalette.DEFAULT, ColorPalette.fromName("not-a-palette"))
        ColorPalette.values().forEach { palette ->
            assertEquals(palette, ColorPalette.fromName(palette.name))
        }
    }

    private fun assertAaContrast(palette: ColorPalette, mode: String, fg: Color, bg: Color) {
        val ratio = contrastRatio(fg, bg)
        assertTrue(
            "${palette.name} $mode contrast $ratio below AA 4.5",
            ratio >= 4.5,
        )
    }

    // Razao de contraste WCAG 2.x entre duas cores opacas.
    private fun contrastRatio(a: Color, b: Color): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun relativeLuminance(c: Color): Double =
        0.2126 * linearize(c.red) + 0.7152 * linearize(c.green) + 0.0722 * linearize(c.blue)

    private fun linearize(channel: Float): Double {
        val s = channel.toDouble()
        return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
    }
}
