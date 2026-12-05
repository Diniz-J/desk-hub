package com.deskhub.app.features.weather

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.domain.weather.DailyForecast
import com.deskhub.app.domain.weather.HourlyForecast
import com.deskhub.app.domain.weather.Weather
import com.deskhub.app.domain.weather.localNow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun WeatherScreen(serviceLocator: ServiceLocator, modifier: Modifier = Modifier) {
    val vm: WeatherViewModel = viewModel(
        factory = WeatherViewModel.Factory(serviceLocator.weatherRepository),
    )
    val state by vm.state.collectAsStateWithLifecycle()
    WeatherContent(state = state, modifier = modifier)
}

/**
 * [now] e o relogio contra o qual a faixa "Next hours" e filtrada. Precisa estar
 * no mesmo fuso dos carimbos de `hourly`, que a API devolve na hora local da
 * cidade prevista (timezone=auto) - e nao no do aparelho. Quando nao informado,
 * sai de [localNow], que usa o offset que veio na resposta. O teste de snapshot
 * passa um valor fixo.
 */
@Composable
fun WeatherContent(
    state: WeatherScreenState,
    modifier: Modifier = Modifier,
    now: LocalDateTime? = null,
) {
    when (state) {
        is WeatherScreenState.Available ->
            WeatherDetail(state.weather, now ?: state.weather.localNow(), modifier)
        WeatherScreenState.NoLocation -> CenteredHint("Set a city in Settings", modifier)
        WeatherScreenState.Unavailable -> CenteredHint("Weather unavailable", modifier)
        WeatherScreenState.Loading -> CenteredHint("Loading weather...", modifier)
    }
}

@Composable
private fun WeatherDetail(weather: Weather, now: LocalDateTime, modifier: Modifier = Modifier) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    val hours = weather.hourly.filter { it.time.isAfter(now) }.take(HOURLY_COUNT)
    val days = weather.daily.take(DAILY_COUNT)
    val current = weather.current
    val updatedAt = weather.observedAt.atZone(ZoneId.systemDefault()).format(TIME_FORMAT)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
    ) {
        Text(weather.location.name, style = typography.headline, color = colors.textPrimary)
        Text("Updated $updatedAt", style = typography.bodySmall, color = colors.textMuted)

        Spacer(Modifier.height(spacing.lg))

        Row(verticalAlignment = Alignment.CenterVertically) {
            WeatherIcon(
                resId = weatherLottieRes(current.condition, current.isDay),
                size = 140.dp,
                animate = true,
            )
            Spacer(Modifier.width(spacing.md))
            Column {
                Text(
                    text = "${current.temperature.roundToInt()}°",
                    style = typography.clock.copy(fontSize = 88.sp),
                    color = colors.textPrimary,
                )
                Text(
                    text = "${current.condition.displayLabel()} · feels " +
                        "${current.apparentTemperature.roundToInt()}° · ${current.humidity}%",
                    style = typography.body,
                    color = colors.textSecondary,
                )
            }
        }

        Spacer(Modifier.height(spacing.xl))

        if (hours.isNotEmpty()) {
            SectionLabel("Next hours")
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                hours.forEach { HourCell(it) }
            }
            Spacer(Modifier.height(spacing.xl))
        }

        if (days.isNotEmpty()) {
            // A API devolve hoje como primeiro dia, entao o rotulo nao pode ser
            // "Next days" - a primeira linha e o dia corrente.
            SectionLabel("Forecast")
            days.forEach { DayRow(it, today = now.toLocalDate()) }
        }
    }
}

@Composable
private fun HourCell(item: HourlyForecast) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    // A condicao so existia no Lottie, que nao carrega descricao: um leitor de
    // tela anunciava "15h, 23 graus" sem dizer o tempo. Agrupa a celula em um
    // unico no com a frase inteira.
    val description = buildString {
        append(item.time.format(HOUR_FORMAT))
        append(", ")
        append(item.condition.displayLabel())
        append(", ")
        append("${item.temperature.roundToInt()}°")
        if (item.precipitationProbability > 0) {
            append(", ${item.precipitationProbability}% precipitation")
        }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        Text(item.time.format(HOUR_FORMAT), style = typography.label, color = colors.textMuted)
        Spacer(Modifier.height(spacing.xs))
        WeatherIcon(
            resId = weatherLottieRes(item.condition, item.time.hour in DAY_START until NIGHT_START),
            size = 56.dp,
            animate = true,
        )
        Spacer(Modifier.height(spacing.xs))
        Text("${item.temperature.roundToInt()}°", style = typography.body, color = colors.textPrimary)
        if (item.precipitationProbability > 0) {
            Text("${item.precipitationProbability}%", style = typography.bodySmall, color = colors.accent)
        }
    }
}

@Composable
private fun DayRow(item: DailyForecast, today: LocalDate) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    val dayLabel = if (item.date == today) "Today" else item.date.format(DAY_FORMAT)
    val description = buildString {
        append(dayLabel)
        append(", ")
        append(item.condition.displayLabel())
        append(", ")
        append("${item.temperatureMax.roundToInt()}° high, ${item.temperatureMin.roundToInt()}° low")
        if (item.precipitationProbabilityMax > 0) {
            append(", ${item.precipitationProbabilityMax}% precipitation")
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xs)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        Text(
            text = dayLabel,
            style = typography.body,
            color = colors.textPrimary,
            modifier = Modifier.width(64.dp),
        )
        WeatherIcon(
            resId = weatherLottieRes(item.condition, isDay = true),
            size = 44.dp,
            animate = true,
        )
        if (item.precipitationProbabilityMax > 0) {
            Spacer(Modifier.width(spacing.sm))
            Text("${item.precipitationProbabilityMax}%", style = typography.bodySmall, color = colors.accent)
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = "${item.temperatureMax.roundToInt()}° / ${item.temperatureMin.roundToInt()}°",
            style = typography.body,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun SectionLabel(label: String) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Text(
        text = label.uppercase(Locale.getDefault()),
        style = typography.label,
        color = colors.textMuted,
        modifier = Modifier.padding(bottom = spacing.sm),
    )
}

@Composable
private fun CenteredHint(text: String, modifier: Modifier = Modifier) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = typography.headline, color = colors.textMuted)
    }
}

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val HOUR_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH'h'")
private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())

private const val HOURLY_COUNT = 12
private const val DAILY_COUNT = 7
private const val DAY_START = 6
private const val NIGHT_START = 18
