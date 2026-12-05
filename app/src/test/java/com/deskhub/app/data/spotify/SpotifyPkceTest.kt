package com.deskhub.app.data.spotify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyPkceTest {

    @Test
    fun `code challenge bate com o vetor do RFC 7636`() {
        // Apendice B da RFC 7636: verifier conhecido -> challenge conhecido.
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expected = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"

        assertEquals(expected, SpotifyPkce.codeChallenge(verifier))
    }

    @Test
    fun `verifier fica no tamanho permitido e e url-safe`() {
        val verifier = SpotifyPkce.generateCodeVerifier()
        assertTrue("tamanho ${verifier.length}", verifier.length in 43..128)
        // Base64 URL-safe sem padding: nada de +, / ou =.
        assertTrue(verifier.none { it == '+' || it == '/' || it == '=' })
    }

    @Test
    fun `verifiers sucessivos sao diferentes`() {
        assertNotEquals(SpotifyPkce.generateCodeVerifier(), SpotifyPkce.generateCodeVerifier())
    }

    @Test
    fun `authorization url carrega os parametros do PKCE`() {
        val url = SpotifyPkce.authorizationUrl(
            clientId = "abc123",
            redirectUri = "deskhub://spotify-callback",
            scopes = listOf("user-read-playback-state", "user-modify-playback-state"),
            codeChallenge = "challenge",
            state = "state123",
        )
        assertTrue(url.startsWith(SpotifyAuthApi.AUTHORIZE_URL))
        assertTrue(url.contains("client_id=abc123"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("code_challenge=challenge"))
        assertTrue(url.contains("state=state123"))
        assertTrue(url.contains("response_type=code"))
    }
}
