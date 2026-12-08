package com.deskhub.app.core.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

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
    OCEAN("Ocean"),
    ROYAL("Royal"),
    LAVENDER("Lavender"),
    CHERRY("Cherry"),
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

/**
 * Variante pastel/crepuscular do esquema claro: mistura os quatro tokens de
 * fundo com um ambar de fim de tarde, tirando o branco liso que cansa a vista.
 * Textos e accent ficam intactos, preservando a identidade da paleta e o
 * contraste. [amount] controla a intensidade do ambar, que varia por fase do
 * dia (ver [ThemePhase]): forte nas pontas, sutil no pico.
 */
internal fun DeskHubColors.toSoftLight(amount: Float = 0.30f): DeskHubColors {
    val dusk = Color(0xFFE7C79C) // ambar quente, tom de crepusculo
    return copy(
        background = lerp(background, dusk, amount),
        surface = lerp(surface, dusk, amount),
        surfaceMuted = lerp(surfaceMuted, dusk, amount),
        divider = lerp(divider, dusk, amount),
    )
}

/** Par claro/escuro de cada paleta. */
internal fun ColorPalette.scheme(): PaletteScheme = when (this) {
    ColorPalette.SAGE -> PaletteScheme(LightDeskHubColors, DarkDeskHubColors)
    ColorPalette.SLATE -> SlateScheme
    ColorPalette.OCEAN -> OceanScheme
    ColorPalette.ROYAL -> RoyalScheme
    ColorPalette.LAVENDER -> LavenderScheme
    ColorPalette.CHERRY -> CherryScheme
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

// --- Ocean: teal/turquesa, agua ---
private val OceanScheme = PaletteScheme(
    light = DeskHubColors(
        background = Color(0xFFE6F0F0),
        surface = Color(0xFFCDE0E0),
        surfaceMuted = Color(0xFFDCEAEA),
        divider = Color(0xFFCDE0E0),
        textPrimary = Color(0xFF1E3838),
        textSecondary = Color(0xFF2F4D4D),
        textMuted = Color(0xFF5E8484),
        accent = Color(0xFF2E8B8B),
        accentSecondary = Color(0xFF6FAAAA),
        isDark = false,
    ),
    dark = DeskHubColors(
        background = Color(0xFF16292A),
        surface = Color(0xFF22393A),
        surfaceMuted = Color(0xFF0F1E1F),
        divider = Color(0xFF22393A),
        textPrimary = Color(0xFFE6F0F0),
        textSecondary = Color(0xFFC6DCDC),
        textMuted = Color(0xFF7FA6A6),
        accent = Color(0xFF4FB0AF),
        accentSecondary = Color(0xFF86C0BF),
        isDark = true,
    ),
)

// --- Royal: azul royal vibrante, saturado ---
private val RoyalScheme = PaletteScheme(
    light = DeskHubColors(
        background = Color(0xFFEAEDF6),
        surface = Color(0xFFD2D9EC),
        surfaceMuted = Color(0xFFE0E5F2),
        divider = Color(0xFFD2D9EC),
        textPrimary = Color(0xFF232A44),
        textSecondary = Color(0xFF333C5C),
        textMuted = Color(0xFF656F94),
        accent = Color(0xFF3A4F9E),
        accentSecondary = Color(0xFF7382BD),
        isDark = false,
    ),
    dark = DeskHubColors(
        background = Color(0xFF1A1F33),
        surface = Color(0xFF272E47),
        surfaceMuted = Color(0xFF121624),
        divider = Color(0xFF272E47),
        textPrimary = Color(0xFFEAEDF6),
        textSecondary = Color(0xFFCBD3E6),
        textMuted = Color(0xFF808CB4),
        accent = Color(0xFF6479D6),
        accentSecondary = Color(0xFF9AA6D4),
        isDark = true,
    ),
)

// --- Lavender: roxo suave ---
private val LavenderScheme = PaletteScheme(
    light = DeskHubColors(
        background = Color(0xFFEFECF4),
        surface = Color(0xFFDED7E8),
        surfaceMuted = Color(0xFFE7E2EF),
        divider = Color(0xFFDED7E8),
        textPrimary = Color(0xFF2F2838),
        textSecondary = Color(0xFF433A52),
        textMuted = Color(0xFF7A6E8C),
        accent = Color(0xFF8268A6),
        accentSecondary = Color(0xFF9B8BB5),
        isDark = false,
    ),
    dark = DeskHubColors(
        background = Color(0xFF231E2B),
        surface = Color(0xFF332B3E),
        surfaceMuted = Color(0xFF191520),
        divider = Color(0xFF332B3E),
        textPrimary = Color(0xFFEFECF4),
        textSecondary = Color(0xFFD6CEE2),
        textMuted = Color(0xFF9A8CAE),
        accent = Color(0xFFA98FCC),
        accentSecondary = Color(0xFFB7A9CE),
        isDark = true,
    ),
)

// --- Cherry: vermelho/rosa quente, vinho ---
private val CherryScheme = PaletteScheme(
    light = DeskHubColors(
        background = Color(0xFFF5EAEC),
        surface = Color(0xFFE8D4D8),
        surfaceMuted = Color(0xFFEFE2E4),
        divider = Color(0xFFE8D4D8),
        textPrimary = Color(0xFF3A262A),
        textSecondary = Color(0xFF513840),
        textMuted = Color(0xFF8C6670),
        accent = Color(0xFFB14759),
        accentSecondary = Color(0xFFC08088),
        isDark = false,
    ),
    dark = DeskHubColors(
        background = Color(0xFF2A1D20),
        surface = Color(0xFF3B2A2E),
        surfaceMuted = Color(0xFF1F1416),
        divider = Color(0xFF3B2A2E),
        textPrimary = Color(0xFFF5EAEC),
        textSecondary = Color(0xFFE2CED3),
        textMuted = Color(0xFFB07E88),
        accent = Color(0xFFCC6274),
        accentSecondary = Color(0xFFC2919A),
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
