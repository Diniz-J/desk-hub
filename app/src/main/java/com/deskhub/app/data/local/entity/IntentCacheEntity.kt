package com.deskhub.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Uma entrada persistida do cache de aprendizado do assistente (ver
 * [com.deskhub.app.features.voice.llm.IntentCache]): o plano de uma unica
 * consulta cacheavel que o LLM resolveu, para um pedido igual depois rodar local
 * sem tocar a nuvem — agora sobrevivendo a reinicios.
 *
 * A chave e o transcript ja normalizado (minusculas, sem acento, so alfanumerico);
 * [updatedAt] serve ao teto LRU (as entradas mais antigas sao podadas).
 */
@Entity(tableName = "intent_cache")
data class IntentCacheEntity(
    @PrimaryKey val transcript: String,
    val toolName: String,
    val argumentsJson: String,
    val updatedAt: Long,
)
