package com.deskhub.app.features.spotify

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.deskhub.app.DeskHubApplication
import com.deskhub.app.MainActivity
import kotlinx.coroutines.launch

/**
 * Recebe o redirect do OAuth do Spotify (deskhub://spotify-callback?...). Troca
 * o code por tokens no escopo da aplicacao - que sobrevive a esta Activity - e
 * volta para a tela principal. Fica isolada da navegacao normal: e apenas a
 * ponta que captura o Intent do navegador.
 */
class SpotifyAuthRedirectActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleRedirect(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleRedirect(intent)
    }

    private fun handleRedirect(intent: Intent?) {
        val callback = intent?.data?.toString()
        val app = application as DeskHubApplication
        if (callback != null) {
            // Dispara no escopo da aplicacao: o resultado atualiza o estado de
            // conexao do repositorio e a aba Spotify reage sozinha.
            app.applicationScope.launch {
                app.serviceLocator.spotifyRepository.completeAuthorization(callback)
            }
        }
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
