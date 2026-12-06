package com.deskhub.app.core.sync

/**
 * Dispara a sincronizacao do Calendar de forma oportunista. A implementacao real
 * usa WorkManager; a interface mantem o repositorio (que pede sync apos cada
 * mutacao local) desacoplado do Android e testavel em JVM.
 */
interface SyncScheduler {
    /** Pede uma passada de sincronizacao assim que houver conectividade. */
    fun requestSync()

    /**
     * Agenda uma passada recorrente, como rede de seguranca para mudancas
     * remotas que nenhum gatilho oportunista capturaria (ex.: evento criado em
     * outro dispositivo com o DeskHub so exibindo). Idempotente: reagendar nao
     * recria o trabalho ja existente.
     */
    fun schedulePeriodicSync()
}
