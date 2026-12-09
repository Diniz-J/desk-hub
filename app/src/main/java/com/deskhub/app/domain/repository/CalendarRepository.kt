package com.deskhub.app.domain.repository

import com.deskhub.app.domain.model.Calendar
import kotlinx.coroutines.flow.Flow

/**
 * Calendarios do Google conhecidos pela conta e a escolha do usuario de quais
 * sincronizar. A UI observa e alterna a selecao; o motor de sincronizacao le o
 * conjunto selecionado e dispara o refresh da lista.
 */
interface CalendarRepository {
    fun observeCalendars(): Flow<List<Calendar>>

    /** Snapshot de todos os calendarios conhecidos (para o motor decidir o que puxar). */
    suspend fun all(): List<Calendar>

    suspend fun setSelected(calendarId: String, selected: Boolean)

    /**
     * Busca a lista de calendarios no Google e reconcilia com o local: atualiza
     * metadados, descobre novos (primary ja selecionado), remove os que sumiram e
     * preserva a escolha do usuario. Retorna true se houve falha transitoria
     * (rede/5xx), para o motor reagendar.
     */
    suspend fun refreshFromGoogle(): Boolean
}
