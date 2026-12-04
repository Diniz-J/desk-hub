package com.deskhub.app.domain.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cobertura completa da tabela WMO do Open-Meteo. O [WeatherMapperTest] exercita
 * 15 dos 28 códigos documentados; aqui cada código tem expectativa explícita,
 * nos dois sentidos (código -> condição e condição -> ao menos um código).
 *
 * Tabela de referência (documentação do Open-Meteo /v1/forecast, weather_code):
 * 0 céu limpo · 1 predominantemente limpo · 2 parcialmente nublado · 3 encoberto ·
 * 45/48 nevoeiro · 51/53/55 chuvisco · 56/57 chuvisco congelante ·
 * 61/63/65 chuva · 66/67 chuva congelante · 71/73/75 neve · 77 grãos de neve ·
 * 80/81/82 pancadas de chuva · 85/86 pancadas de neve · 95 trovoada ·
 * 96/99 trovoada com granizo.
 */
class WeatherMapperCoverageTest {

    private val wmoTable: Map<Int, WeatherCondition> = mapOf(
        0 to WeatherCondition.CLEAR,
        1 to WeatherCondition.MAINLY_CLEAR,
        2 to WeatherCondition.PARTLY_CLOUDY,
        3 to WeatherCondition.OVERCAST,
        45 to WeatherCondition.FOG,
        48 to WeatherCondition.FOG,
        51 to WeatherCondition.DRIZZLE,
        53 to WeatherCondition.DRIZZLE,
        55 to WeatherCondition.DRIZZLE,
        56 to WeatherCondition.FREEZING_DRIZZLE,
        57 to WeatherCondition.FREEZING_DRIZZLE,
        61 to WeatherCondition.RAIN,
        63 to WeatherCondition.RAIN,
        65 to WeatherCondition.RAIN,
        66 to WeatherCondition.FREEZING_RAIN,
        67 to WeatherCondition.FREEZING_RAIN,
        71 to WeatherCondition.SNOW,
        73 to WeatherCondition.SNOW,
        75 to WeatherCondition.SNOW,
        77 to WeatherCondition.SNOW,
        80 to WeatherCondition.RAIN_SHOWERS,
        81 to WeatherCondition.RAIN_SHOWERS,
        82 to WeatherCondition.RAIN_SHOWERS,
        85 to WeatherCondition.SNOW_SHOWERS,
        86 to WeatherCondition.SNOW_SHOWERS,
        95 to WeatherCondition.THUNDERSTORM,
        96 to WeatherCondition.THUNDERSTORM_HAIL,
        99 to WeatherCondition.THUNDERSTORM_HAIL,
    )

    @Test
    fun `cada codigo WMO documentado mapeia para a condicao correta`() {
        wmoTable.forEach { (code, expected) ->
            assertEquals("codigo WMO $code", expected, WeatherMapper.conditionFor(code))
        }
    }

    @Test
    fun `nenhum codigo documentado cai em UNKNOWN`() {
        val fallenThrough = wmoTable.keys.filter {
            WeatherMapper.conditionFor(it) == WeatherCondition.UNKNOWN
        }
        assertTrue("codigos documentados sem mapeamento: $fallenThrough", fallenThrough.isEmpty())
    }

    @Test
    fun `toda condicao exceto UNKNOWN e alcancavel por algum codigo documentado`() {
        val reachable = wmoTable.values.toSet()
        val unreachable = WeatherCondition.entries.filter {
            it != WeatherCondition.UNKNOWN && it !in reachable
        }
        assertTrue("condicoes que nenhum codigo produz: $unreachable", unreachable.isEmpty())
    }

    @Test
    fun `codigos fora da tabela caem em UNKNOWN`() {
        listOf(-1, 4, 5, 20, 42, 44, 46, 50, 52, 68, 70, 76, 78, 79, 83, 84, 87, 94, 97, 98, 100)
            .forEach {
                assertEquals("codigo $it deveria ser UNKNOWN", WeatherCondition.UNKNOWN, WeatherMapper.conditionFor(it))
            }
    }

    @Test
    fun `valores extremos nao estouram o mapeamento`() {
        assertEquals(WeatherCondition.UNKNOWN, WeatherMapper.conditionFor(Int.MIN_VALUE))
        assertEquals(WeatherCondition.UNKNOWN, WeatherMapper.conditionFor(Int.MAX_VALUE))
    }

    @Test
    fun `o mapeamento e estavel entre chamadas`() {
        wmoTable.keys.forEach {
            assertEquals(WeatherMapper.conditionFor(it), WeatherMapper.conditionFor(it))
        }
    }

    @Test
    fun `condicoes congelantes nao sao confundidas com as nao congelantes`() {
        assertNotEquals(WeatherMapper.conditionFor(55), WeatherMapper.conditionFor(56))
        assertNotEquals(WeatherMapper.conditionFor(65), WeatherMapper.conditionFor(66))
    }

    @Test
    fun `trovoada com granizo e distinta de trovoada simples`() {
        assertNotEquals(WeatherMapper.conditionFor(95), WeatherMapper.conditionFor(96))
        assertEquals(WeatherMapper.conditionFor(96), WeatherMapper.conditionFor(99))
    }
}
