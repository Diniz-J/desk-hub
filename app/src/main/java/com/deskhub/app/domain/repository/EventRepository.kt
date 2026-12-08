package com.deskhub.app.domain.repository

import com.deskhub.app.domain.model.CalendarEvent
import kotlinx.coroutines.flow.Flow
import java.time.Instant

interface EventRepository {
    fun observeAll(): Flow<List<CalendarEvent>>
    fun observeUpcoming(from: Instant): Flow<List<CalendarEvent>>

    /** Eventos na janela [from, to): usada pela agenda (proximos dias). */
    fun observeInRange(from: Instant, to: Instant): Flow<List<CalendarEvent>>
    suspend fun upsert(event: CalendarEvent): Long
    suspend fun delete(id: Long)

    /**
     * Cria uma serie recorrente: grava todas as ocorrencias ja materializadas
     * (mesmo seriesId) numa unica transacao, cada uma enfileirada para o Google
     * como evento avulso. Um unico pedido de sync ao fim.
     */
    suspend fun createSeries(events: List<CalendarEvent>)

    /** Exclui todas as ocorrencias de uma serie, com a mesma regra de [delete]. */
    suspend fun deleteSeries(seriesId: String)

    /** Quantidade de mudancas locais aguardando sincronizacao com o Google. */
    fun observePendingCount(): Flow<Int>

    /** Quantidade de eventos em conflito (divergencia local x Google) a resolver. */
    fun observeConflictCount(): Flow<Int>

    /** Eventos em conflito, para a UI de resolucao. */
    fun observeConflicts(): Flow<List<CalendarEvent>>
}
