package com.deskhub.app.features.voice

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Intencao reconhecida a partir da fala do usuario. O [IntentParser] produz isto
 * a partir do transcript; o executor (fatia 2) traduz cada caso em chamadas aos
 * repositories existentes. Deliberadamente simples: a Fase 1 cobre criar e
 * consultar; editar/excluir e conversa multi-turno ficam para depois.
 */
sealed interface VoiceIntent {

    /** Criar evento. [start]/[end] ja resolvidos (fim = inicio + 1h por padrao). */
    data class CreateEvent(
        val title: String,
        val start: LocalDateTime,
        val end: LocalDateTime,
    ) : VoiceIntent

    /** Criar tarefa, com prazo opcional (null = sem prazo). */
    data class CreateTask(
        val title: String,
        val dueDate: LocalDate?,
    ) : VoiceIntent

    /** Criar nota de texto livre. */
    data class CreateNote(val text: String) : VoiceIntent

    /** Consultar a agenda no recorte pedido (proximo, hoje, semana). */
    data class QueryAgenda(val scope: TimeScope) : VoiceIntent

    /** Consultar tarefas pendentes. */
    data object QueryTasks : VoiceIntent

    /** Consultar o clima (agora ou hoje). */
    data class QueryWeather(val scope: TimeScope) : VoiceIntent

    /** Pedido de ajuda: lista o que o assistente entende. */
    data object Help : VoiceIntent

    /**
     * Fala nao reconhecida. O chamador responde "nao entendi" em vez de
     * adivinhar — a Fase 1 nunca chuta uma acao.
     */
    data class Unknown(val transcript: String) : VoiceIntent
}

/** Recorte de tempo para consultas. */
enum class TimeScope { NOW, TODAY, TOMORROW, NEXT, WEEK }
