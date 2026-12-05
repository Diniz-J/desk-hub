package com.deskhub.app

import android.app.Application
import com.deskhub.app.di.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Application entry point. Owns the single [ServiceLocator] instance so
 * every ViewModel can reach the repositories without spinning up a new
 * Room database or DataStore per screen.
 */
class DeskHubApplication : Application() {
    lateinit var serviceLocator: ServiceLocator
        private set

    // Escopo de vida da aplicacao para trabalho que precisa sobreviver a uma
    // Activity efemera - caso do redirect do OAuth do Spotify, que troca o code
    // por token enquanto a tela de redirect ja esta se encerrando.
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        serviceLocator = ServiceLocator(this)
    }
}
