package com.deskhub.app.snapshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.deskhub.app.core.datastore.AssistantPreferences
import com.deskhub.app.core.datastore.ThemeMode
import com.deskhub.app.core.datastore.UserPreferences
import com.deskhub.app.core.design.ColorPalette
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.core.design.ThemePhase
import com.deskhub.app.core.design.colorsFor
import com.deskhub.app.core.design.scheme
import com.deskhub.app.domain.model.Calendar
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.Note
import com.deskhub.app.domain.model.RecurrenceFrequency
import com.deskhub.app.domain.model.Task
import com.deskhub.app.features.agenda.AgendaContent
import com.deskhub.app.features.agenda.AgendaUiState
import com.deskhub.app.features.agenda.Composing
import com.deskhub.app.features.assistant.AssistantBoard
import com.deskhub.app.features.assistant.AssistantBoardUiState
import com.deskhub.app.features.home.HomeContent
import com.deskhub.app.features.home.HomeUiState
import com.deskhub.app.features.notes.NotesContent
import com.deskhub.app.features.notes.NotesUiState
import com.deskhub.app.domain.calendar.CalendarConnection
import com.deskhub.app.features.settings.AssistantUiState
import com.deskhub.app.features.settings.CalendarUiState
import com.deskhub.app.features.settings.SettingsContent
import com.deskhub.app.features.settings.WeatherLocationUiState
import com.deskhub.app.features.weather.WeatherContent
import com.deskhub.app.features.weather.WeatherScreenState
import com.deskhub.app.domain.weather.CurrentWeather
import com.deskhub.app.domain.weather.DailyForecast
import com.deskhub.app.domain.weather.HourlyForecast
import com.deskhub.app.domain.weather.Weather
import com.deskhub.app.domain.weather.WeatherCondition
import com.deskhub.app.domain.weather.WeatherLocation
import org.junit.Rule
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Render each of the four screens in both day and night themes to PNG,
 * on a 10.2-inch tablet in landscape. No ViewModels, no Room, no clock —
 * the Content composables take the UI state they would have received at
 * a moment in time.
 */
class ScreenshotTest {

    @get:Rule
    val paparazzi: Paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_C,
        theme = "android:Theme.Material.Light.NoActionBar",
        showSystemUi = false,
    )

    // --- Home ---------------------------------------------------------------

    @Test fun homeDay() = snap(dark = false) {
        HomeContent(state = sampleHomeState())
    }

    @Test fun homeNight() = snap(dark = true) {
        HomeContent(state = sampleHomeState())
    }

    @Test fun homeDaySoft() = snap(dark = false, soft = true) {
        HomeContent(state = sampleHomeState())
    }

    // --- Agenda -------------------------------------------------------------

    @Test fun agendaDay() = snap(dark = false) {
        AgendaContent(
            state = sampleAgendaState(),
            onUpdateComposing = {},
            onSaveComposing = {},
            onCancelComposing = {},
            onStartNewEvent = {},
            onStartNewTask = {},
            onStartEditEvent = {},
            onToggleTask = {},
            onDeleteTask = {},
            onDeleteEvent = {},
            onDeleteEventSeries = {},
        )
    }

    @Test fun agendaNight() = snap(dark = true) {
        AgendaContent(
            state = sampleAgendaState(),
            onUpdateComposing = {},
            onSaveComposing = {},
            onCancelComposing = {},
            onStartNewEvent = {},
            onStartNewTask = {},
            onStartEditEvent = {},
            onToggleTask = {},
            onDeleteTask = {},
            onDeleteEvent = {},
            onDeleteEventSeries = {},
        )
    }

    @Test fun agendaRecurring() = snap(dark = false) {
        AgendaContent(
            state = sampleAgendaState().copy(
                composing = Composing.NewEvent(
                    title = "Gym",
                    startDate = LocalDate.of(2026, 12, 7), // segunda
                    startTime = LocalTime.of(7, 0),
                    endDate = LocalDate.of(2026, 12, 7),
                    endTime = LocalTime.of(8, 0),
                    frequency = RecurrenceFrequency.WEEKLY,
                    recurrenceWeekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
                    recurrenceUntil = LocalDate.of(2027, 3, 7),
                ),
            ),
            onUpdateComposing = {},
            onSaveComposing = {},
            onCancelComposing = {},
            onStartNewEvent = {},
            onStartNewTask = {},
            onStartEditEvent = {},
            onToggleTask = {},
            onDeleteTask = {},
            onDeleteEvent = {},
            onDeleteEventSeries = {},
        )
    }

    // --- Notes --------------------------------------------------------------

    @Test fun notesDay() = snap(dark = false) {
        NotesContent(
            state = sampleNotesState(),
            onStartNew = {}, onStartEdit = {},
            onTitleChange = {}, onContentChange = {},
            onSave = {}, onCancel = {}, onDelete = {},
        )
    }

    @Test fun notesNight() = snap(dark = true) {
        NotesContent(
            state = sampleNotesState(),
            onStartNew = {}, onStartEdit = {},
            onTitleChange = {}, onContentChange = {},
            onSave = {}, onCancel = {}, onDelete = {},
        )
    }

    // --- Settings -----------------------------------------------------------

    @Test fun settingsDay() = snap(dark = false) {
        SettingsContent(
            prefs = UserPreferences(themeMode = ThemeMode.AUTO),
            weatherLocation = sampleWeatherLocation(),
            calendar = CalendarUiState(
                connection = CalendarConnection.Connected(email = "diniz@example.com"),
                pendingCount = 2,
                conflicts = listOf(
                    CalendarEvent(
                        id = 7,
                        title = "Dentist",
                        startAt = Instant.parse("2026-12-04T17:30:00Z"),
                        endAt = Instant.parse("2026-12-04T18:30:00Z"),
                    ),
                ),
            ),
            onSelectTheme = {},
            onSelectPalette = {},
            onSetPhaseHour = { _, _ -> },
            onToggleKeepScreenOn = {},
            onLocationQueryChange = {},
            onSelectLocation = {},
            onConnectCalendar = {},
            onDisconnectCalendar = {},
            onSyncNow = {},
            onKeepLocal = {},
            onKeepGoogle = {},
            assistant = AssistantUiState(),
            onAssistantBaseUrlChange = {},
            onAssistantApiKeyChange = {},
            onAssistantModelChange = {},
            onApplyAssistantPreset = {},
            onSaveAssistant = {},
            onTestAssistant = {},
            onClearAssistant = {},
            onWebSearchKeyChange = {},
            onSaveWebSearch = {},
            onClearWebSearch = {},
            calendars = listOf(
                Calendar(
                    id = "primary",
                    summary = "Rodrigo",
                    accessRole = Calendar.ACCESS_OWNER,
                    selected = true,
                ),
                Calendar(
                    id = "holidays",
                    summary = "Feriados no Brasil",
                    accessRole = Calendar.ACCESS_READER,
                    selected = true,
                ),
            ),
            onToggleCalendar = { _, _ -> },
        )
    }

    @Test fun settingsNight() = snap(dark = true) {
        SettingsContent(
            prefs = UserPreferences(themeMode = ThemeMode.DARK),
            weatherLocation = sampleWeatherLocation(),
            calendar = CalendarUiState(connection = CalendarConnection.Disconnected),
            onSelectTheme = {},
            onSelectPalette = {},
            onSetPhaseHour = { _, _ -> },
            onToggleKeepScreenOn = {},
            onLocationQueryChange = {},
            onSelectLocation = {},
            onConnectCalendar = {},
            onDisconnectCalendar = {},
            onSyncNow = {},
            onKeepLocal = {},
            onKeepGoogle = {},
            assistant = AssistantUiState(),
            onAssistantBaseUrlChange = {},
            onAssistantApiKeyChange = {},
            onAssistantModelChange = {},
            onApplyAssistantPreset = {},
            onSaveAssistant = {},
            onTestAssistant = {},
            onClearAssistant = {},
            onWebSearchKeyChange = {},
            onSaveWebSearch = {},
            onClearWebSearch = {},
            calendars = emptyList(),
            onToggleCalendar = { _, _ -> },
        )
    }

    // --- Assistant board ----------------------------------------------------

    @Test fun assistantDay() = snap(dark = false) {
        AssistantBoard(ui = sampleAssistantState(), lastCommand = "o que tenho amanha", lastResponse = "Amanha voce tem dentista as 15h.")
    }

    @Test fun assistantNight() = snap(dark = true) {
        AssistantBoard(ui = sampleAssistantState(), lastCommand = "o que tenho amanha", lastResponse = "Amanha voce tem dentista as 15h.")
    }

    @Test fun assistantPreparing() = snap(dark = false) {
        AssistantBoard(
            ui = sampleAssistantState().copy(
                prefs = sampleAssistantState().prefs.copy(wakeWordEnabled = true),
            ),
            wakeStatus = com.deskhub.app.features.voice.wakeword.WakeWordStatus.PREPARING,
        )
    }

    private fun sampleAssistantState() = AssistantBoardUiState(
        prefs = AssistantPreferences(
            tapToTalkEnabled = true,
            userName = "Diniz",
            assistantName = "Jarvis",
            wakeWord = "ei jarvis",
            wakeWordEnabled = false,
        ),
        configured = true,
    )

    private fun sampleWeatherLocation() = WeatherLocationUiState(
        selected = WeatherLocation(
            name = "Sao Paulo",
            admin1 = "Sao Paulo",
            country = "Brazil",
            latitude = -23.5475,
            longitude = -46.6361,
        ),
    )

    // --- Weather ------------------------------------------------------------

    @Test fun weatherDay() = snap(dark = false) {
        WeatherContent(state = sampleWeatherState(isDay = true), now = SAMPLE_NOW)
    }

    @Test fun weatherNight() = snap(dark = true) {
        WeatherContent(state = sampleWeatherState(isDay = false), now = SAMPLE_NOW)
    }

    // "Agora" fixo (antes da primeira hora do sample) para um snapshot estavel.
    private val SAMPLE_NOW = LocalDateTime.of(2026, 12, 4, 14, 30)

    private fun sampleWeatherState(isDay: Boolean): WeatherScreenState.Available {
        val base = LocalDateTime.of(2026, 12, 4, 15, 0)
        val hours = List(12) { i ->
            HourlyForecast(
                time = base.plusHours(i.toLong()),
                temperature = 24.0 - i * 0.5,
                precipitationProbability = if (i % 3 == 0) 20 else 0,
                condition = if (i < 4) WeatherCondition.PARTLY_CLOUDY else WeatherCondition.RAIN,
            )
        }
        val days = List(7) { i ->
            DailyForecast(
                date = LocalDate.of(2026, 12, 4).plusDays(i.toLong()),
                temperatureMax = 27.0 - i,
                temperatureMin = 17.0 - i * 0.5,
                precipitationProbabilityMax = 20 + i * 5,
                uvIndexMax = 8.0,
                condition = if (i % 2 == 0) WeatherCondition.PARTLY_CLOUDY else WeatherCondition.RAIN,
            )
        }
        return WeatherScreenState.Available(
            Weather(
                location = WeatherLocation("Sao Paulo", "Sao Paulo", "Brazil", -23.5475, -46.6361),
                current = CurrentWeather(
                    temperature = 24.0,
                    apparentTemperature = 22.0,
                    humidity = 60,
                    precipitation = 0.0,
                    windSpeed = 12.0,
                    isDay = isDay,
                    condition = WeatherCondition.PARTLY_CLOUDY,
                ),
                hourly = hours,
                daily = days,
                observedAt = Instant.parse("2026-12-04T18:00:00Z"),
            ),
        )
    }

    // --- scaffolding --------------------------------------------------------

    private fun snap(dark: Boolean, soft: Boolean = false, content: @Composable () -> Unit) {
        // Traduz os cenarios antigos (dia/noite/pastel) para as fases: pastel vira
        // DUSK (tom claro mais quente), noite vira NIGHT, o resto DAY.
        val phase = when {
            dark -> ThemePhase.NIGHT
            soft -> ThemePhase.DUSK
            else -> ThemePhase.DAY
        }
        paparazzi.snapshot {
            DeskHubTheme(colors = ColorPalette.DEFAULT.scheme().colorsFor(phase)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DeskHubTheme.colors.background),
                ) {
                    content()
                }
            }
        }
    }

    private fun sampleHomeState(): HomeUiState {
        val now = ZonedDateTime.of(
            2026, 12, 4, 14, 32, 18, 0, ZoneId.of("UTC"),
        )
        val eventStart = now.plusHours(1).plusMinutes(28).toInstant()
        return HomeUiState(
            now = now,
            nextEvent = CalendarEvent(
                id = 1,
                title = "Weekly review",
                startAt = eventStart,
                endAt = eventStart.plusSeconds(3600),
            ),
            nextTask = Task(
                id = 1,
                title = "Finish Desk Hub readme",
                dueDate = now.plusHours(2).toInstant(),
                createdAt = now.toInstant(),
                updatedAt = now.toInstant(),
            ),
            pendingTaskCount = 3,
        )
    }

    private fun sampleAgendaState(): AgendaUiState {
        val now = Instant.parse("2026-12-04T14:00:00Z")
        return AgendaUiState(
            events = listOf(
                CalendarEvent(
                    id = 1,
                    title = "Weekly review",
                    startAt = now.plusSeconds(2 * 3600),
                    endAt = now.plusSeconds(3 * 3600),
                    location = "Desk",
                    seriesId = "series-weekly-review",
                ),
                CalendarEvent(
                    id = 2,
                    title = "Dentist",
                    startAt = now.plusSeconds(26 * 3600),
                    endAt = now.plusSeconds(27 * 3600),
                ),
            ),
            tasks = listOf(
                Task(
                    id = 1,
                    title = "Finish Desk Hub readme",
                    description = "Wrap up next-steps section",
                    createdAt = now,
                    updatedAt = now,
                ),
                Task(
                    id = 2,
                    title = "Call plumber",
                    createdAt = now,
                    updatedAt = now,
                ),
                Task(
                    id = 3,
                    title = "Water the plants",
                    isCompleted = true,
                    createdAt = now,
                    updatedAt = now,
                ),
            ),
        )
    }

    private fun sampleNotesState(): NotesUiState {
        val now = Instant.parse("2026-12-04T10:15:00Z")
        return NotesUiState(
            notes = listOf(
                Note(
                    id = 1,
                    title = "Ideas for the dashboard",
                    content = "Weather tile should reuse the ambient card pattern. " +
                        "The spacing between tiles already feels right.",
                    createdAt = now,
                    updatedAt = now,
                ),
                Note(
                    id = 2,
                    title = null,
                    content = "Pick up coffee beans on the way home.",
                    createdAt = now.minusSeconds(3600),
                    updatedAt = now.minusSeconds(3600),
                ),
                Note(
                    id = 3,
                    title = "Reading list",
                    content = "Finish the Compose internals article, start on the new " +
                        "Material 3 patterns.",
                    createdAt = now.minusSeconds(86400),
                    updatedAt = now.minusSeconds(86400),
                ),
            ),
        )
    }
}
