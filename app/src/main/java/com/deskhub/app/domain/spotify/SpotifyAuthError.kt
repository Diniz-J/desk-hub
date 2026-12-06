package com.deskhub.app.domain.spotify

/**
 * Por que a autorizacao nao foi concluida. O fluxo do OAuth acontece no
 * navegador e volta por uma Activity sem tela: sem isso, uma recusa deixava a
 * aba exatamente como estava antes, sem dizer nada ao usuario.
 *
 * Nao existe valor para "state nao confere": aquele callback nao e do fluxo
 * desta instalacao, e a Activity de redirect e exported - qualquer app poderia
 * disparar um e escrever na tela do usuario.
 */
enum class SpotifyAuthError {
    /** O usuario recusou na pagina do Spotify (error=access_denied). */
    Denied,

    /** A troca do code por token falhou: rede, client id errado, code expirado. */
    ExchangeFailed,
}
