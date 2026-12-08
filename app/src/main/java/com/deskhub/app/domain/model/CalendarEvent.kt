package com.deskhub.app.domain.model

import java.time.Instant
import java.time.ZoneId

/**
 * Compromisso do DeskHub. O modelo e local-first: toda a UI le e escreve aqui,
 * e a sincronizacao com o Google Calendar e oportunista por cima disso.
 *
 * Dois eixos descrevem o estado de sincronizacao, deliberadamente separados:
 *
 * - [source]: a ORIGEM do evento. [SOURCE_LOCAL] para criados no DeskHub,
 *   [SOURCE_GOOGLE] para os trazidos do Google Calendar.
 * - [syncState]: o ESTADO de sincronizacao (ver [SyncState]), ortogonal a
 *   origem — um evento de origem Google pode estar PENDING_UPDATE apos edicao
 *   local.
 *
 * Os tres estados do produto saem da combinacao: "local" (source local, ainda
 * PENDING_CREATE), "google" (source google) e "synced" (ja vinculado, com
 * [externalId] preenchido e [syncState] SYNCED).
 *
 * [timeZone] guarda o fuso do evento (id IANA) para formatar corretamente no
 * Google e tratar eventos de dia inteiro ([isAllDay]). [etag] e o ETag do
 * Google, usado em If-Match para deteccao de conflito e idempotencia.
 * [updatedAt] e a hora da ultima alteracao local; [lastSyncedAt] a da ultima
 * sincronizacao bem-sucedida.
 */
data class CalendarEvent(
    val id: Long = 0L,
    val title: String,
    val description: String? = null,
    val startAt: Instant,
    val endAt: Instant,
    val timeZone: String = ZoneId.systemDefault().id,
    val isAllDay: Boolean = false,
    val location: String? = null,
    val source: String = SOURCE_LOCAL,
    val externalId: String? = null,
    val etag: String? = null,
    val syncState: SyncState = SyncState.PENDING_CREATE,
    val updatedAt: Instant = Instant.now(),
    val lastSyncedAt: Instant? = null,
    // Agrupa as ocorrencias materializadas de um evento recorrente (null = evento
    // avulso). So existe localmente; nao viaja para o Google.
    val seriesId: String? = null,
    // Calendario de origem no Google (null = criado localmente ainda nao vinculado,
    // ou evento legado anterior ao multi-calendario — tratado como o primary). Mira
    // o push no calendario certo e distingue origens somente leitura.
    val calendarId: String? = null,
) {
    companion object {
        const val SOURCE_LOCAL = "local"
        const val SOURCE_GOOGLE = "google"
    }
}
