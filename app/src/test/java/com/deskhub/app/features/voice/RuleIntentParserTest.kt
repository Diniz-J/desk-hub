package com.deskhub.app.features.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class RuleIntentParserTest {

    private val parser = RuleIntentParser()

    // Terca-feira, 10:00. Ancora fixa para datas relativas.
    private val now = LocalDateTime.of(2026, 12, 8, 10, 0)

    private fun parse(text: String) = parser.parse(text, now)

    @Test
    fun `pedido de ajuda`() {
        assertTrue(parse("o que você faz") is VoiceIntent.Help)
        assertTrue(parse("me ajuda") is VoiceIntent.Help)
    }

    @Test
    fun `consulta de clima agora e hoje`() {
        assertEquals(VoiceIntent.QueryWeather(TimeScope.NOW), parse("como está o tempo"))
        assertEquals(VoiceIntent.QueryWeather(TimeScope.TODAY), parse("qual o clima hoje"))
    }

    @Test
    fun `consulta de clima amanha`() {
        assertEquals(VoiceIntent.QueryWeather(TimeScope.TOMORROW), parse("vai chover amanhã"))
        assertEquals(VoiceIntent.QueryWeather(TimeScope.TOMORROW), parse("como vai estar o tempo amanhã"))
    }

    @Test
    fun `consulta de agenda por recorte`() {
        assertEquals(VoiceIntent.QueryAgenda(TimeScope.NEXT), parse("qual meu próximo evento"))
        assertEquals(VoiceIntent.QueryAgenda(TimeScope.TODAY), parse("o que tenho hoje"))
        assertEquals(VoiceIntent.QueryAgenda(TimeScope.WEEK), parse("eventos da semana"))
    }

    @Test
    fun `consulta de tarefas pendentes`() {
        assertEquals(VoiceIntent.QueryTasks, parse("minhas tarefas"))
        assertEquals(VoiceIntent.QueryTasks, parse("o que tenho pra fazer"))
    }

    @Test
    fun `criar evento com data e hora extrai titulo limpo`() {
        val intent = parse("criar evento amanhã às 15h reunião") as VoiceIntent.CreateEvent
        assertEquals("Reunião", intent.title)
        assertEquals(LocalDateTime.of(2026, 12, 9, 15, 0), intent.start)
        assertEquals(LocalDateTime.of(2026, 12, 9, 16, 0), intent.end)
    }

    @Test
    fun `criar evento so com hora usa hoje`() {
        val intent = parse("marcar reunião às 16h30") as VoiceIntent.CreateEvent
        assertEquals("Reunião", intent.title)
        assertEquals(LocalDateTime.of(2026, 12, 8, 16, 30), intent.start)
    }

    @Test
    fun `criar evento com dia da semana sem hora usa 9h`() {
        // De terca (08/12), a proxima sexta e 11/12.
        val intent = parse("novo evento sexta dentista") as VoiceIntent.CreateEvent
        assertEquals("Dentista", intent.title)
        assertEquals(LocalDateTime.of(2026, 12, 11, 9, 0), intent.start)
    }

    @Test
    fun `criar evento sem data nem hora usa proxima hora cheia de hoje`() {
        val intent = parse("criar evento reunião") as VoiceIntent.CreateEvent
        assertEquals("Reunião", intent.title)
        assertEquals(LocalDateTime.of(2026, 12, 8, 11, 0), intent.start)
    }

    @Test
    fun `depois de amanha resolve dois dias a frente`() {
        val intent = parse("criar evento depois de amanhã almoço") as VoiceIntent.CreateEvent
        assertEquals("Almoço", intent.title)
        assertEquals(LocalDate.of(2026, 12, 10), intent.start.toLocalDate())
    }

    @Test
    fun `dia da semana que vem pula para a semana seguinte`() {
        val intent = parse("marcar sexta que vem consulta") as VoiceIntent.CreateEvent
        assertEquals("Consulta", intent.title)
        assertEquals(LocalDate.of(2026, 12, 18), intent.start.toLocalDate())
    }

    @Test
    fun `criar tarefa com e sem prazo`() {
        val comPrazo = parse("nova tarefa pagar aluguel sexta") as VoiceIntent.CreateTask
        assertEquals("Pagar aluguel", comPrazo.title)
        assertEquals(LocalDate.of(2026, 12, 11), comPrazo.dueDate)

        val semPrazo = parse("criar tarefa estudar kotlin") as VoiceIntent.CreateTask
        assertEquals("Estudar kotlin", semPrazo.title)
        assertEquals(null, semPrazo.dueDate)
    }

    @Test
    fun `criar nota mantem o texto livre sem extrair data`() {
        val curta = parse("anota comprar café") as VoiceIntent.CreateNote
        assertEquals("Comprar café", curta.text)

        val comData = parse("anota ligar pro dentista amanhã") as VoiceIntent.CreateNote
        assertEquals("Ligar pro dentista amanhã", comData.text)
    }

    @Test
    fun `hora em formatos variados`() {
        assertEquals(LocalTime.of(9, 0), (parse("marcar café de manhã") as VoiceIntent.CreateEvent).start.toLocalTime())
        assertEquals(LocalTime.of(12, 0), (parse("marcar almoço meio-dia") as VoiceIntent.CreateEvent).start.toLocalTime())
        assertEquals(LocalTime.of(14, 0), (parse("marcar reunião à tarde") as VoiceIntent.CreateEvent).start.toLocalTime())
        assertEquals(LocalTime.of(20, 0), (parse("marcar jantar à noite") as VoiceIntent.CreateEvent).start.toLocalTime())
        assertEquals(LocalTime.of(9, 30), (parse("marcar standup às 9h30") as VoiceIntent.CreateEvent).start.toLocalTime())
    }

    @Test
    fun `fala nao reconhecida vira Unknown`() {
        assertTrue(parse("toca uma música") is VoiceIntent.Unknown)
        assertTrue(parse("") is VoiceIntent.Unknown)
        // Gatilho sem conteudo nao cria item vazio.
        assertTrue(parse("criar evento") is VoiceIntent.Unknown)
    }
}
