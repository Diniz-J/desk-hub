package com.deskhub.app.features.voice

import com.deskhub.app.features.voice.llm.normalizeTranscript

/**
 * Interpreta uma resposta falada de confirmacao ("sim"/"nao") para as acoes
 * destrutivas. Reaproveita a normalizacao do cache (lower, sem acento), entao
 * "Nao", "nao" e "NÃO" caem no mesmo lugar.
 *
 * Devolve true (confirmou), false (negou) ou null quando a fala nao e um sim/nao
 * claro — ou e ambigua (ex. "pode cancelar", com termo dos dois lados) — caso em
 * que o chamador deixa o dialog visual (toque) decidir.
 */
internal fun parseYesNo(raw: String): Boolean? {
    val tokens = normalizeTranscript(raw).split(" ").filter { it.isNotBlank() }.toSet()
    val saysYes = tokens.any { it in YES_WORDS }
    val saysNo = tokens.any { it in NO_WORDS }
    return when {
        saysYes && !saysNo -> true
        saysNo && !saysYes -> false
        else -> null
    }
}

private val YES_WORDS = setOf(
    "sim", "isso", "pode", "confirma", "confirmar", "confirmo", "claro", "certeza",
    "aham", "uhum", "ok", "okay", "beleza", "certo", "exato", "afirmativo", "positivo",
    "quero", "manda", "vai",
)

private val NO_WORDS = setOf(
    "nao", "cancela", "cancelar", "cancele", "negativo", "deixa", "esquece", "para",
    "pare", "espera",
)
