package com.deskhub.app.domain.model

/**
 * Operacao de sincronizacao pendente, a enviar ao Google quando houver
 * conectividade. Persistida para sobreviver a falhas de rede e reinicios.
 */
enum class SyncOperationType {
    /** Criar o evento no Google (evento local sem externalId). */
    CREATE,

    /** Atualizar no Google um evento ja vinculado. */
    UPDATE,

    /** Excluir no Google um evento ja vinculado. */
    DELETE,
}

/**
 * Estado de processamento de uma operacao pendente.
 *
 * - [PENDING]: aguardando envio.
 * - [IN_PROGRESS]: sendo enviada agora (evita processamento duplicado).
 * - [FAILED]: falhou e sera reprocessada; o numero de tentativas e o ultimo
 *   erro ficam registrados na operacao.
 */
enum class PendingState {
    PENDING,
    IN_PROGRESS,
    FAILED,
}
