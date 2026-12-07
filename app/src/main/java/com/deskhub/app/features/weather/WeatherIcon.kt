package com.deskhub.app.features.weather

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.deskhub.app.R
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.domain.weather.WeatherCondition

/**
 * Resolve a condicao (considerando dia/noite) para o VectorDrawable line-style
 * em res/drawable. Icones monocromaticos: herdam a cor do tema via tint, entao
 * acompanham as paletas e o modo dia/noite sem arte extra. Variacao dia/noite
 * so nas condicoes de ceu; precipitacao usa icone neutro. Fallback para cloud
 * em UNKNOWN e condicoes sem arte dedicada.
 */
@DrawableRes
fun weatherIconRes(condition: WeatherCondition, isDay: Boolean): Int = when (condition) {
    WeatherCondition.CLEAR -> if (isDay) R.drawable.ic_weather_sun else R.drawable.ic_weather_moon
    WeatherCondition.MAINLY_CLEAR -> if (isDay) R.drawable.ic_weather_cloud_sun else R.drawable.ic_weather_cloud_moon
    WeatherCondition.PARTLY_CLOUDY -> if (isDay) R.drawable.ic_weather_cloud_sun else R.drawable.ic_weather_cloud_moon
    WeatherCondition.OVERCAST -> R.drawable.ic_weather_cloud
    WeatherCondition.FOG -> R.drawable.ic_weather_fog
    WeatherCondition.DRIZZLE -> R.drawable.ic_weather_drizzle
    WeatherCondition.FREEZING_DRIZZLE -> R.drawable.ic_weather_snow
    WeatherCondition.RAIN -> R.drawable.ic_weather_rain
    WeatherCondition.FREEZING_RAIN -> R.drawable.ic_weather_snow
    WeatherCondition.SNOW -> R.drawable.ic_weather_snow
    WeatherCondition.RAIN_SHOWERS -> if (isDay) R.drawable.ic_weather_sun_rain else R.drawable.ic_weather_moon_rain
    WeatherCondition.SNOW_SHOWERS -> R.drawable.ic_weather_snow
    WeatherCondition.THUNDERSTORM -> R.drawable.ic_weather_thunder
    WeatherCondition.THUNDERSTORM_HAIL -> R.drawable.ic_weather_thunder
    WeatherCondition.UNKNOWN -> R.drawable.ic_weather_cloud
}

/** Rotulo curto (em ingles, como o restante da UI) para a condicao. */
fun WeatherCondition.displayLabel(): String = when (this) {
    WeatherCondition.CLEAR -> "Clear"
    WeatherCondition.MAINLY_CLEAR -> "Mostly clear"
    WeatherCondition.PARTLY_CLOUDY -> "Partly cloudy"
    WeatherCondition.OVERCAST -> "Overcast"
    WeatherCondition.FOG -> "Fog"
    WeatherCondition.DRIZZLE -> "Drizzle"
    WeatherCondition.FREEZING_DRIZZLE -> "Freezing drizzle"
    WeatherCondition.RAIN -> "Rain"
    WeatherCondition.FREEZING_RAIN -> "Freezing rain"
    WeatherCondition.SNOW -> "Snow"
    WeatherCondition.RAIN_SHOWERS -> "Rain showers"
    WeatherCondition.SNOW_SHOWERS -> "Snow showers"
    WeatherCondition.THUNDERSTORM -> "Thunderstorm"
    WeatherCondition.THUNDERSTORM_HAIL -> "Thunderstorm, hail"
    WeatherCondition.UNKNOWN -> "—"
}

/**
 * Icone de clima line-style, estatico e leve. Monocromatico: por padrao usa
 * [DeskHubColors.textPrimary], acompanhando a paleta e o modo ativos; o chamador
 * pode sobrescrever o [tint].
 */
@Composable
fun WeatherIcon(
    @DrawableRes resId: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    tint: Color = DeskHubTheme.colors.textPrimary,
) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size),
    )
}
