package com.deskhub.app.features.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConfirmationSpeechTest {

    @Test fun `sim confirma`() = assertEquals(true, parseYesNo("sim"))

    @Test fun `variacoes de sim confirmam`() {
        listOf("isso", "pode confirmar", "claro", "ok", "beleza", "exato").forEach {
            assertEquals("'$it' deveria confirmar", true, parseYesNo(it))
        }
    }

    @Test fun `nao nega ignorando acento e maiuscula`() {
        listOf("não", "NAO", "Não", "cancela", "deixa pra la", "esquece").forEach {
            assertEquals("'$it' deveria negar", false, parseYesNo(it))
        }
    }

    @Test fun `melhor nao nega`() = assertEquals(false, parseYesNo("melhor não"))

    @Test fun `fala sem sim nem nao fica indefinida`() {
        assertNull(parseYesNo("talvez mais tarde"))
        assertNull(parseYesNo(""))
    }

    @Test fun `fala ambigua com os dois lados fica indefinida`() =
        assertNull(parseYesNo("pode cancelar"))
}
