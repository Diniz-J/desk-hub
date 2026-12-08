package com.deskhub.app.features.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.features.weather.WeatherIcon
import com.deskhub.app.features.weather.weatherIconRes
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    serviceLocator: ServiceLocator,
    modifier: Modifier = Modifier,
) {
    val vm: HomeViewModel = viewModel(
        factory = HomeViewModel.Factory(
            eventRepository = serviceLocator.eventRepository,
            taskRepository = serviceLocator.taskRepository,
            weatherRepository = serviceLocator.weatherRepository,
            spotifyRepository = serviceLocator.spotifyRepository,
        ),
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    HomeContent(state = state, modifier = modifier)
}

@Composable
fun HomeContent(
    state: HomeUiState,
    modifier: Modifier = Modifier,
) {
    val spacing = DeskHubTheme.spacing

    val timeText = state.now.format(DateTimeFormatter.ofPattern("HH:mm"))
    val secondsText = state.now.format(DateTimeFormatter.ofPattern("ss"))
    val weekday = state.now.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
        .replaceFirstChar { it.titlecase(Locale.getDefault()) }
    val dateText = state.now.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault()))

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = spacing.screenHorizontal,
                end = spacing.screenHorizontal,
                top = spacing.screenVertical,
                bottom = spacing.md,
            ),
    ) {
        // Clima ancorado no canto superior direito.
        WeatherHighlight(
            state = state.weather,
            modifier = Modifier.align(Alignment.TopEnd),
        )

        // Relogio e data a esquerda, na altura do meio da tela.
        ClockBlock(
            timeText = timeText,
            secondsText = secondsText,
            weekday = weekday,
            dateText = dateText,
            modifier = Modifier.align(Alignment.CenterStart),
        )

        // Musica / agenda / pendencia colados na base, a esquerda.
        AmbientRow(
            state = state,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

@Composable
private fun ClockBlock(
    timeText: String,
    secondsText: String,
    weekday: String,
    dateText: String,
    modifier: Modifier = Modifier,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Column(modifier = modifier) {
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
}

@Composable
private fun WeatherHighlight(
    state: WeatherTileState,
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
                    WeatherIcon(
                        resId = weatherIconRes(current.condition, current.isDay),
                        size = 96.dp,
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
                    text = "Feels like ${current.apparentTemperature.roundToInt()}°",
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
private fun AmbientRow(state: HomeUiState, modifier: Modifier = Modifier) {
    val spacing = DeskHubTheme.spacing
    // Largura total dividida em tres: cada tile ocupa um terco e trunca o texto,
    // entao uma musica com muitos artistas nunca empurra os vizinhos nem vaza.
    Row(
        horizontalArrangement = Arrangement.spacedBy(spacing.xl),
        verticalAlignment = Alignment.Top,
        modifier = modifier.fillMaxWidth(),
    ) {
        val now = state.now
        val music = state.music
        AmbientTile(
            icon = Icons.Outlined.MusicNote,
            title = "Music",
            body = when (music) {
                is MusicTileState.Playing -> "${music.title} · ${music.artists}"
                else -> "Nothing playing"
            },
            // Tocando acende; pausado ou sem reproducao fica discreto.
            muted = music !is MusicTileState.Playing || !music.isPlaying,
            modifier = Modifier.weight(1f),
        )

        // Proximo compromisso: titulo em destaque e, abaixo, quanto falta. Fica
        // em accent quando esta a menos de uma hora - o "ta chegando" do dia.
        val event = state.nextEvent
        val eventMinutes = event?.let { Duration.between(now.toInstant(), it.startAt).toMinutes() }
        AmbientTile(
            icon = Icons.Outlined.Event,
            title = "Next up",
            body = event?.title ?: "No upcoming events",
            caption = event?.let { formatRelative(it.startAt, now, pastLabel = "Now") },
            captionAccent = eventMinutes != null && eventMinutes < IMMINENT_MINUTES,
            muted = event == null,
            modifier = Modifier.weight(1f),
        )

        // Pendencia: em vez de so a contagem, mostra a proxima tarefa. A legenda
        // traz o prazo (accent se vencida) e, se houver mais, um "+N more".
        val task = state.nextTask
        val overdue = task?.dueDate?.isBefore(now.toInstant()) == true
        val dueText = task?.dueDate?.let { formatRelative(it, now, pastLabel = "Overdue") }
        val moreText = if (state.pendingTaskCount > 1) "+${state.pendingTaskCount - 1} more" else null
        AmbientTile(
            icon = Icons.Outlined.TaskAlt,
            title = "Pending",
            body = task?.title ?: "Nothing pending",
            caption = if (task == null) null
                else listOfNotNull(dueText, moreText).joinToString(" · ").ifBlank { null },
            captionAccent = overdue,
            muted = task == null,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun AmbientTile(
    icon: ImageVector,
    title: String,
    body: String,
    muted: Boolean,
    modifier: Modifier = Modifier,
    caption: String? = null,
    captionAccent: Boolean = false,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Column(modifier = modifier) {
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = body,
            style = typography.body.copy(fontSize = 20.sp),
            color = if (muted) colors.textSecondary else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (caption != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = caption,
                style = typography.label.copy(fontSize = 14.sp),
                color = if (captionAccent) colors.accent else colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// Quanto falta (ou ha quanto passou) para um instante, curto para o modo
// ambiente. pastLabel cobre o caso ja vencido: "Overdue" numa tarefa, "Now"
// num evento ja em andamento.
private fun formatRelative(target: Instant, now: ZonedDateTime, pastLabel: String): String {
    val minutes = Duration.between(now.toInstant(), target).toMinutes()
    return when {
        minutes < 0 -> pastLabel
        minutes < 1 -> "Now"
        minutes < 60 -> "in $minutes min"
        minutes < 12 * 60 -> "in ${minutes / 60}h"
        else -> target.atZone(now.zone)
            .format(DateTimeFormatter.ofPattern("EEE HH:mm", Locale.getDefault()))
    }
}

// Janela em que o proximo evento passa a chamar atencao (accent na legenda).
private const val IMMINENT_MINUTES = 60L
