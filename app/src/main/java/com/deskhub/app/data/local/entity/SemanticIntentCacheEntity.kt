package com.deskhub.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Entrada persistida do cache SEMANTICO do assistente (ver
 * [com.deskhub.app.features.voice.llm.SemanticIntentCache]): o mesmo plano de uma
 * consulta cacheavel, mas guardado junto com o [embedding] do transcript para um
 * pedido PARECIDO depois resolver local por similaridade, nao so o identico.
 *
 * Tabela separada do [IntentCacheEntity] de proposito: o cache exato e o caminho
 * rapido e funciona sempre (sem modelo); este depende do embedder estar pronto.
 * A chave e o transcript normalizado; [updatedAt] serve ao teto LRU.
 */
@Entity(tableName = "semantic_intent_cache")
data class SemanticIntentCacheEntity(
    @PrimaryKey val transcript: String,
    val toolName: String,
    val argumentsJson: String,
    val embedding: ByteArray,
    val updatedAt: Long,
) {
    // equals/hashCode manuais: o equals gerado pelo data class compara o ByteArray
    // por referencia, o que quebraria comparacoes de valor (ex. em teste).
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SemanticIntentCacheEntity) return false
        return transcript == other.transcript &&
            toolName == other.toolName &&
            argumentsJson == other.argumentsJson &&
            embedding.contentEquals(other.embedding) &&
            updatedAt == other.updatedAt
    }

    override fun hashCode(): Int {
        var result = transcript.hashCode()
        result = 31 * result + toolName.hashCode()
        result = 31 * result + argumentsJson.hashCode()
        result = 31 * result + embedding.contentHashCode()
        result = 31 * result + updatedAt.hashCode()
        return result
    }
}
