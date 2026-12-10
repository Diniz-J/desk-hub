package com.deskhub.app.features.voice

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Parser por regra da Fase 1: reconhece um conjunto fixo de comandos em PT-BR.
 * E deliberadamente limitado no fraseado — cobre os formatos documentados nos
 * testes e cai em [VoiceIntent.Unknown] no resto (nunca chuta uma acao). A Fase
 * 2 troca isto por um parser de LLM, mantendo a interface [IntentParser].
 *
 * Datas/horarios suportados: hoje, amanha, depois de amanha, dia da semana
 * (com "que vem"/"proxima" para a semana seguinte); horario em "15h", "15h30",
 * "15:30", "15 horas", "meio-dia", "meia-noite", "de manha/tarde/noite".
 */
class RuleIntentParser : IntentParser {

    override fun parse(transcript: String, now: LocalDateTime): VoiceIntent {
        val original = transcript.trim()
        if (original.isEmpty()) return VoiceIntent.Unknown(transcript)
        val low = original.lowercase()
        val norm = stripAccents(low)

        // Ordem importa: consultas (perguntas) antes das criacoes, e frases
        // especificas antes de palavras soltas, para desambiguar "tarefa"/"agenda".
        if (HELP.any { norm.contains(it) }) return VoiceIntent.Help

        if (WEATHER.any { norm.contains(it) }) {
            val scope = when {
                norm.contains("amanha") -> TimeScope.TOMORROW
                norm.contains("hoje") -> TimeScope.TODAY
                else -> TimeScope.NOW
            }
            return VoiceIntent.QueryWeather(scope)
        }

        if (AGENDA_QUERY.any { norm.contains(it) }) {
            val scope = when {
                norm.contains("semana") -> TimeScope.WEEK
                norm.contains("hoje") -> TimeScope.TODAY
                else -> TimeScope.NEXT
            }
            return VoiceIntent.QueryAgenda(scope)
        }

        if (TASKS_QUERY.any { norm.contains(it) }) return VoiceIntent.QueryTasks

        EVENT_TRIGGERS.firstOrNull { norm.contains(it) }?.let {
            return buildEvent(low, it, now)
        }
        TASK_TRIGGERS.firstOrNull { norm.contains(it) }?.let {
            return buildTask(low, it, now)
        }
        NOTE_TRIGGERS.firstOrNull { norm.contains(it) }?.let {
            return buildNote(low, it)
        }

        return VoiceIntent.Unknown(transcript)
    }

    private fun buildEvent(low: String, trigger: String, now: LocalDateTime): VoiceIntent {
        var rest = removeTrigger(low, trigger)
        val (date, afterDate) = extractDate(rest, now.toLocalDate())
        val (time, afterTime) = extractTime(afterDate)
        val title = cleanTitle(afterTime)
        if (title.isEmpty()) return VoiceIntent.Unknown(low)

        val day = date ?: now.toLocalDate()
        val start = when {
            time != null -> day.atTime(time)
            // Sem horario: se for hoje, proxima hora cheia; senao, 9h.
            day == now.toLocalDate() -> now.withMinute(0).withSecond(0).withNano(0).plusHours(1)
            else -> day.atTime(9, 0)
        }
        return VoiceIntent.CreateEvent(title, start, start.plusHours(1))
    }

    private fun buildTask(low: String, trigger: String, now: LocalDateTime): VoiceIntent {
        val rest = removeTrigger(low, trigger)
        val (date, afterDate) = extractDate(rest, now.toLocalDate())
        // Horario nao faz parte de uma tarefa, mas se dito deve sair do titulo.
        val (_, afterTime) = extractTime(afterDate)
        val title = cleanTitle(afterTime)
        if (title.isEmpty()) return VoiceIntent.Unknown(low)
        return VoiceIntent.CreateTask(title, date)
    }

    private fun buildNote(low: String, trigger: String): VoiceIntent {
        // Nota e texto livre: nao extrai data/hora, so remove o gatilho.
        val text = cleanTitle(removeTrigger(low, trigger))
        if (text.isEmpty()) return VoiceIntent.Unknown(low)
        return VoiceIntent.CreateNote(text)
    }

    // Remove o gatilho (primeira ocorrencia) e verbos/artigos de ligacao colados
    // a ele, para o titulo comecar no conteudo real.
    private fun removeTrigger(low: String, trigger: String): String {
        val idx = stripAccents(low).indexOf(trigger)
        val cut = if (idx >= 0) low.substring(idx + trigger.length) else low
        return cut
    }

    private fun cleanTitle(raw: String): String {
        var s = raw
        // Remove conectores soltos nas pontas, repetidamente.
        val edge = Regex("^(\\s|de|da|do|um|uma|o|a|as|os|pra|para|pro|com|que|sobre|e|no|na)\\b")
        val edgeEnd = Regex("\\b(de|da|do|pra|para|com|que|sobre|e|no|na|as)\\s*$")
        var prev: String
        do { prev = s; s = edge.replace(s.trim(), "").trim() } while (s != prev)
        do { prev = s; s = edgeEnd.replace(s.trim(), "").trim() } while (s != prev)
        s = s.replace(Regex("\\s+"), " ").trim()
        return s.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

    /** Acha a primeira referencia de data, devolve (data, texto sem o trecho). */
    private fun extractDate(text: String, today: LocalDate): Pair<LocalDate?, String> {
        for ((regex, resolver) in dateRules(today)) {
            val m = regex.find(text) ?: continue
            val date = resolver(m) ?: continue
            return date to (text.removeRange(m.range).replace(Regex("\\s+"), " "))
        }
        return null to text
    }

    /** Acha a primeira referencia de horario, devolve (hora, texto sem o trecho). */
    private fun extractTime(text: String): Pair<LocalTime?, String> {
        for ((regex, resolver) in TIME_RULES) {
            val m = regex.find(text) ?: continue
            val time = resolver(m) ?: continue
            // "as"/"às" antes do horario tambem sai.
            val cleaned = text.removeRange(m.range).replace(Regex("\\b(as|às)\\s*$|\\b(as|às)\\s+"), " ")
            return time to cleaned.replace(Regex("\\s+"), " ")
        }
        return null to text
    }

    private fun dateRules(today: LocalDate): List<Pair<Regex, (MatchResult) -> LocalDate?>> = listOf(
        Regex("depois de amanh[aã]") to { _ -> today.plusDays(2) },
        Regex("\\bamanh[aã]\\b") to { _ -> today.plusDays(1) },
        Regex("\\bhoje\\b") to { _ -> today },
        Regex("\\b(segunda|ter[cç]a|quarta|quinta|sexta|s[aá]bado|domingo)(?:-?feira)?( que vem| pr[oó]xima| pr[oó]ximo)?") to
            { m -> weekdayDate(today, m.groupValues[1], nextWeek = m.groupValues[2].isNotBlank()) },
    )

    private fun weekdayDate(today: LocalDate, word: String, nextWeek: Boolean): LocalDate {
        val target = WEEKDAYS[stripAccents(word)] ?: return today
        var ahead = (target.value - today.dayOfWeek.value + 7) % 7
        if (ahead == 0) ahead = 7 // proxima ocorrencia, nunca o proprio dia de hoje
        return today.plusDays(ahead.toLong() + if (nextWeek) 7 else 0)
    }

    private fun stripAccents(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    private companion object {
        val HELP = listOf("o que voce faz", "o que voce sabe", "ajuda", "comandos")
        val WEATHER = listOf("clima", "tempo", "temperatura", "vai chover", "la fora")
        val AGENDA_QUERY = listOf(
            "proximo evento", "proxima reuniao", "meu proximo", "minha agenda",
            "meus eventos", "o que tenho hoje", "o que tenho na agenda",
            "agenda de hoje", "eventos da semana", "agenda da semana",
        )
        val TASKS_QUERY = listOf(
            "o que tenho pra fazer", "o que tenho para fazer", "minhas tarefas",
            "tarefas pendentes", "o que esta pendente", "pendencias", "quais tarefas",
        )
        val EVENT_TRIGGERS = listOf("criar evento", "novo evento", "adicionar evento", "marcar", "agendar")
        val TASK_TRIGGERS = listOf("nova tarefa", "criar tarefa", "adicionar tarefa", "me lembra", "lembrar de")
        val NOTE_TRIGGERS = listOf("nova nota", "criar nota", "anotar", "anota", "escreve")

        val WEEKDAYS = mapOf(
            "segunda" to DayOfWeek.MONDAY,
            "terca" to DayOfWeek.TUESDAY,
            "quarta" to DayOfWeek.WEDNESDAY,
            "quinta" to DayOfWeek.THURSDAY,
            "sexta" to DayOfWeek.FRIDAY,
            "sabado" to DayOfWeek.SATURDAY,
            "domingo" to DayOfWeek.SUNDAY,
        )

        val TIME_RULES: List<Pair<Regex, (MatchResult) -> LocalTime?>> = listOf(
            Regex("\\b(\\d{1,2})[:h](\\d{2})\\b") to { m -> hm(m.groupValues[1], m.groupValues[2]) },
            Regex("\\b(\\d{1,2})\\s*h\\b") to { m -> hm(m.groupValues[1], "0") },
            Regex("\\b(\\d{1,2})\\s*horas?\\b") to { m -> hm(m.groupValues[1], "0") },
            Regex("meio[- ]dia") to { _ -> LocalTime.of(12, 0) },
            Regex("meia[- ]noite") to { _ -> LocalTime.of(0, 0) },
            Regex("(de |pela |a |à )?manh[aã]") to { _ -> LocalTime.of(9, 0) },
            Regex("(de |à |a )tarde") to { _ -> LocalTime.of(14, 0) },
            Regex("(de |à |a )noite") to { _ -> LocalTime.of(20, 0) },
        )

        fun hm(h: String, m: String): LocalTime? {
            val hour = h.toIntOrNull() ?: return null
            val min = m.toIntOrNull() ?: return null
            if (hour !in 0..23 || min !in 0..59) return null
            return LocalTime.of(hour, min)
        }
    }
}
