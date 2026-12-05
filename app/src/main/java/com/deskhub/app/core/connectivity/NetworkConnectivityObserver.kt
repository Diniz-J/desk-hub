package com.deskhub.app.core.connectivity

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Implementacao sobre o [ConnectivityManager] nativo. Rastreia todas as redes
 * ativas e considera o dispositivo online enquanto qualquer uma delas tiver
 * internet validada — assim a troca de Wi-Fi para dados moveis nao gera um
 * falso "offline".
 */
class NetworkConnectivityObserver(context: Context) : ConnectivityObserver {

    private val connectivityManager =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    override val isOnline: Flow<Boolean> = callbackFlow {
        // Conjunto de redes atualmente com internet validada. Mutado apenas pela
        // thread de callbacks do ConnectivityManager, que os serializa.
        val validatedNetworks = mutableSetOf<Network>()

        fun emitState() {
            trySend(validatedNetworks.isNotEmpty())
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (capabilities.hasInternet()) validatedNetworks.add(network)
                else validatedNetworks.remove(network)
                emitState()
            }

            override fun onLost(network: Network) {
                validatedNetworks.remove(network)
                emitState()
            }
        }

        // Estado inicial antes de qualquer callback.
        trySend(isCurrentlyOnline())

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        connectivityManager.registerNetworkCallback(request, callback)

        awaitClose { connectivityManager.unregisterNetworkCallback(callback) }
    }
        .conflate()
        .distinctUntilChanged()

    override fun isCurrentlyOnline(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasInternet()
    }

    private companion object {
        fun NetworkCapabilities.hasInternet(): Boolean =
            hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
