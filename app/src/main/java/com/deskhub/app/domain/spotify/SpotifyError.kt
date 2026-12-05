package com.deskhub.app.domain.spotify

/**
 * Falhas da Web API que a UI precisa diferenciar. Sem isso o chamador so
 * recebia um IOException com o codigo no texto - impossivel de tratar sem
 * parsear string.
 */
sealed class SpotifyError(message: String) : Exception(message) {

    /**
     * 404 num comando do player: o Spotify nao tem dispositivo ativo para
     * receber a ordem (NO_ACTIVE_DEVICE). E o caso mais comum no uso de mesa -
     * o tablet manda play sem nada tocando em lugar nenhum.
     */
    class NoActiveDevice : SpotifyError("Nenhum dispositivo ativo no Spotify Connect")

    /** 403: a conta ou o dispositivo nao permite a operacao (ex.: conta free). */
    class NotAllowed : SpotifyError("O Spotify nao permitiu a operacao")

    /** 429: estouro do rate limit da Web API. */
    class RateLimited : SpotifyError("Rate limit da Web API")

    /** 401 que sobreviveu a renovacao do token. */
    class Unauthorized : SpotifyError("Autorizacao invalida")

    /** Qualquer outro status fora da faixa de sucesso. */
    class Http(val code: Int) : SpotifyError("Spotify respondeu $code")

    companion object {
        fun fromHttpCode(code: Int): SpotifyError = when (code) {
            401 -> Unauthorized()
            403 -> NotAllowed()
            404 -> NoActiveDevice()
            429 -> RateLimited()
            else -> Http(code)
        }
    }
}
