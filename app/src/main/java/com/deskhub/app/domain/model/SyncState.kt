package com.deskhub.app.domain.model

/**
 * Eixo de sincronizacao de um [CalendarEvent], ortogonal a sua origem
 * ([CalendarEvent.source]).
 *
 * - [SYNCED]: local e Google estao iguais (o evento tem externalId/etag).
 * - [PENDING_CREATE]: criado localmente, ainda nao enviado ao Google.
 * - [PENDING_UPDATE]: editado localmente, aguardando push.
 * - [PENDING_DELETE]: excluido localmente (soft-delete), push pendente; nao
 *   aparece na UI, mas a linha e preservada ate o Google confirmar a exclusao.
 * - [CONFLICT]: divergencia detectada entre local e Google. Os dados sao
 *   preservados e sinalizados, nunca sobrescritos em silencio.
 */
enum class SyncState {
    SYNCED,
    PENDING_CREATE,
    PENDING_UPDATE,
    PENDING_DELETE,
    CONFLICT,
}
