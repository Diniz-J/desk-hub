package com.deskhub.app.domain.weather

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherMapperTest {

    @Test
    fun `mapeia codigos WMO conhecidos para condicoes`() {
        assertEquals(WeatherCondition.CLEAR, WeatherMapper.conditionFor(0))
        assertEquals(WeatherCondition.MAINLY_CLEAR, WeatherMapper.conditionFor(1))
        assertEquals(WeatherCondition.PARTLY_CLOUDY, WeatherMapper.conditionFor(2))
        assertEquals(WeatherCondition.OVERCAST, WeatherMapper.conditionFor(3))
        assertEquals(WeatherCondition.FOG, WeatherMapper.conditionFor(45))
        assertEquals(WeatherCondition.FOG, WeatherMapper.conditionFor(48))
        assertEquals(WeatherCondition.DRIZZLE, WeatherMapper.conditionFor(53))
        assertEquals(WeatherCondition.FREEZING_DRIZZLE, WeatherMapper.conditionFor(57))
        assertEquals(WeatherCondition.RAIN, WeatherMapper.conditionFor(63))
        assertEquals(WeatherCondition.FREEZING_RAIN, WeatherMapper.conditionFor(66))
        assertEquals(WeatherCondition.SNOW, WeatherMapper.conditionFor(75))
        assertEquals(WeatherCondition.RAIN_SHOWERS, WeatherMapper.conditionFor(81))
        assertEquals(WeatherCondition.SNOW_SHOWERS, WeatherMapper.conditionFor(86))
        assertEquals(WeatherCondition.THUNDERSTORM, WeatherMapper.conditionFor(95))
        assertEquals(WeatherCondition.THUNDERSTORM_HAIL, WeatherMapper.conditionFor(99))
    }

    @Test
    fun `codigos desconhecidos caem no fallback UNKNOWN`() {
        assertEquals(WeatherCondition.UNKNOWN, WeatherMapper.conditionFor(-1))
        assertEquals(WeatherCondition.UNKNOWN, WeatherMapper.conditionFor(42))
        assertEquals(WeatherCondition.UNKNOWN, WeatherMapper.conditionFor(123))
    }

    @Test
    fun `garoa sem chuva medida vira parcialmente nublado no clima atual`() {
        // Codigos de garoa (51, 53, 55) com chuva irrisoria (< 0.5mm): dia seco.
        assertEquals(WeatherCondition.PARTLY_CLOUDY, WeatherMapper.currentConditionFor(51, 0.0))
        assertEquals(WeatherCondition.PARTLY_CLOUDY, WeatherMapper.currentConditionFor(51, 0.1))
        // Caso real: ceu de sol reportado como garoa densa (55) com ~0.3mm.
        assertEquals(WeatherCondition.PARTLY_CLOUDY, WeatherMapper.currentConditionFor(55, 0.28))
        assertEquals(WeatherCondition.PARTLY_CLOUDY, WeatherMapper.currentConditionFor(53, 0.49))
    }

    @Test
    fun `garoa com chuva real continua garoa`() {
        // No limiar (0.5mm) e acima, a garoa e mantida.
        assertEquals(WeatherCondition.DRIZZLE, WeatherMapper.currentConditionFor(51, 0.5))
        assertEquals(WeatherCondition.DRIZZLE, WeatherMapper.currentConditionFor(53, 0.8))
    }

    @Test
    fun `chuva e demais condicoes nunca sao rebaixadas pela precipitacao`() {
        // Chuva de verdade (63) com 0 mm medido ainda e chuva, nao e amaciada.
        assertEquals(WeatherCondition.RAIN, WeatherMapper.currentConditionFor(63, 0.0))
        assertEquals(WeatherCondition.RAIN_SHOWERS, WeatherMapper.currentConditionFor(80, 0.0))
        assertEquals(WeatherCondition.CLEAR, WeatherMapper.currentConditionFor(0, 0.0))
        assertEquals(WeatherCondition.THUNDERSTORM, WeatherMapper.currentConditionFor(95, 0.0))
    }
}
