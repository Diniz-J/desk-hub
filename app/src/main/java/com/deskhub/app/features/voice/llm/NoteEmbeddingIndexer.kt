package com.deskhub.app.features.voice.llm

import com.deskhub.app.data.local.dao.NoteEmbeddingDao
import com.deskhub.app.data.local.entity.NoteEmbeddingEntity
import com.deskhub.app.domain.model.Note
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Mantem o indice de embeddings das notas em dia para a busca semantica. Observa as
 * notas e, sempre que mudam, reembute as novas/alteradas e remove os orfaos. O
 * embedding e dado derivado: tudo aqui pode ser refeito a partir das notas.
 *
 * O trabalho roda em background (embutir custa ~4s por nota no tablet), fora do
 * caminho de quem salva a nota. Se o modelo ainda nao esta pronto (ou esta baixando),
 * [embed] devolve null e as notas ficam pendentes; o indexador entao retenta em
 * intervalos ate indexar todas — senao o backfill inicial nunca completaria enquanto
 * o modelo baixa. [collectLatest] cancela a retentativa quando as notas mudam de novo.
 */
class NoteEmbeddingIndexer(
    private val notes: Flow<List<Note>>,
    private val dao: NoteEmbeddingDao,
    private val embedder: Embedder,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit = {},
) {
    fun start() {
        scope.launch {
            notes.collectLatest { current ->
                var pending = reconcile(current)
                while (pending > 0) {
                    delay(RETRY_MS) // espera o modelo ficar pronto / terminar o download
                    pending = reconcile(current)
                }
            }
        }
    }

    /**
     * Reembute as notas novas ou alteradas e remove os orfaos. Devolve quantas
     * ficaram PENDENTES por o modelo nao estar pronto (para o chamador retentar).
     * Notas sem texto nao contam como pendentes. Visivel para teste.
     */
    suspend fun reconcile(current: List<Note>): Int {
        val indexed = dao.getIndexState().associate { it.noteId to it.noteUpdatedAt }
        var pending = 0
        for (note in current) {
            val updatedAt = note.updatedAt.toEpochMilli()
            if (indexed[note.id] == updatedAt) continue // ja indexada e atual
            val text = embedText(note)
            if (text.isBlank()) continue // nada a indexar
            val vec = embedder.embed(text)
            if (vec == null) {
                pending++ // modelo nao pronto: retentar depois
                continue
            }
            dao.upsert(NoteEmbeddingEntity(note.id, floatsToBytes(vec), updatedAt))
            log("indexou nota ${note.id}")
        }
        dao.deleteOrphans()
        return pending
    }

    // Titulo (quando houver) + conteudo: o que a busca compara por significado.
    private fun embedText(note: Note): String =
        listOfNotNull(note.title?.takeIf { it.isNotBlank() }, note.content)
            .joinToString("\n")
            .trim()

    private companion object {
        const val RETRY_MS = 10_000L
    }
}
