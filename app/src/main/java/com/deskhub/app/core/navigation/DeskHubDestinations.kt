package com.deskhub.app.core.navigation

// A ordem de declaracao e a ordem das paginas no pager (via [order]). O board do
// assistente abre a esquerda de tudo, o Spotify fica a esquerda da Home; a Home
// segue sendo a pagina inicial (ver AppScaffold).
enum class DeskHubDestination(val label: String) {
    Assistant("Assistant"),
    Spotify("Spotify"),
    Home("Home"),
    Weather("Weather"),
    Agenda("Agenda"),
    Notes("Notes"),
    Settings("Settings"),
    ;

    companion object {
        val order: List<DeskHubDestination> = values().toList()
    }
}
