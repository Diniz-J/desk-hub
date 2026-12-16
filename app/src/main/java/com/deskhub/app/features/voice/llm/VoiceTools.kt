package com.deskhub.app.features.voice.llm

import com.deskhub.app.data.local.dao.NoteEmbeddingDao
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.Note
import com.deskhub.app.domain.model.Task
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.NoteRepository
import com.deskhub.app.domain.repository.TaskRepository
import com.deskhub.app.domain.weather.DailyForecast
import com.deskhub.app.domain.weather.WeatherCondition
import com.deskhub.app.domain.weather.WeatherRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Catalogo de ferramentas nao-destrutivas da fatia 2: criar e consultar agenda,
 * tarefas, notas e clima. Cada tool fala direto com os repositories existentes e
 * devolve uma observacao curta em PT-BR para o modelo compor a resposta.
 *
 * As datas/horarios chegam do modelo em ISO-8601 local (o system prompt instrui
 * assim); o fuso [zone] converte para [Instant], que e como os repositories
 * guardam.
 */
fun defaultVoiceTools(
    eventRepository: EventRepository,
    taskRepository: TaskRepository,
    noteRepository: NoteRepository,
    weatherRepository: WeatherRepository,
    zone: ZoneId = ZoneId.systemDefault(),
    now: () -> Instant = Instant::now,
    // Busca semantica (RAG): so entra quando ha embedder on-device + indice. Ausente
    // (testes, ou modelo indisponivel), a lista fica identica a antes — sem a tool.
    embedder: Embedder? = null,
    noteEmbeddingDao: NoteEmbeddingDao? = null,
): List<VoiceTool> = listOfNotNull(
    CreateEventTool(eventRepository, zone),
    QueryAgendaTool(eventRepository, zone, now),
    CreateTaskTool(taskRepository, zone, now),
    QueryTasksTool(taskRepository, zone),
    CompleteTaskTool(taskRepository),
    CreateNoteTool(noteRepository, now),
    QueryNotesTool(noteRepository),
    SearchNotesTool(noteRepository),
    if (embedder != null && noteEmbeddingDao != null) {
        SemanticSearchTool(noteRepository, embedder, noteEmbeddingDao)
    } else {
        null
    },
    QueryWeatherTool(weatherRepository),
    // Destrutivas (fatia 3): passam pelo ConfirmDialog antes de executar.
    UpdateEventTool(eventRepository, zone),
    DeleteEventTool(eventRepository, zone),
    DeleteTaskTool(taskRepository, zone),
    DeleteNoteTool(noteRepository),
)

// Parser dos argumentos: tolerante a chaves extras e a JSON "solto" de alguns modelos.
internal val argsJson = Json { ignoreUnknownKeys = true; isLenient = true }

internal inline fun <reified T> parseArgs(raw: String, fallback: () -> T): T =
    raw.takeIf { it.isNotBlank() }?.let {
        runCatching { argsJson.decodeFromString<T>(it) }.getOrNull()
    } ?: fallback()

// --- Agenda ---

private class CreateEventTool(
    private val events: EventRepository,
    private val zone: ZoneId,
) : VoiceTool {
    @Serializable private data class Args(val title: String = "", val start: String = "", val end: String? = null)

    override val spec = LlmToolSpec(
        name = "create_event",
        description = "Cria um evento na agenda.",
        parametersSchema = objectSchema(
            required = listOf("title", "start"),
            properties = mapOf(
                "title" to stringProp("Titulo do evento."),
                "start" to stringProp("Inicio em ISO-8601 local, ex. 2026-12-10T15:00."),
                "end" to stringProp("Fim opcional em ISO-8601 local; default inicio + 1 hora."),
            ),
        ),
    )

    override suspend fun execute(argumentsJson: String): String {
        val args = parseArgs(argumentsJson) { Args() }
        if (args.title.isBlank() || args.start.isBlank()) return "Erro: titulo e inicio sao obrigatorios."
        val start = parseLocalDateTime(args.start) ?: return "Erro: inicio invalido '${args.start}'."
        val end = args.end?.let { parseLocalDateTime(it) } ?: start.plusHours(1)
        events.upsert(
            CalendarEvent(
                title = args.title,
                startAt = start.atZone(zone).toInstant(),
                endAt = end.atZone(zone).toInstant(),
                timeZone = zone.id,
                isAllDay = false,
            ),
        )
        return "Evento criado: '${args.title}' em ${spokenDateTime(start)}."
    }
}

private class QueryAgendaTool(
    private val events: EventRepository,
    private val zone: ZoneId,
    private val now: () -> Instant,
) : VoiceTool {
    @Serializable private data class Args(val scope: String = "next")

    override val cacheable = true
    override val spec = LlmToolSpec(
        name = "query_agenda",
        description = "Consulta os eventos da agenda.",
        parametersSchema = objectSchema(
            required = emptyList(),
            properties = mapOf(
                "scope" to enumProp(
                    "Recorte: 'next' (proximo), 'today' (hoje), 'tomorrow' (amanha) ou 'week' (7 dias).",
                    listOf("next", "today", "tomorrow", "week"),
                ),
            ),
        ),
    )

    override suspend fun execute(argumentsJson: String): String {
        val scope = parseArgs(argumentsJson) { Args() }.scope.lowercase()
        val from = now()
        return when (scope) {
            "today" -> {
                val today = from.atZone(zone).toLocalDate()
                val list = events.observeInRange(
                    today.atStartOfDay(zone).toInstant(),
                    today.plusDays(1).atStartOfDay(zone).toInstant(),
                ).first()
                formatEvents(list, "hoje")
            }
            "tomorrow" -> {
                val tomorrow = from.atZone(zone).toLocalDate().plusDays(1)
                val list = events.observeInRange(
                    tomorrow.atStartOfDay(zone).toInstant(),
                    tomorrow.plusDays(1).atStartOfDay(zone).toInstant(),
                ).first()
                formatEvents(list, "amanha")
            }
            "week" -> {
                val to = from.atZone(zone).toLocalDate().plusDays(7).atStartOfDay(zone).toInstant()
                formatEvents(events.observeInRange(from, to).first(), "nos proximos 7 dias")
            }
            else -> {
                val next = events.observeUpcoming(from).first().firstOrNull()
                    ?: return "Nenhum evento proximo."
                "Proximo evento: '${next.title}' em ${spokenDateTime(next.startAt.atZone(zone).toLocalDateTime())}."
            }
        }
    }

    private fun formatEvents(list: List<CalendarEvent>, suffix: String): String =
        if (list.isEmpty()) {
            "Nenhum evento $suffix."
        } else {
            "Eventos $suffix: " + list.joinToString("; ") {
                "'${it.title}' em ${spokenDateTime(it.startAt.atZone(zone).toLocalDateTime())}"
            } + "."
        }
}

// --- Tarefas ---

private class CreateTaskTool(
    private val tasks: TaskRepository,
    private val zone: ZoneId,
    private val now: () -> Instant,
) : VoiceTool {
    @Serializable private data class Args(val title: String = "", val due_date: String? = null)

    override val spec = LlmToolSpec(
        name = "create_task",
        description = "Cria uma tarefa, com prazo opcional.",
        parametersSchema = objectSchema(
            required = listOf("title"),
            properties = mapOf(
                "title" to stringProp("Titulo da tarefa."),
                "due_date" to stringProp("Prazo opcional em ISO-8601 local (so a data), ex. 2026-12-10."),
            ),
        ),
    )

    override suspend fun execute(argumentsJson: String): String {
        val args = parseArgs(argumentsJson) { Args() }
        if (args.title.isBlank()) return "Erro: titulo e obrigatorio."
        val due = args.due_date?.let { parseLocalDate(it) }
        if (args.due_date != null && due == null) return "Erro: prazo invalido '${args.due_date}'."
        val instant = now()
        tasks.upsert(
            Task(
                title = args.title,
                dueDate = due?.atStartOfDay(zone)?.toInstant(),
                createdAt = instant,
                updatedAt = instant,
            ),
        )
        val prazo = due?.let { " com prazo em ${spokenDate(it)}" } ?: ""
        return "Tarefa criada: '${args.title}'$prazo."
    }
}

private class QueryTasksTool(
    private val tasks: TaskRepository,
    private val zone: ZoneId,
) : VoiceTool {
    override val cacheable = true
    override val spec = LlmToolSpec(
        name = "query_tasks",
        description = "Lista as tarefas pendentes, com seus ids.",
        parametersSchema = objectSchema(required = emptyList(), properties = emptyMap()),
    )

    override suspend fun execute(argumentsJson: String): String {
        val pending = tasks.observePending().first()
        if (pending.isEmpty()) return "Nenhuma tarefa pendente."
        return "Tarefas pendentes: " + pending.joinToString("; ") { task ->
            val prazo = task.dueDate?.let { " (vence ${spokenDate(it.atZone(zone).toLocalDate())})" } ?: ""
            "[id=${task.id}] ${task.title}$prazo"
        } + "."
    }
}

private class CompleteTaskTool(
    private val tasks: TaskRepository,
) : VoiceTool {
    @Serializable private data class Args(val task_id: Long = -1L)

    override val spec = LlmToolSpec(
        name = "complete_task",
        description = "Marca uma tarefa como concluida pelo id (use query_tasks antes para achar o id).",
        parametersSchema = objectSchema(
            required = listOf("task_id"),
            properties = mapOf("task_id" to integerProp("Id da tarefa a concluir.")),
        ),
    )

    override suspend fun execute(argumentsJson: String): String {
        val id = parseArgs(argumentsJson) { Args() }.task_id
        if (id <= 0L) return "Erro: id de tarefa invalido."
        tasks.setCompleted(id, true)
        return "Tarefa $id marcada como concluida."
    }
}

// --- Notas ---

private class CreateNoteTool(
    private val notes: NoteRepository,
    private val now: () -> Instant,
) : VoiceTool {
    @Serializable private data class Args(val text: String = "")

    override val spec = LlmToolSpec(
        name = "create_note",
        description = "Cria uma nota de texto livre.",
        parametersSchema = objectSchema(
            required = listOf("text"),
            properties = mapOf("text" to stringProp("Conteudo da nota.")),
        ),
    )

    override suspend fun execute(argumentsJson: String): String {
        val text = parseArgs(argumentsJson) { Args() }.text
        if (text.isBlank()) return "Erro: a nota esta vazia."
        val instant = now()
        notes.upsert(Note(content = text, createdAt = instant, updatedAt = instant))
        return "Nota salva."
    }
}

private class QueryNotesTool(
    private val notes: NoteRepository,
) : VoiceTool {
    override val cacheable = true
    override val spec = LlmToolSpec(
        name = "query_notes",
        description = "Lista as notas mais recentes, com seus ids.",
        parametersSchema = objectSchema(required = emptyList(), properties = emptyMap()),
    )

    override suspend fun execute(argumentsJson: String): String {
        val all = notes.observeAll().first().take(MAX_NOTES)
        if (all.isEmpty()) return "Nenhuma nota salva."
        return "Notas: " + all.joinToString("; ") { note ->
            val label = note.title?.takeIf { it.isNotBlank() } ?: note.content.take(60)
            "[id=${note.id}] $label"
        } + "."
    }

    private companion object { const val MAX_NOTES = 10 }
}

private class SearchNotesTool(
    private val notes: NoteRepository,
) : VoiceTool {
    @Serializable private data class Args(val query: String = "")

    override val spec = LlmToolSpec(
        name = "search_notes",
        description = "Busca nas notas por assunto (ignora acento e maiuscula) e devolve as que casam, com ids.",
        parametersSchema = objectSchema(
            required = listOf("query"),
            properties = mapOf("query" to stringProp("O assunto a procurar nas notas.")),
        ),
    )

    override suspend fun execute(argumentsJson: String): String {
        val query = parseArgs(argumentsJson) { Args() }.query
        // Reusa a normalizacao do cache (lower, sem acento, so alfanumerico) tanto na
        // query quanto no texto da nota: a busca fica insensivel a acento/maiuscula.
        val terms = normalizeTranscript(query).split(" ").filter { it.isNotBlank() }
        if (terms.isEmpty()) return "Diga o que procurar nas notas."
        // Dataset pessoal e pequeno: carregar tudo e filtrar/ranquear em memoria basta.
        // Ranqueia pela quantidade de termos presentes no texto da nota; so entra quem
        // casa ao menos um.
        val hits = notes.observeAll().first()
            .map { note -> note to termsMatched(note, terms) }
            .filter { (_, matched) -> matched > 0 }
            .sortedByDescending { (_, matched) -> matched }
            .take(MAX_RESULTS)
            .map { (note, _) -> note }
        if (hits.isEmpty()) return "Nenhuma nota sobre \"$query\"."
        return "Encontrei: " + hits.joinToString("; ") { note ->
            val label = note.title?.takeIf { it.isNotBlank() } ?: note.content.take(60)
            "[id=${note.id}] $label"
        } + "."
    }

    private fun termsMatched(note: Note, terms: List<String>): Int {
        val haystack = normalizeTranscript("${note.title.orEmpty()} ${note.content}")
        return terms.count { haystack.contains(it) }
    }

    private companion object { const val MAX_RESULTS = 5 }
}

/**
 * Busca nas notas por SIGNIFICADO (embedding + cosseno), nao por palavra exata:
 * complementa [SearchNotesTool] quando o usuario descreve o assunto com outras
 * palavras. Embute a query no tablet (~4s) e compara com o indice de embeddings.
 * Nao-cacheavel: depende das notas vivas e do sentido da query.
 *
 * Degrada sem travar: se o modelo nao esta pronto, devolve um aviso para o modelo
 * cair na busca por palavra. Os limiares sao pontos de calibragem no device.
 */
private class SemanticSearchTool(
    private val notes: NoteRepository,
    private val embedder: Embedder,
    private val embeddingDao: NoteEmbeddingDao,
) : VoiceTool {
    @Serializable private data class Args(val query: String = "")

    override val spec = LlmToolSpec(
        name = "semantic_search_notes",
        description = "Busca nas notas por significado (nao por palavra exata). Use quando " +
            "search_notes nao achar ou quando o assunto for descrito com outras palavras.",
        parametersSchema = objectSchema(
            required = listOf("query"),
            properties = mapOf("query" to stringProp("O assunto a procurar nas notas, em linguagem natural.")),
        ),
    )

    override suspend fun execute(argumentsJson: String): String {
        val query = parseArgs(argumentsJson) { Args() }.query.trim()
        if (query.isBlank()) return "Diga o que procurar nas notas."
        val queryVec = embedder.embed(query)
            ?: return "A busca por significado ainda nao esta pronta; tente a busca por palavra."
        val stored = embeddingDao.getAll()
        if (stored.isEmpty()) return "Ainda nao ha notas indexadas para busca por significado."
        // Dataset pessoal e pequeno: compara a query com cada embedding em memoria.
        val byId = notes.observeAll().first().associateBy { it.id }
        val hits = stored
            .mapNotNull { e -> byId[e.noteId]?.let { it to cosineSimilarity(queryVec, bytesToFloats(e.embedding)) } }
            .filter { (_, score) -> score >= MIN_SCORE }
            .sortedByDescending { (_, score) -> score }
            .take(MAX_RESULTS)
            .map { (note, _) -> note }
        if (hits.isEmpty()) return "Nenhuma nota parecida com \"$query\"."
        return "Encontrei: " + hits.joinToString("; ") { note ->
            val label = note.title?.takeIf { it.isNotBlank() } ?: note.content.take(60)
            "[id=${note.id}] $label"
        } + "."
    }

    private companion object {
        const val MAX_RESULTS = 5
        // Piso de similaridade para filtrar ruido; calibrar no device.
        const val MIN_SCORE = 0.4f
    }
}

// --- Clima ---

private class QueryWeatherTool(
    private val weather: WeatherRepository,
) : VoiceTool {
    @Serializable private data class Args(val scope: String = "now")

    override val cacheable = true
    override val spec = LlmToolSpec(
        name = "query_weather",
        description = "Consulta o clima da cidade configurada.",
        parametersSchema = objectSchema(
            required = emptyList(),
            properties = mapOf(
                "scope" to enumProp(
                    "Recorte: 'now' (agora), 'today' (hoje) ou 'tomorrow' (amanha).",
                    listOf("now", "today", "tomorrow"),
                ),
            ),
        ),
    )

    override suspend fun execute(argumentsJson: String): String {
        val scope = parseArgs(argumentsJson) { Args() }.scope.lowercase()
        val location = weather.getSelectedLocation() ?: return "Nenhuma cidade configurada para o clima."
        val data = weather.getWeather(location).getOrNull() ?: return "Nao consegui consultar o clima agora."
        val cidade = location.name
        // daily[0] e hoje, daily[1] amanha (Open-Meteo devolve a lista a partir de hoje).
        return when (scope) {
            "today" -> data.daily.getOrNull(0)?.let { dailyWeather(cidade, "Hoje", it) }
                ?: currentWeather(cidade, data.current.temperature, data.current.apparentTemperature, data.current.condition)
            "tomorrow" -> data.daily.getOrNull(1)?.let { dailyWeather(cidade, "Amanha", it) }
                ?: "Nao tenho a previsao de amanha para $cidade agora."
            else -> currentWeather(cidade, data.current.temperature, data.current.apparentTemperature, data.current.condition)
        }
    }

    private fun dailyWeather(cidade: String, quando: String, forecast: DailyForecast): String =
        "$quando em $cidade: maxima ${forecast.temperatureMax.roundToInt()} graus, " +
            "minima ${forecast.temperatureMin.roundToInt()}, ${conditionLabel(forecast.condition)}."

    private fun currentWeather(cidade: String, temp: Double, apparent: Double, condition: WeatherCondition): String =
        "Agora em $cidade: ${temp.roundToInt()} graus, ${conditionLabel(condition)}, sensacao ${apparent.roundToInt()}."
}

// --- Destrutivas (fatia 3) ---

private class UpdateEventTool(
    private val events: EventRepository,
    private val zone: ZoneId,
) : VoiceTool {
    @Serializable private data class Args(
        val event_id: Long = -1L,
        val title: String? = null,
        val start: String? = null,
        val end: String? = null,
    )

    override val destructive = true
    override val spec = LlmToolSpec(
        name = "update_event",
        description = "Edita um evento pelo id (use query_agenda antes para achar o id). " +
            "Passe so os campos a mudar.",
        parametersSchema = objectSchema(
            required = listOf("event_id"),
            properties = mapOf(
                "event_id" to integerProp("Id do evento a editar."),
                "title" to stringProp("Novo titulo (opcional)."),
                "start" to stringProp("Novo inicio em ISO-8601 local (opcional)."),
                "end" to stringProp("Novo fim em ISO-8601 local (opcional)."),
            ),
        ),
    )

    override suspend fun confirmation(argumentsJson: String): ConfirmationRequest? {
        val args = parseArgs(argumentsJson) { Args() }
        val event = findEvent(events, args.event_id) ?: return ConfirmationRequest(
            title = "Edit event",
            message = "Could not find the event to edit.",
            confirmLabel = "OK",
        )
        return ConfirmationRequest(
            title = "Edit event",
            message = "Apply changes to \"${event.title}\"?",
            confirmLabel = "Save",
        )
    }

    override suspend fun execute(argumentsJson: String): String {
        val args = parseArgs(argumentsJson) { Args() }
        val event = findEvent(events, args.event_id)
            ?: return "Evento ${args.event_id} nao encontrado."
        val newStart = args.start?.let { parseLocalDateTime(it) }
        if (args.start != null && newStart == null) return "Erro: inicio invalido '${args.start}'."
        val newEnd = args.end?.let { parseLocalDateTime(it) }
        if (args.end != null && newEnd == null) return "Erro: fim invalido '${args.end}'."

        val startInstant = newStart?.atZone(zone)?.toInstant() ?: event.startAt
        // Se mudou o inicio mas nao o fim, preserva a duracao original.
        val endInstant = when {
            newEnd != null -> newEnd.atZone(zone).toInstant()
            newStart != null -> startInstant.plusMillis(event.endAt.toEpochMilli() - event.startAt.toEpochMilli())
            else -> event.endAt
        }
        events.upsert(
            event.copy(
                title = args.title?.takeIf { it.isNotBlank() } ?: event.title,
                startAt = startInstant,
                endAt = endInstant,
                updatedAt = Instant.now(),
            ),
        )
        return "Evento '${event.title}' atualizado."
    }
}

private class DeleteEventTool(
    private val events: EventRepository,
    private val zone: ZoneId,
) : VoiceTool {
    @Serializable private data class Args(val event_id: Long = -1L)

    override val destructive = true
    override val spec = LlmToolSpec(
        name = "delete_event",
        description = "Exclui um evento pelo id (use query_agenda antes para achar o id). " +
            "Exclui apenas a ocorrencia informada.",
        parametersSchema = objectSchema(
            required = listOf("event_id"),
            properties = mapOf("event_id" to integerProp("Id do evento a excluir.")),
        ),
    )

    override suspend fun confirmation(argumentsJson: String): ConfirmationRequest {
        val id = parseArgs(argumentsJson) { Args() }.event_id
        val event = findEvent(events, id)
        val label = event?.let { "\"${it.title}\" (${spokenDateTime(it.startAt.atZone(zone).toLocalDateTime())})" }
            ?: "event #$id"
        return ConfirmationRequest(
            title = "Delete event",
            message = "Delete $label?",
            confirmLabel = "Delete",
        )
    }

    override suspend fun execute(argumentsJson: String): String {
        val id = parseArgs(argumentsJson) { Args() }.event_id
        val event = findEvent(events, id) ?: return "Evento $id nao encontrado."
        events.delete(id)
        return "Evento '${event.title}' excluido."
    }
}

private class DeleteTaskTool(
    private val tasks: TaskRepository,
    private val zone: ZoneId,
) : VoiceTool {
    @Serializable private data class Args(val task_id: Long = -1L)

    override val destructive = true
    override val spec = LlmToolSpec(
        name = "delete_task",
        description = "Exclui uma tarefa pelo id (use query_tasks antes para achar o id).",
        parametersSchema = objectSchema(
            required = listOf("task_id"),
            properties = mapOf("task_id" to integerProp("Id da tarefa a excluir.")),
        ),
    )

    override suspend fun confirmation(argumentsJson: String): ConfirmationRequest {
        val id = parseArgs(argumentsJson) { Args() }.task_id
        val task = tasks.observeAll().first().firstOrNull { it.id == id }
        val label = task?.let { "\"${it.title}\"" } ?: "task #$id"
        return ConfirmationRequest(
            title = "Delete task",
            message = "Delete $label?",
            confirmLabel = "Delete",
        )
    }

    override suspend fun execute(argumentsJson: String): String {
        val id = parseArgs(argumentsJson) { Args() }.task_id
        val task = tasks.observeAll().first().firstOrNull { it.id == id }
            ?: return "Tarefa $id nao encontrada."
        tasks.delete(id)
        return "Tarefa '${task.title}' excluida."
    }
}

private class DeleteNoteTool(
    private val notes: NoteRepository,
) : VoiceTool {
    @Serializable private data class Args(val note_id: Long = -1L)

    override val destructive = true
    override val spec = LlmToolSpec(
        name = "delete_note",
        description = "Exclui uma nota pelo id (use query_notes antes para achar o id).",
        parametersSchema = objectSchema(
            required = listOf("note_id"),
            properties = mapOf("note_id" to integerProp("Id da nota a excluir.")),
        ),
    )

    override suspend fun confirmation(argumentsJson: String): ConfirmationRequest {
        val id = parseArgs(argumentsJson) { Args() }.note_id
        val note = notes.observeAll().first().firstOrNull { it.id == id }
        val label = note?.let { it.title?.takeIf { t -> t.isNotBlank() } ?: it.content.take(40) }
            ?.let { "\"$it\"" } ?: "note #$id"
        return ConfirmationRequest(
            title = "Delete note",
            message = "Delete $label?",
            confirmLabel = "Delete",
        )
    }

    override suspend fun execute(argumentsJson: String): String {
        val id = parseArgs(argumentsJson) { Args() }.note_id
        val note = notes.observeAll().first().firstOrNull { it.id == id }
            ?: return "Nota $id nao encontrada."
        notes.delete(id)
        return "Nota excluida."
    }
}

// Busca um evento pelo id na lista local (os repositories nao tem get por id).
private suspend fun findEvent(events: EventRepository, id: Long): CalendarEvent? =
    if (id <= 0L) null else events.observeAll().first().firstOrNull { it.id == id }

// --- Helpers de schema ---

internal fun objectSchema(required: List<String>, properties: Map<String, JsonObject>): JsonObject =
    buildJsonObject {
        put("type", "object")
        put("properties", JsonObject(properties))
        putJsonArray("required") { required.forEach { add(it) } }
    }

internal fun stringProp(description: String): JsonObject = buildJsonObject {
    put("type", "string")
    put("description", description)
}

internal fun integerProp(description: String): JsonObject = buildJsonObject {
    put("type", "integer")
    put("description", description)
}

internal fun enumProp(description: String, values: List<String>): JsonObject = buildJsonObject {
    put("type", "string")
    put("description", description)
    putJsonArray("enum") { values.forEach { add(it) } }
}

// --- Helpers de data/hora ---

private val PT = Locale("pt", "BR")
private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", PT)
private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", PT)

private fun parseLocalDateTime(raw: String): LocalDateTime? =
    runCatching { LocalDateTime.parse(raw.trim()) }.getOrNull()

private fun parseLocalDate(raw: String): LocalDate? =
    runCatching { LocalDate.parse(raw.trim()) }.getOrNull()

private fun spokenDateTime(dt: LocalDateTime): String =
    "${spokenDate(dt.toLocalDate())} as ${dt.format(TIME_FMT)}"

private fun spokenDate(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> "hoje"
        today.plusDays(1) -> "amanha"
        else -> date.format(DATE_FMT)
    }
}

private fun conditionLabel(condition: WeatherCondition): String = when (condition) {
    WeatherCondition.CLEAR -> "ceu limpo"
    WeatherCondition.MAINLY_CLEAR -> "predominantemente limpo"
    WeatherCondition.PARTLY_CLOUDY -> "parcialmente nublado"
    WeatherCondition.OVERCAST -> "nublado"
    WeatherCondition.FOG -> "neblina"
    WeatherCondition.DRIZZLE, WeatherCondition.FREEZING_DRIZZLE -> "garoa"
    WeatherCondition.RAIN, WeatherCondition.FREEZING_RAIN -> "chuva"
    WeatherCondition.RAIN_SHOWERS -> "pancadas de chuva"
    WeatherCondition.SNOW, WeatherCondition.SNOW_SHOWERS -> "neve"
    WeatherCondition.THUNDERSTORM, WeatherCondition.THUNDERSTORM_HAIL -> "tempestade"
    WeatherCondition.UNKNOWN -> "condicao indefinida"
}
