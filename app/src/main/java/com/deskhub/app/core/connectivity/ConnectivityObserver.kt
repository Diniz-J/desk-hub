package com.deskhub.app.core.connectivity

import kotlinx.coroutines.flow.Flow

/**
 * Observa a disponibilidade real de internet do dispositivo. "Online" significa
 * uma rede com internet validada (NET_CAPABILITY_VALIDATED), nao apenas um
 * Wi-Fi conectado sem saida para a internet.
 */
interface ConnectivityObserver {
    /** Emite true/false a cada mudanca de conectividade; util para a UI e para disparos oportunistas. */
    val isOnline: Flow<Boolean>

    /** Leitura sincrona do estado atual, util para checagem rapida dentro de um worker. */
    fun isCurrentlyOnline(): Boolean
}
