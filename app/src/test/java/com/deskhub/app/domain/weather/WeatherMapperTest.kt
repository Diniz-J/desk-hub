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
}
