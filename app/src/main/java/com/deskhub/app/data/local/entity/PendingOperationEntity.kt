package com.deskhub.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Fila persistente de operacoes a enviar ao Google Calendar. Uma operacao por
 * evento (indice unico em [eventId]): uma nova operacao sobre o mesmo evento
 * substitui a anterior, coalescendo alteracoes e protegendo contra duplicatas.
 *
 * [type] e [state] guardam o nome dos enums do dominio (SyncOperationType /
 * PendingState). [externalId] fica no proprio registro para que uma exclusao
 * ([SyncOperationType.DELETE]) possa ser enviada mesmo que a linha do evento ja
 * tenha sido removida localmente.
 */
@Entity(
    tableName = "pending_operations",
    indices = [Index(value = ["eventId"], unique = true)],
)
data class PendingOperationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val eventId: Long,
    val type: String,
    val externalId: String?,
    val attempts: Int = 0,
    val lastAttemptAt: Long? = null,
    val lastError: String? = null,
    val state: String,
    val createdAt: Long,
)
