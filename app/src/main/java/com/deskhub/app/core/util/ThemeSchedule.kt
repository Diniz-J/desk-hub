package com.deskhub.app.core.util

import com.deskhub.app.core.datastore.ThemeMode
import com.deskhub.app.core.design.ThemePhase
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
    ): ThemePhase {
        val phase = phaseAt(now, dawnStartHour, dayStartHour, duskStartHour, nightStartHour)
        return when (mode) {
            ThemeMode.AUTO -> phase
            ThemeMode.DARK -> ThemePhase.NIGHT
            ThemeMode.LIGHT -> if (phase == ThemePhase.NIGHT) ThemePhase.DUSK else phase
        }
    }
}
