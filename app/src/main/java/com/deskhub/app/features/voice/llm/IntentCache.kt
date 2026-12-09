package com.deskhub.app.features.voice.llm

import java.text.Normalizer

/**
 * Plano de uma resolucao que pode ser reaproveitada sem chamar o LLM: o nome da
 * ferramenta e os argumentos que o modelo escolheu.
 */
data class CachedPlan(val toolName: String, val argumentsJson: String)

/**
 * Cache de aprendizado (degrau 1 do "Tier 1 alimenta o Tier 0"): guarda o plano
 * que o LLM produziu para um transcript normalizado, para um pedido igual depois
 * resolver local, sem pagar o modelo.
 *
 * Deliberadamente SEGURO e estreito nesta fatia: so entra aqui plano de uma unica
 * ferramenta marcada [VoiceTool.cacheable] — isto e, consultas com argumentos de
 * enum/vazios, sem data, sem id e sem escrita. No hit o plano e RE-EXECUTADO (dado
 * sempre fresco), nunca se devolve uma resposta velha. Acoes com data/id ou
 * destrutivas nao sao cacheadas: replay delas poderia escrever errado ou em dado
 * defasado (ver spec, degrau 1). O upgrade por similaridade de embedding e a fatia 5.
 */
interface IntentCache {
    fun get(transcript: String): CachedPlan?
    fun put(transcript: String, plan: CachedPlan)
}

/**
 * Impl em memoria, com teto LRU. Vive enquanto o processo vive — num tablet de
 * mesa sempre ligado isso cobre a sessao inteira. Persistir entre reinicios fica
 * como follow-up (nao muda a interface).
 */
class InMemoryIntentCache(private val maxEntries: Int = 200) : IntentCache {

    private val entries = object : LinkedHashMap<String, CachedPlan>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedPlan>): Boolean =
            size > maxEntries
    }

    @Synchronized
    override fun get(transcript: String): CachedPlan? = entries[normalizeTranscript(transcript)]

    @Synchronized
    override fun put(transcript: String, plan: CachedPlan) {
        entries[normalizeTranscript(transcript)] = plan
    }
}

/**
 * Chave do cache: minusculas, sem acento, so letras/numeros/espaco e espacos
 * colapsados. "Marca Dentista, amanha?" e "marca dentista amanha" batem na mesma
 * entrada. Datas relativas ("amanha") continuam no texto e sao re-resolvidas na
 * re-execucao — por isso so cacheamos planos sem data embutida.
 */
fun normalizeTranscript(raw: String): String {
    val lower = raw.trim().lowercase()
    val noAccents = Normalizer.normalize(lower, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    return noAccents.replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
}
