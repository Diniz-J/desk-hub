package com.deskhub.app.di

import android.content.Context
import com.deskhub.app.BuildConfig
import com.deskhub.app.core.connectivity.ConnectivityObserver
import com.deskhub.app.core.connectivity.NetworkConnectivityObserver
import androidx.room.withTransaction
import com.deskhub.app.core.database.DeskHubDatabase
import com.deskhub.app.core.database.TransactionRunner
import com.deskhub.app.core.datastore.PreferencesRepository
import com.deskhub.app.core.sync.SyncScheduler
import com.deskhub.app.data.calendar.CalendarApi
import com.deskhub.app.data.calendar.CalendarAuthInterceptor
import com.deskhub.app.data.calendar.CalendarRepositoryImpl
import com.deskhub.app.data.calendar.auth.CalendarAuthClient
import com.deskhub.app.data.calendar.sync.CalendarConflictResolver
import com.deskhub.app.data.calendar.sync.CalendarSyncEngine
import com.deskhub.app.data.calendar.sync.WorkManagerSyncScheduler
import com.deskhub.app.data.calendar.auth.CalendarConnectionStore
import com.deskhub.app.data.calendar.auth.GoogleCalendarAuthClient
import com.deskhub.app.data.llm.AssistantConfigStore
import com.deskhub.app.data.llm.OpenAiCompatLlmClient
import com.deskhub.app.data.llm.OpenAiCompatSpeechSynthesizer
import com.deskhub.app.data.llm.TavilyWebSearchClient
import com.deskhub.app.data.llm.WebSearchConfigStore
import com.deskhub.app.data.repository.EventRepositoryImpl
import com.deskhub.app.data.repository.NoteRepositoryImpl
import com.deskhub.app.data.repository.TaskRepositoryImpl
import com.deskhub.app.data.spotify.SpotifyApi
import com.deskhub.app.data.spotify.SpotifyAuthApi
import com.deskhub.app.data.spotify.SpotifyAuthInterceptor
import com.deskhub.app.data.spotify.SpotifyRateLimitInterceptor
import com.deskhub.app.data.spotify.SpotifyRepositoryImpl
import com.deskhub.app.data.spotify.SpotifyTokenAuthenticator
import com.deskhub.app.data.spotify.SpotifyTokenManager
import com.deskhub.app.data.spotify.SpotifyTokenStore
import com.deskhub.app.data.voice.AndroidEarcon
import com.deskhub.app.data.voice.AndroidSpeechInput
import com.deskhub.app.data.voice.AndroidSpeechOutput
import com.deskhub.app.data.voice.MediaPipeEmbedder
import com.deskhub.app.data.voice.RemoteSpeechOutput
import com.deskhub.app.data.voice.VoskWakeWordDetector
import com.deskhub.app.data.weather.GeocodingApi
import com.deskhub.app.features.voice.IntentExecutor
import com.deskhub.app.features.voice.RuleIntentParser
import com.deskhub.app.features.voice.VoiceAssistantViewModel
import com.deskhub.app.features.voice.llm.AssistantBrain
import com.deskhub.app.features.voice.llm.AssistantPersona
import com.deskhub.app.features.voice.llm.NoteEmbeddingIndexer
import com.deskhub.app.features.voice.llm.PersistentIntentCache
import com.deskhub.app.features.voice.llm.defaultVoiceTools
import com.deskhub.app.features.voice.llm.WebSearchClient
import com.deskhub.app.features.voice.llm.spotifyVoiceTools
import com.deskhub.app.features.voice.llm.webSearchVoiceTools
import com.deskhub.app.data.weather.WeatherApi
import com.deskhub.app.data.weather.WeatherRepositoryImpl
import com.deskhub.app.domain.repository.CalendarRepository
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.NoteRepository
import com.deskhub.app.domain.repository.TaskRepository
import com.deskhub.app.domain.spotify.SpotifyRepository
import com.deskhub.app.domain.weather.WeatherRepository
import com.deskhub.app.features.voice.llm.LlmClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import java.time.Instant
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Lightweight dependency wiring. The product is small enough that Hilt would
 * add more build and cognitive overhead than it would save. If the graph
 * grows (multiple feature modules, workers with injected deps, tests needing
 * fakes across many classes), swap this for Hilt or Koin without changing
 * any callers — they already receive their repositories by constructor.
 */
class ServiceLocator(context: Context) {
    private val appContext: Context = context.applicationContext

    val database: DeskHubDatabase = DeskHubDatabase.build(context)

    // Escopo de background para trabalho que sobrevive a uma tela especifica (ex.
    // o write-through do cache de intents). SupervisorJob: a falha de um job nao
    // derruba os outros.
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val preferencesRepository: PreferencesRepository = PreferencesRepository(context)

    val connectivityObserver: ConnectivityObserver = NetworkConnectivityObserver(context)

    // Autorizacao da conta Google para o Calendar (Google Identity Services).
    val calendarAuthClient: CalendarAuthClient =
        GoogleCalendarAuthClient(context, CalendarConnectionStore(context))

    // Dispara a sincronizacao do Calendar (push da fila) via WorkManager.
    val syncScheduler: SyncScheduler = WorkManagerSyncScheduler(context)

    val noteRepository: NoteRepository = NoteRepositoryImpl(database.noteDao())
    val taskRepository: TaskRepository = TaskRepositoryImpl(database.taskDao())
    // Atomicidade (evento + operacao pendente) sobre a transacao do Room.
    private val transactionRunner = object : TransactionRunner {
        override suspend fun <T> invoke(block: suspend () -> T): T = database.withTransaction(block)
    }
    val eventRepository: EventRepository = EventRepositoryImpl(
        database.eventDao(),
        database.pendingOperationDao(),
        transactionRunner,
        syncScheduler,
    )

    // Clima (Open-Meteo). JSON tolerante a campos novos/ausentes da API.
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonConverter = json.asConverterFactory("application/json".toMediaType())

    // Cliente REST da Google Calendar API v3. OkHttp proprio injeta o Bearer da
    // conta Google (o interceptor peek o token a cada chamada) e reusa o
    // jsonConverter. Ainda nao consumido por repositorio — o CRUD local-first e
    // o sync vem nas proximas etapas.
    val calendarApi: CalendarApi = Retrofit.Builder()
        .baseUrl(GOOGLE_CALENDAR_BASE_URL)
        .client(
            OkHttpClient.Builder()
                .addInterceptor(CalendarAuthInterceptor(calendarAuthClient))
                .build(),
        )
        .addConverterFactory(jsonConverter)
        .build()
        .create(CalendarApi::class.java)

    // Calendarios da conta e a escolha de quais sincronizar (tela de selecao + motor).
    val calendarRepository: CalendarRepository = CalendarRepositoryImpl(
        calendarApi,
        database.calendarDao(),
        calendarAuthClient,
    )

    // Nucleo do push da fila de sincronizacao, consumido pelo CalendarSyncWorker.
    val calendarSyncEngine: CalendarSyncEngine = CalendarSyncEngine(
        calendarApi,
        database.eventDao(),
        database.pendingOperationDao(),
        calendarAuthClient,
        preferencesRepository,
        calendarRepository,
    )

    // Resolucao manual de conflitos (acionada pela UI de Settings).
    val calendarConflictResolver: CalendarConflictResolver = CalendarConflictResolver(
        calendarApi,
        database.eventDao(),
        database.pendingOperationDao(),
        syncScheduler,
    )

    private val weatherApi: WeatherApi = Retrofit.Builder()
        .baseUrl(WeatherApi.BASE_URL)
        .addConverterFactory(jsonConverter)
        .build()
        .create(WeatherApi::class.java)

    private val geocodingApi: GeocodingApi = Retrofit.Builder()
        .baseUrl(GeocodingApi.BASE_URL)
        .addConverterFactory(jsonConverter)
        .build()
        .create(GeocodingApi::class.java)

    val weatherRepository: WeatherRepository =
        WeatherRepositoryImpl(weatherApi, geocodingApi, database.weatherDao(), json)

    // Voz: STT/TTS do Android + Tier 0 (parser/executor por regra, offline) e o
    // cerebro LLM (Tier 1) por cima dos mesmos repositories. Lazy porque referencia
    // o llmClient/assistantConfigStore declarados adiante e para nao montar nada no
    // cold start — so quando a Home pede o microfone.
    val voiceAssistantFactory: VoiceAssistantViewModel.Factory by lazy {
        // Busca semantica (RAG) sobre as notas. Constroi o embedder on-device (dispara
        // o download do modelo so agora, no 1o uso de voz, nao no cold start) e inicia
        // o indexador, que mantem o indice de embeddings em dia em background. O mesmo
        // embedder e compartilhado com a tool de busca semantica.
        val embedder = MediaPipeEmbedder(appContext, llmOkHttp)
        NoteEmbeddingIndexer(
            notes = noteRepository.observeAll(),
            dao = database.noteEmbeddingDao(),
            embedder = embedder,
            scope = backgroundScope,
            log = { android.util.Log.i("SemanticSearch", it) },
        ).start()

        VoiceAssistantViewModel.Factory(
            speechInput = AndroidSpeechInput(appContext),
            // Voz neural (TTS via modelo de audio BYOK) quando o assistente esta
            // configurado; cai no TTS do Android se nao, ou se a sintese falhar.
            speechOutput = RemoteSpeechOutput(
                loadConfig = assistantConfigStore::load,
                synthesizer = OpenAiCompatSpeechSynthesizer(
                    llmOkHttp,
                    llmJson,
                    log = { msg, t -> android.util.Log.w("TtsSynth", msg, t) },
                ),
                fallback = AndroidSpeechOutput(appContext),
            ),
            parser = RuleIntentParser(),
            executor = IntentExecutor(eventRepository, taskRepository, noteRepository, weatherRepository),
            brain = AssistantBrain(
                llmClient = llmClient,
                loadConfig = assistantConfigStore::load,
                tools = defaultVoiceTools(
                    eventRepository,
                    taskRepository,
                    noteRepository,
                    weatherRepository,
                    embedder = embedder,
                    noteEmbeddingDao = database.noteEmbeddingDao(),
                ) + spotifyVoiceTools(spotifyRepository) +
                    webSearchVoiceTools(webSearchClient, webSearchConfigStore::load),
                loadPersona = {
                    val prefs = preferencesRepository.assistantPreferences.first()
                    AssistantPersona(userName = prefs.userName, assistantName = prefs.assistantName)
                },
                cache = PersistentIntentCache(database.intentCacheDao(), backgroundScope),
            ),
            // Wake word real: Vosk offline, modelo PT baixado no 1o uso. A frase vem das
            // preferencias do board (vazia cai no padrao do detector).
            wakeDetector = VoskWakeWordDetector(
                context = appContext,
                okHttp = llmOkHttp,
                phrase = { runBlocking { preferencesRepository.assistantPreferences.first().wakeWord } },
            ),
            // Blip de confirmacao ao reconhecer a frase-gatilho.
            earcon = AndroidEarcon(),
            // Lembrete falado: observa os eventos futuros e o toggle do board.
            upcomingEvents = eventRepository.observeUpcoming(Instant.now()),
            remindersEnabled = preferencesRepository.assistantPreferences.map { it.spokenRemindersEnabled },
        )
    }

    // Spotify. Dois Retrofit: o de auth (accounts.spotify.com) nao leva
    // interceptor, para o refresh nao recair sobre si mesmo; o da Web API leva
    // o Bearer, o refresh reativo (401) e o respeito ao rate limit (429).
    private val spotifyAuthApi: SpotifyAuthApi = Retrofit.Builder()
        .baseUrl(SpotifyAuthApi.BASE_URL)
        .addConverterFactory(jsonConverter)
        .build()
        .create(SpotifyAuthApi::class.java)

    // EncryptedSharedPreferences abre o Android Keystore na criacao - trabalho
    // de verdade, que nao precisa acontecer no cold start. O grafo do Spotify
    // fica preguicoso: so monta quando a aba (ou o redirect do OAuth) pede.
    private val spotifyTokenStore by lazy { SpotifyTokenStore(appContext) }

    private val spotifyTokenManager by lazy {
        SpotifyTokenManager(spotifyTokenStore, spotifyAuthApi, BuildConfig.SPOTIFY_CLIENT_ID)
    }

    private val spotifyOkHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(SpotifyAuthInterceptor(spotifyTokenManager))
            .addInterceptor(SpotifyRateLimitInterceptor())
            .authenticator(SpotifyTokenAuthenticator(spotifyTokenManager))
            .build()
    }

    private val spotifyApi: SpotifyApi by lazy {
        Retrofit.Builder()
            .baseUrl(SpotifyApi.BASE_URL)
            .client(spotifyOkHttp)
            .addConverterFactory(jsonConverter)
            .build()
            .create(SpotifyApi::class.java)
    }

    val spotifyRepository: SpotifyRepository by lazy {
        SpotifyRepositoryImpl(
            api = spotifyApi,
            authApi = spotifyAuthApi,
            tokenManager = spotifyTokenManager,
            storage = spotifyTokenStore,
            clientId = BuildConfig.SPOTIFY_CLIENT_ID,
            redirectUri = BuildConfig.SPOTIFY_REDIRECT_URI,
        )
    }

    // Assistente avancado (Fase 2). Config BYOK cifrada e cliente OpenAI-compat.
    // Preguicoso: so monta quando a tela de Settings ou o cerebro de voz pede, e
    // o store abre o Keystore (trabalho que nao pertence ao cold start).
    val assistantConfigStore: AssistantConfigStore by lazy { AssistantConfigStore(appContext) }

    // encodeDefaults=true para mandar "type":"function" nas tools; explicitNulls=
    // false para omitir campos nulos. Separado do [json] do resto (que nao quer
    // encodeDefaults).
    private val llmJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    // Timeouts folgados: uma volta de LLM (ainda mais com tool-calling na fatia 2)
    // pode levar dezenas de segundos.
    private val llmOkHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .build()
    }

    val llmClient: LlmClient by lazy { OpenAiCompatLlmClient(llmOkHttp, llmJson) }

    // Busca na web (ferramenta nossa). Chave BYOK cifrada (Tavily; a URL e fixa) e
    // cliente OkHttp reusando o mesmo pool/timeouts do LLM. Preguicoso: so monta
    // quando a tela de Settings ou o cerebro de voz pede.
    val webSearchConfigStore: WebSearchConfigStore by lazy { WebSearchConfigStore(appContext) }
    val webSearchClient: WebSearchClient by lazy { TavilyWebSearchClient(llmOkHttp, llmJson) }

    private companion object {
        const val GOOGLE_CALENDAR_BASE_URL = "https://www.googleapis.com/calendar/v3/"
    }
}
