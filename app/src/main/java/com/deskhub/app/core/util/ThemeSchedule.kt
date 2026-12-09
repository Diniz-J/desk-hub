package com.deskhub.app.core.util

import com.deskhub.app.core.datastore.ThemeMode
import com.deskhub.app.core.design.ThemePhase
import java.time.Duration
import java.time.LocalTime

/**
 * Centraliza a regra de qual [ThemePhase] vale para um horario, para telas e
 * ViewModels nao duplicarem a logica. O dia e dividido em quatro fases por
 * quatro horarios configuraveis (amanhecer, dia, tarde, noite); deixa espaco
 * para, mais adiante, derivar esses horarios do nascer/por do sol da localizacao
 * sem mexer na camada de UI.
 */
object ThemeSchedule {
    const val DEFAULT_DAWN_START_HOUR = 6
    const val DEFAULT_DAY_START_HOUR = 10
    const val DEFAULT_DUSK_START_HOUR = 14
    const val DEFAULT_NIGHT_START_HOUR = 18

    /**
     * Fase do dia em [now], dados os horarios de inicio de cada fase. Espera a
     * ordem crescente dawn < day < dusk < night (garantida pela UI). Para uma
     * configuracao degenerada, cai em [ThemePhase.DAY] como padrao seguro.
     */
    fun phaseAt(
        now: LocalTime = LocalTime.now(),
        dawnStartHour: Int = DEFAULT_DAWN_START_HOUR,
        dayStartHour: Int = DEFAULT_DAY_START_HOUR,
        duskStartHour: Int = DEFAULT_DUSK_START_HOUR,
        nightStartHour: Int = DEFAULT_NIGHT_START_HOUR,
    ): ThemePhase {
        val ascending = dawnStartHour < dayStartHour &&
            dayStartHour < duskStartHour &&
            duskStartHour < nightStartHour
        if (!ascending) return ThemePhase.DAY

        val hour = now.hour
        return when {
            hour >= nightStartHour || hour < dawnStartHour -> ThemePhase.NIGHT
            hour < dayStartHour -> ThemePhase.DAWN
            hour < duskStartHour -> ThemePhase.DAY
            else -> ThemePhase.DUSK
        }
    }

    /**
     * Aplica o modo escolhido pelo usuario sobre a fase do relogio:
     * - [ThemeMode.AUTO] segue a fase como esta.
     * - [ThemeMode.DARK] forca [ThemePhase.NIGHT].
     * - [ThemeMode.LIGHT] nunca escurece: a noite vira [ThemePhase.DUSK], o tom
     *   claro mais quente, mantendo o aconchego sem ir para o escuro.
     */
    fun resolve(
        mode: ThemeMode,
        now: LocalTime = LocalTime.now(),
        dawnStartHour: Int = DEFAULT_DAWN_START_HOUR,
        dayStartHour: Int = DEFAULT_DAY_START_HOUR,
        duskStartHour: Int = DEFAULT_DUSK_START_HOUR,
        nightStartHour: Int = DEFAULT_NIGHT_START_HOUR,
    ): ThemePhase = applyMode(mode, phaseAt(now, dawnStartHour, dayStartHour, duskStartHour, nightStartHour))

    /**
     * Fase do dia derivada do nascer/por do sol REAIS da localizacao. DAWN e
     * DUSK ocupam os primeiros/ultimos [TWILIGHT_PERCENT]% do periodo de luz, o
     * DAY fica no miolo e a NIGHT vai do por do sol ao proximo nascer. Assim o
     * tema acompanha as estacoes sozinho (dias curtos no inverno, longos no
     * verao) sem o usuario ajustar hora. Para uma entrada degenerada (sol nao
     * crescente, ex.: regiao polar ou dado ruim) cai em [ThemePhase.DAY].
     */
    fun phaseFromSun(now: LocalTime, sunrise: LocalTime, sunset: LocalTime): ThemePhase {
        if (!sunrise.isBefore(sunset)) return ThemePhase.DAY
        if (now.isBefore(sunrise) || !now.isBefore(sunset)) return ThemePhase.NIGHT
        val twilight = Duration.between(sunrise, sunset).multipliedBy(TWILIGHT_PERCENT).dividedBy(100)
        val dawnEnd = sunrise.plus(twilight)
        val duskStart = sunset.minus(twilight)
        return when {
            now.isBefore(dawnEnd) -> ThemePhase.DAWN
            now.isBefore(duskStart) -> ThemePhase.DAY
            else -> ThemePhase.DUSK
        }
    }

    /** Como [resolve], mas partindo da fase derivada do sol ([phaseFromSun]). */
    fun resolveFromSun(
        mode: ThemeMode,
        now: LocalTime,
        sunrise: LocalTime,
        sunset: LocalTime,
    ): ThemePhase = applyMode(mode, phaseFromSun(now, sunrise, sunset))

    // Aplica o modo escolhido sobre uma fase ja calculada (pelo relogio ou pelo
    // sol): AUTO segue a fase, DARK forca a noite, LIGHT nunca escurece.
    private fun applyMode(mode: ThemeMode, phase: ThemePhase): ThemePhase = when (mode) {
        ThemeMode.AUTO -> phase
        ThemeMode.DARK -> ThemePhase.NIGHT
        ThemeMode.LIGHT -> if (phase == ThemePhase.NIGHT) ThemePhase.DUSK else phase
    }

    // Fracao do periodo de luz que cada crepusculo (DAWN/DUSK) ocupa.
    private const val TWILIGHT_PERCENT = 20L
}
