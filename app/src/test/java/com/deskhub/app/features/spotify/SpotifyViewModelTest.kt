package com.deskhub.app.features.spotify

import com.deskhub.app.domain.spotify.PlaybackDevice
import com.deskhub.app.domain.spotify.PlaybackQueue
import com.deskhub.app.domain.spotify.PlaybackState
import com.deskhub.app.domain.spotify.PlaybackStatus
import com.deskhub.app.domain.spotify.SpotifyAuthError
import com.deskhub.app.domain.spotify.SpotifyError
import com.deskhub.app.domain.spotify.SpotifyRepository
import com.deskhub.app.domain.spotify.TrackInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Comportamentos da aba que nasceram da revisao de QA: comando que falha tem de
 * aparecer na tela, e a leitura de confirmacao nao pode ser imediata (o estado
 * do player e eventualmente consistente).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SpotifyViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `build sem client id vai direto para NotConfigured`() = runTest(dispatcher) {
        val vm = SpotifyViewModel(FakeSpotifyRepository(isConfigured = false))

        val state = vm.state.first { it != SpotifyUiState.Loading }

        assertEquals(SpotifyUiState.NotConfigured, state)
    }

    @Test
    fun `comando que falha mostra o recado e ele sai sozinho`() = runTest(dispatcher) {
        val repo = FakeSpotifyRepository(
            playback = Result.success(playing()),
            commandResult = Result.failure(SpotifyError.NoActiveDevice()),
        )
        val vm = SpotifyViewModel(repo)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        advanceTimeBy(100)
        runCurrent()
        assertTrue("estado inicial: ${vm.state.value}", vm.state.value is SpotifyUiState.Active)

        vm.play()
        advanceTimeBy(100)
        runCurrent()

        assertEquals(SpotifyNotice.NoActiveDevice, active(vm).notice)

        // Nao ha gesto de dispensar num tablet de mesa: o recado se retira.
        advanceTimeBy(4_500)
        runCurrent()
        assertNull(active(vm).notice)

        job.cancel()
    }

    @Test
    fun `a reconsulta depois do comando espera o Spotify registrar`() = runTest(dispatcher) {
        val repo = FakeSpotifyRepository(playback = Result.success(playing()))
        val vm = SpotifyViewModel(repo)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        advanceTimeBy(100)
        runCurrent()
        val readsBefore = repo.playbackReads

        vm.pause()
        runCurrent()

        // Ler na hora devolve o estado anterior e faz a UI piscar de volta.
        assertEquals("reconsultou cedo demais", readsBefore, repo.playbackReads)

        advanceTimeBy(500)
        runCurrent()
        assertEquals(readsBefore + 1, repo.playbackReads)

        job.cancel()
    }

    @Test
    fun `desconectado nao consulta a rede`() = runTest(dispatcher) {
        val repo = FakeSpotifyRepository(startConnected = false)
        val vm = SpotifyViewModel(repo)

        val state = vm.state.first { it != SpotifyUiState.Loading }

        assertEquals(SpotifyUiState.Disconnected(), state)
        assertEquals(0, repo.playbackReads)
    }

    @Test
    fun `sem mudanca na faixa ou status nao reconsulta fila e dispositivos`() =
        runTest(dispatcher) {
            val repo = FakeSpotifyRepository(playback = Result.success(playing()))
            val vm = SpotifyViewModel(repo)
            val job = launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
            advanceTimeBy(100)
            runCurrent()
            val devicesBefore = repo.deviceReads
            val queueBefore = repo.queueReads
            val playbackBefore = repo.playbackReads

            // Dois polls completos sem mudanca na faixa nem no play/pause
            // (POLL_MS = 5_000L).
            advanceTimeBy(10_100)
            runCurrent()

            assertEquals("playback deve seguir sendo consultado",
                playbackBefore + 2, repo.playbackReads)
            assertEquals("fila nao deve ser reconsultada",
                queueBefore, repo.queueReads)
            assertEquals("dispositivos nao devem ser reconsultados",
                devicesBefore, repo.deviceReads)

            job.cancel()
        }

    @Test
    fun `troca de faixa reconsulta fila e dispositivos`() = runTest(dispatcher) {
        val repo = FakeSpotifyRepository(playback = Result.success(playing(trackId = "t1")))
        val vm = SpotifyViewModel(repo)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        advanceTimeBy(100)
        runCurrent()
        val devicesBefore = repo.deviceReads
        val queueBefore = repo.queueReads

        // Spotify avanca a fila: faixa nova no proximo poll (POLL_MS = 5_000L).
        repo.playback = Result.success(playing(trackId = "t2"))
        advanceTimeBy(5_100)
        runCurrent()

        assertEquals(queueBefore + 1, repo.queueReads)
        assertEquals(devicesBefore + 1, repo.deviceReads)

        job.cancel()
    }

    @Test
    fun `alternar play e pause reconsulta fila e dispositivos`() = runTest(dispatcher) {
        val repo = FakeSpotifyRepository(playback = Result.success(playing()))
        val vm = SpotifyViewModel(repo)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        advanceTimeBy(100)
        runCurrent()
        val devicesBefore = repo.deviceReads
        val queueBefore = repo.queueReads

        repo.playback = Result.success(playing(status = PlaybackStatus.Paused))
        advanceTimeBy(5_100)
        runCurrent()

        assertEquals(queueBefore + 1, repo.queueReads)
        assertEquals(devicesBefore + 1, repo.deviceReads)

        job.cancel()
    }

    @Test
    fun `heartbeat reconsulta fila e dispositivos mesmo sem mudanca`() = runTest(dispatcher) {
        val repo = FakeSpotifyRepository(playback = Result.success(playing()))
        val vm = SpotifyViewModel(repo)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        advanceTimeBy(100)
        runCurrent()
        val devicesBefore = repo.deviceReads
        val queueBefore = repo.queueReads

        // Avanca ate completar o periodo do heartbeat (HEARTBEAT_POLLS = 12
        // polls sem mudanca, POLL_MS = 5_000L) para forcar o refetch de
        // contexto: 12 * 5_000 = 60_000.
        advanceTimeBy(60_100)
        runCurrent()

        assertEquals(queueBefore + 1, repo.queueReads)
        assertEquals(devicesBefore + 1, repo.deviceReads)

        job.cancel()
    }

    @Test
    fun `recusa no navegador aparece na aba`() = runTest(dispatcher) {
        // O OAuth termina numa Activity sem tela: antes, uma recusa deixava a
        // aba igual ao estado inicial, sem explicar nada.
        val repo = FakeSpotifyRepository(
            startConnected = false,
            authError = SpotifyAuthError.Denied,
        )
        val vm = SpotifyViewModel(repo)

        val state = vm.state.first { it != SpotifyUiState.Loading }

        assertEquals(SpotifyUiState.Disconnected(SpotifyAuthError.Denied), state)
    }

    private fun active(vm: SpotifyViewModel): SpotifyUiState.Active =
        vm.state.value as SpotifyUiState.Active

    private fun playing(
        trackId: String = "t1",
        status: PlaybackStatus = PlaybackStatus.Playing,
    ) = PlaybackState(
        track = TrackInfo(
            id = trackId,
            title = "Blinding Lights",
            artists = "The Weeknd",
            album = "After Hours",
            albumArtUrl = null,
            durationMs = 200_000,
        ),
        status = status,
        progressMs = 1_000,
        device = PlaybackDevice("d1", "PC", "Computer", 50, isActive = true, isRestricted = false),
    )
}

private class FakeSpotifyRepository(
    override val isConfigured: Boolean = true,
    startConnected: Boolean = true,
    var playback: Result<PlaybackState?> = Result.success(null),
    var commandResult: Result<Unit> = Result.success(Unit),
    authError: SpotifyAuthError? = null,
) : SpotifyRepository {

    private val connectedState = MutableStateFlow(startConnected)
    override val connected: StateFlow<Boolean> = connectedState

    private val authErrorState = MutableStateFlow(authError)
    override val authError: StateFlow<SpotifyAuthError?> = authErrorState

    var playbackReads = 0
        private set
    var deviceReads = 0
        private set
    var queueReads = 0
        private set

    override suspend fun createAuthorizationUrl(): String = "https://accounts.spotify.com/authorize"
    override suspend fun completeAuthorization(callbackUri: String): Result<Unit> = Result.success(Unit)
    override suspend fun disconnect() { connectedState.value = false }

    override suspend fun getPlaybackState(): Result<PlaybackState?> {
        playbackReads++
        return playback
    }

    override suspend fun getDevices(): Result<List<PlaybackDevice>> {
        deviceReads++
        return Result.success(emptyList())
    }

    override suspend fun getQueue(): Result<PlaybackQueue> {
        queueReads++
        return Result.success(PlaybackQueue.Empty)
    }

    override suspend fun search(query: String, limit: Int): Result<List<TrackInfo>> =
        Result.success(emptyList())
    override suspend fun playTrack(uri: String): Result<Unit> = commandResult

    override suspend fun play(): Result<Unit> = commandResult
    override suspend fun pause(): Result<Unit> = commandResult
    override suspend fun next(): Result<Unit> = commandResult
    override suspend fun previous(): Result<Unit> = commandResult
    override suspend fun setVolume(percent: Int): Result<Unit> = commandResult
    override suspend fun transferPlayback(deviceId: String): Result<Unit> = commandResult
}
