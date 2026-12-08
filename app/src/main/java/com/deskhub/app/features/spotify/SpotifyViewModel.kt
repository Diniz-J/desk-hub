package com.deskhub.app.features.spotify

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.domain.spotify.PlaybackDevice
import com.deskhub.app.domain.spotify.PlaybackQueue
import com.deskhub.app.domain.spotify.PlaybackState
import com.deskhub.app.domain.spotify.SpotifyAuthError
import com.deskhub.app.domain.spotify.SpotifyError
import com.deskhub.app.domain.spotify.SpotifyRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Recado passageiro sobre o ultimo comando. Comando que falha em silencio e
 * indistinguivel de comando ignorado: o usuario aperta play e nada acontece.
 */
enum class SpotifyNotice { NoActiveDevice, NotAllowed, RateLimited, Failed }

/** Estado da aba Spotify. Cobre os estados de conexao e de reproducao. */
sealed interface SpotifyUiState {
    /** Build sem SPOTIFY_CLIENT_ID: nao ha OAuth possivel. */
    data object NotConfigured : SpotifyUiState

    /** [error] explica a tentativa anterior, quando houve uma. */
    data class Disconnected(val error: SpotifyAuthError? = null) : SpotifyUiState
    data object Loading : SpotifyUiState
    data object Idle : SpotifyUiState
    data object Unavailable : SpotifyUiState
    data class Active(
        val playback: PlaybackState,
        /** Progresso interpolado localmente entre consultas. */
        val progressMs: Long,
        val devices: List<PlaybackDevice>,
        val queue: PlaybackQueue,
        val notice: SpotifyNotice? = null,
    ) : SpotifyUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class SpotifyViewModel(
    private val repository: SpotifyRepository,
) : ViewModel() {

    // Pede uma reconsulta apos um comando, sem esperar o proximo poll.
    private val refreshSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val notice = MutableStateFlow<SpotifyNotice?>(null)
    private var noticeJob: Job? = null

    private val connectionFlow: Flow<SpotifyUiState> =
        if (!repository.isConfigured) {
            flowOf(SpotifyUiState.NotConfigured)
        } else {
            repository.connected.flatMapLatest { connected ->
                if (!connected) flowOf(SpotifyUiState.Disconnected()) else playbackFlow()
            }
        }

    val state: StateFlow<SpotifyUiState> =
        combine(connectionFlow, notice, repository.authError) { base, pending, authError ->
            when (base) {
                is SpotifyUiState.Active -> base.copy(notice = pending)
                // O erro vem de fora da aba (o OAuth termina no navegador),
                // entao se junta ao estado aqui em vez de dentro do fluxo.
                is SpotifyUiState.Disconnected -> SpotifyUiState.Disconnected(authError)
                else -> base
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), SpotifyUiState.Loading)

    /**
     * Emite o estado da reproducao. A rede e consultada a cada [POLL_MS], mas a
     * barra de progresso avanca localmente a cada [PROGRESS_TICK_MS] a partir do
     * ultimo snapshot - evitando requisicoes so para mover o progresso.
     *
     * Fila e dispositivos so sao buscados quando o estado base (faixa ou
     * play/pause) muda; um heartbeat a cada [HEARTBEAT_POLLS] polls cobre
     * mudancas ortogonais (ex.: usuario troca de dispositivo no meio da musica
     * pelo proprio Spotify).
     */
    private fun playbackFlow(): Flow<SpotifyUiState> = channelFlow {
        var snapshot: Snapshot = Snapshot.Pending
        var pollsSinceContext = 0

        suspend fun reload(forceContext: Boolean) {
            // Esta propria consulta conta: HEARTBEAT_POLLS = 12 significa que o
            // refetch acontece na 12a poll sem mudanca (e nao na 13a).
            val heartbeatDue = pollsSinceContext + 1 >= HEARTBEAT_POLLS
            val result = fetch(snapshot, refreshContext = forceContext || heartbeatDue)
            snapshot = result.snapshot
            pollsSinceContext = if (result.refreshedContext || snapshot !is Snapshot.Active) {
                0
            } else {
                pollsSinceContext + 1
            }
            send(snapshot.render())
        }

        send(SpotifyUiState.Loading)
        reload(forceContext = true)

        launch {
            while (isActive) {
                delay(PROGRESS_TICK_MS)
                send(snapshot.render())
            }
        }
        launch {
            while (isActive) {
                delay(POLL_MS)
                reload(forceContext = false)
            }
        }
        launch { refreshSignal.collect { reload(forceContext = true) } }

        awaitClose { }
    }

    private suspend fun fetch(previous: Snapshot, refreshContext: Boolean): FetchResult =
        coroutineScope {
            repository.getPlaybackState().fold(
                onSuccess = { playback ->
                    if (playback == null) {
                        FetchResult(Snapshot.Idle, refreshedContext = false)
                    } else {
                        val prev = previous as? Snapshot.Active
                        // Mudou a faixa ou alternou play/pause: o contexto
                        // (fila, dispositivos) provavelmente mudou tambem.
                        val baseChanged = prev == null ||
                            prev.playback.track.id != playback.track.id ||
                            prev.playback.status != playback.status
                        val shouldRefresh = refreshContext || baseChanged

                        if (shouldRefresh) {
                            val devicesDeferred = async { repository.getDevices() }
                            val queueDeferred = async { repository.getQueue() }
                            FetchResult(
                                snapshot = Snapshot.Active(
                                    playback = playback,
                                    devices = devicesDeferred.await()
                                        .getOrDefault(emptyList()),
                                    queue = queueDeferred.await()
                                        .getOrDefault(PlaybackQueue.Empty),
                                    fetchedAtMs = System.currentTimeMillis(),
                                ),
                                refreshedContext = true,
                            )
                        } else {
                            // Faixa e status iguais: reaproveita fila e
                            // dispositivos do snapshot anterior.
                            FetchResult(
                                snapshot = Snapshot.Active(
                                    playback = playback,
                                    devices = prev!!.devices,
                                    queue = prev.queue,
                                    fetchedAtMs = System.currentTimeMillis(),
                                ),
                                refreshedContext = false,
                            )
                        }
                    }
                },
                onFailure = { FetchResult(Snapshot.Unavailable, refreshedContext = false) },
            )
        }

    private data class FetchResult(val snapshot: Snapshot, val refreshedContext: Boolean)

    fun play() = command { repository.play() }
    fun pause() = command { repository.pause() }
    fun next() = command { repository.next() }
    fun previous() = command { repository.previous() }
    fun setVolume(percent: Int) = command { repository.setVolume(percent) }
    fun selectDevice(deviceId: String) = command { repository.transferPlayback(deviceId) }

    fun disconnect() {
        viewModelScope.launch { repository.disconnect() }
    }

    /** Monta a URL de autorizacao e entrega ao chamador para abrir no navegador. */
    fun connect(onUrlReady: (String) -> Unit) {
        viewModelScope.launch { onUrlReady(repository.createAuthorizationUrl()) }
    }

    private inline fun command(crossinline block: suspend () -> Result<Unit>) {
        viewModelScope.launch {
            block().onFailure { showNotice(it.toNotice()) }
            // O estado do player e eventualmente consistente: ler na hora
            // costuma devolver o estado anterior e faz a UI piscar de volta
            // (play vira pause por alguns segundos).
            delay(COMMAND_SETTLE_MS)
            refreshSignal.emit(Unit)
        }
    }

    /** Mostra o recado e o retira sozinho - nao ha gesto de dispensar na mesa. */
    private fun showNotice(value: SpotifyNotice) {
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch {
            notice.value = value
            delay(NOTICE_MS)
            notice.value = null
        }
    }

    private fun Throwable.toNotice(): SpotifyNotice = when (this) {
        is SpotifyError.NoActiveDevice -> SpotifyNotice.NoActiveDevice
        is SpotifyError.NotAllowed -> SpotifyNotice.NotAllowed
        is SpotifyError.RateLimited -> SpotifyNotice.RateLimited
        else -> SpotifyNotice.Failed
    }

    private sealed interface Snapshot {
        fun render(): SpotifyUiState

        data object Pending : Snapshot {
            override fun render() = SpotifyUiState.Loading
        }

        data object Idle : Snapshot {
            override fun render() = SpotifyUiState.Idle
        }

        data object Unavailable : Snapshot {
            override fun render() = SpotifyUiState.Unavailable
        }

        data class Active(
            val playback: PlaybackState,
            val devices: List<PlaybackDevice>,
            val queue: PlaybackQueue,
            val fetchedAtMs: Long,
        ) : Snapshot {
            override fun render(): SpotifyUiState {
                val elapsed = if (playback.isPlaying) System.currentTimeMillis() - fetchedAtMs else 0L
                val progress = (playback.progressMs + elapsed).coerceIn(0L, playback.track.durationMs)
                return SpotifyUiState.Active(playback, progress, devices, queue)
            }
        }
    }

    class Factory(private val repository: SpotifyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SpotifyViewModel(repository) as T
    }

    private companion object {
        // Aba aberta: consulta a cada 5s (sugestao do escopo). WhileSubscribed
        // ja reduz a frequencia em segundo plano (para quando ninguem observa).
        const val POLL_MS = 5_000L
        const val PROGRESS_TICK_MS = 1_000L

        // Fila e dispositivos sao re-consultados a cada HEARTBEAT_POLLS polls
        // (~60s com POLL_MS = 5s) mesmo sem mudanca na faixa ou play/pause,
        // para pegar troca de dispositivo e mudanca de fila feitas por fora.
        const val HEARTBEAT_POLLS = 12

        // Folga para o Spotify registrar o comando antes da leitura seguinte.
        const val COMMAND_SETTLE_MS = 400L
        const val NOTICE_MS = 4_000L
    }
}
