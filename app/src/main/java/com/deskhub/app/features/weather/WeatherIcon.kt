package com.deskhub.app.features.weather

import androidx.annotation.RawRes
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.deskhub.app.R
import com.deskhub.app.domain.weather.WeatherCondition

/**
 * Resolve a condicao (considerando dia/noite) para o Lottie fill do Meteocons
 * bundleado em res/raw. Independente da API: so depende do dominio. Variacoes
 * dia/noite apenas nas condicoes de ceu; precipitacao usa icone neutro.
 * Fallback para cloudy em UNKNOWN e condicoes sem arte dedicada.
 */
@RawRes
fun weatherLottieRes(condition: WeatherCondition, isDay: Boolean): Int = when (condition) {
    WeatherCondition.CLEAR -> if (isDay) R.raw.clear_day else R.raw.clear_night
    WeatherCondition.MAINLY_CLEAR -> if (isDay) R.raw.mostly_clear_day else R.raw.mostly_clear_night
    WeatherCondition.PARTLY_CLOUDY -> if (isDay) R.raw.partly_cloudy_day else R.raw.partly_cloudy_night
    WeatherCondition.OVERCAST -> if (isDay) R.raw.overcast_day else R.raw.overcast_night
    WeatherCondition.FOG -> if (isDay) R.raw.fog_day else R.raw.fog_night
    WeatherCondition.DRIZZLE -> R.raw.drizzle
    WeatherCondition.FREEZING_DRIZZLE -> R.raw.sleet
    WeatherCondition.RAIN -> R.raw.rain
    WeatherCondition.FREEZING_RAIN -> R.raw.sleet
    WeatherCondition.SNOW -> R.raw.snow
    WeatherCondition.RAIN_SHOWERS -> if (isDay) R.raw.partly_cloudy_day_rain else R.raw.partly_cloudy_night_rain
    WeatherCondition.SNOW_SHOWERS -> if (isDay) R.raw.partly_cloudy_day_snow else R.raw.partly_cloudy_night_snow
    WeatherCondition.THUNDERSTORM -> if (isDay) R.raw.thunderstorms_day else R.raw.thunderstorms_night
    WeatherCondition.THUNDERSTORM_HAIL -> if (isDay) R.raw.thunderstorms_day_hail else R.raw.thunderstorms_night_hail
    WeatherCondition.UNKNOWN -> R.raw.cloudy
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
 * Icone de clima a partir de um Lottie Meteocons. Com [animate] true a
 * animacao corre em loop (pagina de clima dedicada); com false fica no
 * primeiro frame, um icone estatico e leve (Home, que preza por um visual
 * mais clean e por nao multiplicar animacoes no dashboard).
 */
@Composable
fun WeatherIcon(
    @RawRes resId: Int,
    size: Dp,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(resId))
    val progress by animateLottieCompositionAsState(
        composition = composition,
        iterations = if (animate) LottieConstants.IterateForever else 1,
        isPlaying = animate,
        restartOnPlay = false,
    )
    LottieAnimation(
        composition = composition,
        progress = { if (animate) progress else 0f },
        modifier = modifier.size(size),
    )
}
