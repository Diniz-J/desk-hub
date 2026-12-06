package com.deskhub.app.core.sync

/**
 * Dispara a sincronizacao do Calendar de forma oportunista. A implementacao real
 * usa WorkManager; a interface mantem o repositorio (que pede sync apos cada
 * mutacao local) desacoplado do Android e testavel em JVM.
 */
interface SyncScheduler {
    /** Pede uma passada de sincronizacao assim que houver conectividade. */
    fun requestSync()
}
