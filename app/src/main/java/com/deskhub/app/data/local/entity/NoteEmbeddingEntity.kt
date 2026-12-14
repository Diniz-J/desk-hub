package com.deskhub.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Embedding (vetor denso) do conteudo de uma nota, para a busca semantica comparar
 * por significado. E dado DERIVADO da nota: regenera a partir do conteudo quando
 * esta ausente ou defasado, entao pode ser recriado sem perda.
 *
 * O vetor vai como BLOB ([ByteArray], floats em little-endian). [noteUpdatedAt]
 * guarda o `updatedAt` da nota no momento em que o embedding foi gerado: se a nota
 * mudar depois, os valores divergem e o indexador sabe que precisa reembutir.
 *
 * Sem chave estrangeira de proposito: um embedding orfao (nota apagada) e inofensivo
 * — a busca mapeia noteId -> nota viva e simplesmente ignora o que nao resolve; o
 * indexador faz a limpeza. Evita o acoplamento estrito de schema que o Room exige
 * numa FK.
 */
@Entity(tableName = "note_embedding")
data class NoteEmbeddingEntity(
    @PrimaryKey val noteId: Long,
    val embedding: ByteArray,
    val noteUpdatedAt: Long,
) {
    // ByteArray usa identidade por padrao; equals/hashCode manuais comparam conteudo
    // para o Room e os testes tratarem dois embeddings iguais como iguais.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NoteEmbeddingEntity) return false
        return noteId == other.noteId &&
            noteUpdatedAt == other.noteUpdatedAt &&
            embedding.contentEquals(other.embedding)
    }

    override fun hashCode(): Int {
        var result = noteId.hashCode()
        result = 31 * result + embedding.contentHashCode()
        result = 31 * result + noteUpdatedAt.hashCode()
        return result
    }
}
