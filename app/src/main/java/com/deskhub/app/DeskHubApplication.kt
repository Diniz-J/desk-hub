package com.deskhub.app

import android.app.Application
import com.deskhub.app.di.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.launchIn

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

        // Dispara a sincronizacao do Calendar na abertura e sempre que a
        // conectividade voltar (disparo oportunista). O WorkManager coalesce os
        // pedidos e so roda quando ha rede.
        serviceLocator.syncScheduler.requestSync()
        // Rede de seguranca periodica: mudancas remotas aparecem no display
        // mesmo sem nenhum gatilho oportunista.
        serviceLocator.syncScheduler.schedulePeriodicSync()
        serviceLocator.connectivityObserver.isOnline
            .distinctUntilChanged()
            .filter { online -> online }
            .onEach { serviceLocator.syncScheduler.requestSync() }
            .launchIn(applicationScope)
    }
}
