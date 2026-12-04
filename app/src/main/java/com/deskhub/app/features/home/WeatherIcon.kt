package com.deskhub.app.features.home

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

/**
 * Icone de clima animado (Lottie). A animacao so corre quando [playing] e true
 * (tela ativa), poupando bateria quando o dashboard esta em outra pagina. Com
 * restartOnPlay = false, voltar a tocar nao reinicia do zero; so a troca de
 * recurso (mudanca de condicao) recomeca a animacao, de modo que o refresh
 * periodico dos dados nao faz o icone "pular".
 */
@Composable
fun AnimatedWeatherIcon(
    @RawRes resId: Int,
    size: Dp,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(resId))
    val progress by animateLottieCompositionAsState(
        composition = composition,
        iterations = LottieConstants.IterateForever,
        isPlaying = playing,
        restartOnPlay = false,
    )
    LottieAnimation(
        composition = composition,
        progress = { progress },
        modifier = modifier.size(size),
    )
}
