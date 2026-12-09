package com.deskhub.app.core.util

import com.deskhub.app.core.datastore.ThemeMode
import com.deskhub.app.core.design.ThemePhase
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class ThemeScheduleTest {

    // --- phaseAt: fronteiras com os defaults 6/10/14/18 ---------------------

    @Test fun `wee hours are night`() {
        assertEquals(ThemePhase.NIGHT, ThemeSchedule.phaseAt(LocalTime.of(2, 30)))
    }

    @Test fun `dawn starts at six`() {
        assertEquals(ThemePhase.DAWN, ThemeSchedule.phaseAt(LocalTime.of(6, 0)))
        assertEquals(ThemePhase.NIGHT, ThemeSchedule.phaseAt(LocalTime.of(5, 59)))
    }

    @Test fun `day starts at ten`() {
        assertEquals(ThemePhase.DAY, ThemeSchedule.phaseAt(LocalTime.of(10, 0)))
        assertEquals(ThemePhase.DAWN, ThemeSchedule.phaseAt(LocalTime.of(9, 59)))
    }

    @Test fun `midday peak is day`() {
        assertEquals(ThemePhase.DAY, ThemeSchedule.phaseAt(LocalTime.of(12, 0)))
    }

    @Test fun `dusk starts at fourteen`() {
        assertEquals(ThemePhase.DUSK, ThemeSchedule.phaseAt(LocalTime.of(14, 0)))
        assertEquals(ThemePhase.DAY, ThemeSchedule.phaseAt(LocalTime.of(13, 59)))
    }

    @Test fun `night starts at eighteen`() {
        assertEquals(ThemePhase.NIGHT, ThemeSchedule.phaseAt(LocalTime.of(18, 0)))
        assertEquals(ThemePhase.DUSK, ThemeSchedule.phaseAt(LocalTime.of(17, 59)))
    }

    @Test fun `custom schedule honours the configured hours`() {
        val now = LocalTime.of(20, 0)
        assertEquals(
            ThemePhase.DUSK,
            ThemeSchedule.phaseAt(now, dawnStartHour = 5, dayStartHour = 9, duskStartHour = 15, nightStartHour = 21),
        )
        assertEquals(
            ThemePhase.NIGHT,
            ThemeSchedule.phaseAt(now, dawnStartHour = 5, dayStartHour = 9, duskStartHour = 15, nightStartHour = 19),
        )
    }

    @Test fun `degenerate schedule falls back to day`() {
        // Ordem nao crescente: cai em DAY como padrao seguro em vez de calcular errado.
        assertEquals(
            ThemePhase.DAY,
            ThemeSchedule.phaseAt(LocalTime.of(2, 0), dawnStartHour = 10, dayStartHour = 6, duskStartHour = 14, nightStartHour = 18),
        )
    }

    // --- resolve: modo sobre a fase -----------------------------------------

    @Test fun `auto follows the clock phase`() {
        assertEquals(ThemePhase.DAWN, ThemeSchedule.resolve(ThemeMode.AUTO, LocalTime.of(7, 0)))
        assertEquals(ThemePhase.NIGHT, ThemeSchedule.resolve(ThemeMode.AUTO, LocalTime.of(23, 0)))
    }

    @Test fun `dark forces night at any hour`() {
        assertEquals(ThemePhase.NIGHT, ThemeSchedule.resolve(ThemeMode.DARK, LocalTime.of(12, 0)))
    }

    @Test fun `light never goes dark and turns night into dusk`() {
        // De dia segue a fase do relogio...
        assertEquals(ThemePhase.DAY, ThemeSchedule.resolve(ThemeMode.LIGHT, LocalTime.of(12, 0)))
        // ...e a noite vira o tom claro mais quente (DUSK), nunca escuro.
        assertEquals(ThemePhase.DUSK, ThemeSchedule.resolve(ThemeMode.LIGHT, LocalTime.of(23, 0)))
    }

    // --- phaseFromSun: sol 06:00-18:00 (luz 12h, crepusculo 20% = 2h24) ------
    // DAWN [06:00, 08:24) | DAY [08:24, 15:36) | DUSK [15:36, 18:00) | resto NIGHT

    private val sunrise = LocalTime.of(6, 0)
    private val sunset = LocalTime.of(18, 0)

    @Test fun `before sunrise is night`() {
        assertEquals(ThemePhase.NIGHT, ThemeSchedule.phaseFromSun(LocalTime.of(5, 59), sunrise, sunset))
    }

    @Test fun `sunrise opens dawn`() {
        assertEquals(ThemePhase.DAWN, ThemeSchedule.phaseFromSun(LocalTime.of(6, 0), sunrise, sunset))
        assertEquals(ThemePhase.DAWN, ThemeSchedule.phaseFromSun(LocalTime.of(8, 23), sunrise, sunset))
    }

    @Test fun `day fills the middle of daylight`() {
        assertEquals(ThemePhase.DAY, ThemeSchedule.phaseFromSun(LocalTime.of(8, 24), sunrise, sunset))
        assertEquals(ThemePhase.DAY, ThemeSchedule.phaseFromSun(LocalTime.of(12, 0), sunrise, sunset))
        assertEquals(ThemePhase.DAY, ThemeSchedule.phaseFromSun(LocalTime.of(15, 35), sunrise, sunset))
    }

    @Test fun `dusk closes daylight up to sunset`() {
        assertEquals(ThemePhase.DUSK, ThemeSchedule.phaseFromSun(LocalTime.of(15, 36), sunrise, sunset))
        assertEquals(ThemePhase.DUSK, ThemeSchedule.phaseFromSun(LocalTime.of(17, 59), sunrise, sunset))
    }

    @Test fun `sunset opens night`() {
        assertEquals(ThemePhase.NIGHT, ThemeSchedule.phaseFromSun(LocalTime.of(18, 0), sunrise, sunset))
        assertEquals(ThemePhase.NIGHT, ThemeSchedule.phaseFromSun(LocalTime.of(23, 0), sunrise, sunset))
    }

    @Test fun `degenerate sun falls back to day`() {
        // Sol nao crescente (polar ou dado ruim): DAY como padrao seguro.
        assertEquals(
            ThemePhase.DAY,
            ThemeSchedule.phaseFromSun(LocalTime.of(2, 0), LocalTime.of(18, 0), LocalTime.of(6, 0)),
        )
    }

    @Test fun `resolveFromSun applies the mode over the sun phase`() {
        // AUTO segue o sol; DARK forca noite; LIGHT nunca escurece.
        assertEquals(ThemePhase.DAY, ThemeSchedule.resolveFromSun(ThemeMode.AUTO, LocalTime.of(12, 0), sunrise, sunset))
        assertEquals(ThemePhase.NIGHT, ThemeSchedule.resolveFromSun(ThemeMode.DARK, LocalTime.of(12, 0), sunrise, sunset))
        assertEquals(ThemePhase.DUSK, ThemeSchedule.resolveFromSun(ThemeMode.LIGHT, LocalTime.of(23, 0), sunrise, sunset))
    }
}
