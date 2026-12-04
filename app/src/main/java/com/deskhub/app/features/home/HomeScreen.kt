package com.deskhub.app.features.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.weather.WeatherCondition
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    serviceLocator: ServiceLocator,
    modifier: Modifier = Modifier,
    active: Boolean = true,
) {
    val vm: HomeViewModel = viewModel(
        factory = HomeViewModel.Factory(
            eventRepository = serviceLocator.eventRepository,
            taskRepository = serviceLocator.taskRepository,
            weatherRepository = serviceLocator.weatherRepository,
        ),
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    // A animacao do clima so corre quando a Home e a pagina ativa.
    HomeContent(state = state, modifier = modifier, weatherAnimating = active)
}

@Composable
fun HomeContent(
    state: HomeUiState,
    modifier: Modifier = Modifier,
    weatherAnimating: Boolean = true,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    val timeText = state.now.format(DateTimeFormatter.ofPattern("HH:mm"))
    val secondsText = state.now.format(DateTimeFormatter.ofPattern("ss"))
    val weekday = state.now.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
        .replaceFirstChar { it.titlecase(Locale.getDefault()) }
    val dateText = state.now.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault()))

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
        horizontalAlignment = Alignment.Start,
    ) {
        Spacer(Modifier.weight(1f))

        // Relogio/data a esquerda; bloco de clima equilibrando a direita.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(text = timeText, style = typography.clock, color = colors.textPrimary)
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = secondsText,
                        style = typography.date.copy(fontSize = 32.sp),
                        color = colors.textMuted,
                        modifier = Modifier.padding(bottom = 38.dp),
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = weekday,
                        style = typography.headline.copy(fontSize = 40.sp),
                        color = colors.accent,
                    )
                    Spacer(Modifier.width(spacing.md))
                    Text(
                        text = dateText,
                        style = typography.date.copy(fontSize = 32.sp),
                        color = colors.textSecondary,
                    )
                }
            }

            WeatherHighlight(state = state.weather, animating = weatherAnimating)
        }

        Spacer(Modifier.weight(1f))

        AmbientRow(state = state)

        Spacer(Modifier.height(spacing.lg))
    }
}

@Composable
private fun WeatherHighlight(
    state: WeatherTileState,
    animating: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    when (state) {
        is WeatherTileState.Available -> {
            val current = state.weather.current
            Column(horizontalAlignment = Alignment.End, modifier = modifier) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedWeatherIcon(
                        resId = weatherLottieRes(current.condition, current.isDay),
                        size = 120.dp,
                        playing = animating,
                    )
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = "${current.temperature.roundToInt()}°",
                        style = typography.clock.copy(fontSize = 72.sp),
                        color = colors.textPrimary,
                    )
                }
                Text(
                    text = state.weather.location.name,
                    style = typography.date.copy(fontSize = 24.sp),
                    color = colors.textSecondary,
                )
                Text(
                    text = "${current.condition.label()} · feels ${current.apparentTemperature.roundToInt()}°",
                    style = typography.body.copy(fontSize = 18.sp),
                    color = colors.textMuted,
                )
            }
        }
        WeatherTileState.NoLocation -> WeatherHint(Icons.Outlined.Place, "Set a city", modifier)
        WeatherTileState.Unavailable -> WeatherHint(Icons.Outlined.CloudOff, "Weather unavailable", modifier)
        WeatherTileState.Loading -> WeatherHint(Icons.Outlined.Cloud, "Loading weather", modifier)
    }
}

@Composable
private fun WeatherHint(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Column(horizontalAlignment = Alignment.End, modifier = modifier) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = text,
            style = typography.body.copy(fontSize = 18.sp),
            color = colors.textMuted,
        )
    }
}

@Composable
private fun AmbientRow(state: HomeUiState) {
    val spacing = DeskHubTheme.spacing
    Row(
        horizontalArrangement = Arrangement.spacedBy(spacing.xl),
        verticalAlignment = Alignment.Top,
        modifier = Modifier.padding(top = spacing.md),
    ) {
        AmbientTile(
            icon = Icons.Outlined.MusicNote,
            title = "Music",
            body = "Nothing playing",
            muted = true,
        )
        AmbientTile(
            icon = Icons.Outlined.Event,
            title = "Next up",
            body = state.nextEvent?.let(::formatEventPreview) ?: "No upcoming events",
            muted = state.nextEvent == null,
        )
        AmbientTile(
            icon = Icons.Outlined.TaskAlt,
            title = "Pending",
            body = when (state.pendingTaskCount) {
                0 -> "Nothing pending"
                1 -> "1 task"
                else -> "${state.pendingTaskCount} tasks"
            },
            muted = state.pendingTaskCount == 0,
        )
    }
}

@Composable
private fun AmbientTile(
    icon: ImageVector,
    title: String,
    body: String,
    muted: Boolean,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Column(modifier = Modifier.padding(end = spacing.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (muted) colors.textMuted else colors.accent,
                modifier = Modifier.height(20.dp),
            )
            Spacer(Modifier.width(spacing.xs))
            Text(
                text = title.uppercase(Locale.getDefault()),
                style = typography.label.copy(fontSize = 15.sp),
                color = colors.textMuted,
            )
        }
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = body,
            style = typography.body.copy(fontSize = 20.sp),
            color = if (muted) colors.textSecondary else colors.textPrimary,
        )
    }
}

// Rotulo curto (em ingles, como o restante da Home) para a condicao de clima.
private fun WeatherCondition.label(): String = when (this) {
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

private fun formatEventPreview(event: CalendarEvent): String {
    val formatter = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.getDefault())
    val start = event.startAt.atZone(ZoneId.systemDefault()).format(formatter)
    return "${event.title} · $start"
}
