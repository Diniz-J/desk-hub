package com.deskhub.app.core.design

/**
 * Fase do dia que define a aparencia do fundo. Substitui o antigo eixo binario
 * dia/noite: durante o dia o fundo nunca vai para o branco liso, apenas varia a
 * temperatura (mais ambar nas pontas, quase neutro no pico), e so a noite troca
 * para o esquema escuro.
 *
 * [amberAmount] e o quanto o fundo claro mistura com o ambar de crepusculo (ver
 * [DeskHubColors.toSoftLight]). No pico ([DAY]) a mistura e minima para o fundo
 * continuar legivel sob luz do dia sem o branco que cansa a vista em horas
 * seguidas de uso. [NIGHT] nao usa o ambar: renderiza o esquema escuro.
 */
enum class ThemePhase(val amberAmount: Float) {
    DAWN(0.35f),
    DAY(0.12f),
    DUSK(0.35f),
    NIGHT(0f),
}

/**
 * Resolve as cores de uma paleta para a [phase] atual. [NIGHT] serve o esquema
 * escuro; as fases de dia partem do esquema claro suavizado pelo ambar da fase.
 */
internal fun PaletteScheme.colorsFor(phase: ThemePhase): DeskHubColors = when (phase) {
    ThemePhase.NIGHT -> dark
    else -> light.toSoftLight(phase.amberAmount)
}
