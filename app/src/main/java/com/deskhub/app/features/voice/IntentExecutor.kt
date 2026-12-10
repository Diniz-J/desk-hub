package com.deskhub.app.features.voice

import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.Note
import com.deskhub.app.domain.model.Task
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.NoteRepository
import com.deskhub.app.domain.repository.TaskRepository
import com.deskhub.app.domain.weather.CurrentWeather
import com.deskhub.app.domain.weather.WeatherCondition
import com.deskhub.app.domain.weather.WeatherRepository
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Executa uma [VoiceIntent] usando os repositories existentes e devolve a frase
 * em PT-BR para o TTS falar. Nao conhece Android: puro e testavel em JVM.
 */
class IntentExecutor(
    private val eventRepository: EventRepository,
    private val taskRepository: TaskRepository,
    private val noteRepository: NoteRepository,
    private val weatherRepository: WeatherRepository,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val now: () -> Instant = Instant::now,
) {

    suspend fun execute(intent: VoiceIntent): String = when (intent) {
        is VoiceIntent.CreateEvent -> createEvent(intent)
        is VoiceIntent.CreateTask -> createTask(intent)
        is VoiceIntent.CreateNote -> createNote(intent)
        is VoiceIntent.QueryAgenda -> queryAgenda(intent.scope)
        VoiceIntent.QueryTasks -> queryTasks()
        is VoiceIntent.QueryWeather -> queryWeather(intent.scope)
        VoiceIntent.Help -> HELP
        is VoiceIntent.Unknown -> NOT_UNDERSTOOD
    }

    private suspend fun createEvent(intent: VoiceIntent.CreateEvent): String {
        eventRepository.upsert(
            CalendarEvent(
                title = intent.title,
                startAt = intent.start.atZone(zone).toInstant(),
                endAt = intent.end.atZone(zone).toInstant(),
                timeZone = zone.id,
                isAllDay = false,
            ),
        )
        return "Evento \"${intent.title}\" criado para ${spokenDateTime(intent.start)}."
    }

    private suspend fun createTask(intent: VoiceIntent.CreateTask): String {
        val instantNow = now()
        taskRepository.upsert(
            Task(
                title = intent.title,
                dueDate = intent.dueDate?.atStartOfDay(zone)?.toInstant(),
                createdAt = instantNow,
                updatedAt = instantNow,
            ),
        )
        val prazo = intent.dueDate?.let { " para ${spokenDate(it)}" } ?: ""
        return "Tarefa \"${intent.title}\" criada$prazo."
    }

    private suspend fun createNote(intent: VoiceIntent.CreateNote): String {
        val instantNow = now()
        noteRepository.upsert(
            Note(content = intent.text, createdAt = instantNow, updatedAt = instantNow),
        )
        return "Nota salva: ${intent.text}."
    }

    private suspend fun queryAgenda(scope: TimeScope): String {
        val from = now()
        return when (scope) {
            TimeScope.NEXT, TimeScope.NOW -> {
                val next = eventRepository.observeUpcoming(from).first().firstOrNull()
                    ?: return "Você não tem eventos próximos."
                "Seu próximo evento é \"${next.title}\", ${spokenDateTime(next.startAt.atZone(zone).toLocalDateTime())}."
            }
            TimeScope.TODAY -> {
                val today = today()
                val events = eventRepository
                    .observeInRange(today.atStartOfDay(zone).toInstant(), today.plusDays(1).atStartOfDay(zone).toInstant())
                    .first()
                summarize(events.map { it.title }, "evento", "hoje")
            }
            TimeScope.TOMORROW -> {
                val tomorrow = today().plusDays(1)
                val events = eventRepository
                    .observeInRange(tomorrow.atStartOfDay(zone).toInstant(), tomorrow.plusDays(1).atStartOfDay(zone).toInstant())
                    .first()
                summarize(events.map { it.title }, "evento", "amanhã")
            }
            TimeScope.WEEK -> {
                val to = today().plusDays(7).atStartOfDay(zone).toInstant()
                val events = eventRepository.observeInRange(from, to).first()
                summarize(events.map { it.title }, "evento", "nos próximos sete dias")
            }
        }
    }

    private suspend fun queryTasks(): String {
        val pending = taskRepository.observePending().first()
        return summarize(pending.map { it.title }, "tarefa", "pendente")
    }

    private suspend fun queryWeather(scope: TimeScope): String {
        val location = weatherRepository.getSelectedLocation()
            ?: return "Nenhuma cidade configurada para o clima."
        val weather = weatherRepository.getWeather(location).getOrNull()
            ?: return "Não consegui consultar o clima agora."
        val cidade = location.name
        return when (scope) {
            TimeScope.TODAY -> weather.daily.firstOrNull()?.let {
                "Hoje em $cidade: máxima de ${it.temperatureMax.roundToInt()} graus, " +
                    "mínima de ${it.temperatureMin.roundToInt()}, ${label(it.condition)}."
            } ?: currentSpeech(cidade, weather.current)
            // daily[1] é amanhã (a lista começa hoje).
            TimeScope.TOMORROW -> weather.daily.getOrNull(1)?.let {
                "Amanhã em $cidade: máxima de ${it.temperatureMax.roundToInt()} graus, " +
                    "mínima de ${it.temperatureMin.roundToInt()}, ${label(it.condition)}."
            } ?: "Não tenho a previsão de amanhã para $cidade agora."
            else -> currentSpeech(cidade, weather.current)
        }
    }

    private fun currentSpeech(cidade: String, c: CurrentWeather): String =
        "Agora em $cidade faz ${c.temperature.roundToInt()} graus, ${label(c.condition)}, " +
            "sensação de ${c.apparentTemperature.roundToInt()}."

    // Resume uma lista falada: nenhum / um (nomeado) / contagem + o primeiro.
    private fun summarize(titles: List<String>, noun: String, suffix: String): String = when (titles.size) {
        0 -> "Você não tem nenhum $noun $suffix."
        1 -> "Você tem um $noun $suffix: \"${titles.first()}\"."
        else -> "Você tem ${titles.size} ${noun}s $suffix. O primeiro é \"${titles.first()}\"."
    }

    private fun spokenDateTime(dt: LocalDateTime): String =
        "${spokenDate(dt.toLocalDate())} às ${dt.format(TIME_FMT)}"

    private fun today(): LocalDate = now().atZone(zone).toLocalDate()

    private fun spokenDate(date: LocalDate): String {
        val today = today()
        return when (date) {
            today -> "hoje"
            today.plusDays(1) -> "amanhã"
            else -> date.format(DATE_FMT)
        }
    }

    private fun label(condition: WeatherCondition): String = when (condition) {
        WeatherCondition.CLEAR -> "céu limpo"
        WeatherCondition.MAINLY_CLEAR -> "predominantemente limpo"
        WeatherCondition.PARTLY_CLOUDY -> "parcialmente nublado"
        WeatherCondition.OVERCAST -> "nublado"
        WeatherCondition.FOG -> "neblina"
        WeatherCondition.DRIZZLE, WeatherCondition.FREEZING_DRIZZLE -> "garoa"
        WeatherCondition.RAIN, WeatherCondition.FREEZING_RAIN -> "chuva"
        WeatherCondition.RAIN_SHOWERS -> "pancadas de chuva"
        WeatherCondition.SNOW, WeatherCondition.SNOW_SHOWERS -> "neve"
        WeatherCondition.THUNDERSTORM, WeatherCondition.THUNDERSTORM_HAIL -> "tempestade"
        WeatherCondition.UNKNOWN -> "condição indefinida"
    }

    private companion object {
        val PT = Locale("pt", "BR")
        val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", PT)
        val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", PT)
        const val HELP = "Posso criar eventos, tarefas e notas, e consultar sua agenda, tarefas e o clima. " +
            "Por exemplo: criar evento amanhã às 15 horas reunião."
        const val NOT_UNDERSTOOD = "Não entendi. Tente, por exemplo: criar evento amanhã às 15 horas reunião."
    }
}
