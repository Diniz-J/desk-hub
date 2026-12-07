package com.deskhub.app.core.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Paletas de cor que o usuario final escolhe em Settings. Cada paleta e um par
 * [PaletteScheme] (claro + escuro) de tokens [DeskHubColors] ja resolvidos. O
 * eixo dia/noite ([com.deskhub.app.core.datastore.ThemeMode]) continua
 * ortogonal: escolher a paleta troca a identidade, escolher o modo troca a
 * variante clara/escura dessa mesma paleta.
 *
 * Telas nunca referenciam as cores cruas daqui, do mesmo jeito que nunca tocam
 * [Palette]: tudo flui para os tokens semanticos.
 */
enum class ColorPalette(val displayName: String) {
    SAGE("Sage"),
    SLATE("Slate"),
    CLAY("Clay"),
    MONO("Mono"),
    ;

    companion object {
        /** Paleta usada quando nada foi escolhido (mantem a identidade original). */
        val DEFAULT = SAGE

        /** Resolve o nome persistido, caindo no [DEFAULT] se ausente ou invalido. */
        fun fromName(name: String?): ColorPalette =
            name?.let { runCatching { valueOf(it) }.getOrNull() } ?: DEFAULT
    }
}

@Immutable
data class PaletteScheme(val light: DeskHubColors, val dark: DeskHubColors)

/** Par claro/escuro de cada paleta. */
internal fun ColorPalette.scheme(): PaletteScheme = when (this) {
    ColorPalette.SAGE -> PaletteScheme(LightDeskHubColors, DarkDeskHubColors)
    ColorPalette.SLATE -> SlateScheme
    ColorPalette.CLAY -> ClayScheme
    ColorPalette.MONO -> MonoScheme
}

// --- Slate: azul-aco frio, sobrio ---
private val SlateScheme = PaletteScheme(
    light = DeskHubColors(
        background = Color(0xFFECEEF1),
        surface = Color(0xFFD7DCE2),
        surfaceMuted = Color(0xFFE2E5E9),
        divider = Color(0xFFD7DCE2),
        textPrimary = Color(0xFF2B3440),
        textSecondary = Color(0xFF3C4857),
        textMuted = Color(0xFF6B7A8D),
        accent = Color(0xFF5B7FA6),
        accentSecondary = Color(0xFF7E9AA6),
        isDark = false,
    ),
    dark = DeskHubColors(
        background = Color(0xFF1E2630),
        surface = Color(0xFF2C3744),
        surfaceMuted = Color(0xFF171D25),
        divider = Color(0xFF2C3744),
        textPrimary = Color(0xFFECEEF1),
        textSecondary = Color(0xFFCBD3DC),
        textMuted = Color(0xFF8A99AB),
        accent = Color(0xFF7FA3CC),
        accentSecondary = Color(0xFF9DB4C2),
        isDark = true,
    ),
)

// --- Clay: terracota quente, terroso ---
private val ClayScheme = PaletteScheme(
    light = DeskHubColors(
        background = Color(0xFFF2EAE3),
        surface = Color(0xFFE4D7CB),
        surfaceMuted = Color(0xFFECE3DA),
        divider = Color(0xFFE4D7CB),
        textPrimary = Color(0xFF3A2E28),
        textSecondary = Color(0xFF4E3F37),
        textMuted = Color(0xFF8A7465),
        accent = Color(0xFFB5724E),
        accentSecondary = Color(0xFFA68A6D),
        isDark = false,
    ),
    dark = DeskHubColors(
        background = Color(0xFF2A221E),
        surface = Color(0xFF3B302A),
        surfaceMuted = Color(0xFF1F1916),
        divider = Color(0xFF3B302A),
        textPrimary = Color(0xFFF2EAE3),
        textSecondary = Color(0xFFDCCFC3),
        textMuted = Color(0xFFA68A78),
        accent = Color(0xFFC98862),
        accentSecondary = Color(0xFFBFA184),
        isDark = true,
    ),
)

// --- Mono: grafite neutro, sem croma ---
private val MonoScheme = PaletteScheme(
    light = DeskHubColors(
        background = Color(0xFFEDEDED),
        surface = Color(0xFFDADADA),
        surfaceMuted = Color(0xFFE4E4E4),
        divider = Color(0xFFDADADA),
        textPrimary = Color(0xFF1F1F1F),
        textSecondary = Color(0xFF3A3A3A),
        textMuted = Color(0xFF757575),
        accent = Color(0xFF5A5A5A),
        accentSecondary = Color(0xFF8A8A8A),
        isDark = false,
    ),
    dark = DeskHubColors(
        background = Color(0xFF1A1A1A),
        surface = Color(0xFF2A2A2A),
        surfaceMuted = Color(0xFF121212),
        divider = Color(0xFF2A2A2A),
        textPrimary = Color(0xFFEDEDED),
        textSecondary = Color(0xFFCFCFCF),
        textMuted = Color(0xFF8A8A8A),
        accent = Color(0xFFB0B0B0),
        accentSecondary = Color(0xFF7E7E7E),
        isDark = true,
    ),
)
