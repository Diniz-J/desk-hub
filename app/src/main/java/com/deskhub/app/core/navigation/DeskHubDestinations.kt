package com.deskhub.app.core.navigation

enum class DeskHubDestination(val label: String) {
    Home("Home"),
    Weather("Weather"),
    Agenda("Agenda"),
    Notes("Notes"),
    Spotify("Spotify"),
    Settings("Settings"),
    ;

    companion object {
        val order: List<DeskHubDestination> = values().toList()
    }
}
