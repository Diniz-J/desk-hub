package com.deskhub.app.features

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deskhub.app.core.design.ConfirmDialog
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.core.navigation.DeskHubDestination
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.features.agenda.AgendaScreen
import com.deskhub.app.features.assistant.AssistantScreen
import com.deskhub.app.features.voice.VoiceAssistantViewModel
import com.deskhub.app.features.home.HomeScreen
import com.deskhub.app.features.notes.NotesScreen
import com.deskhub.app.features.settings.SettingsScreen
import com.deskhub.app.features.spotify.SpotifyScreen
import com.deskhub.app.features.weather.WeatherScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The root shell that owns navigation. A [HorizontalPager] gives the tablet
 * a swipe-first feel — no bottom bar fighting for space on a landscape
 * screen — and a compact dot indicator under it doubles as a tap target.
 *
 * Each page delegates to a feature-specific composable. For now every
 * destination renders a placeholder; the real screens land in the next
 * commits, each replacing its placeholder in isolation.
 */
@Composable
fun AppScaffold(serviceLocator: ServiceLocator, modifier: Modifier = Modifier) {
    val destinations = remember { DeskHubDestination.order }
    // Abre sempre na Home, independente da posicao dela no pager (o Spotify ficou
    // a esquerda dela).
    val homePage = remember { destinations.indexOf(DeskHubDestination.Home) }
    val pagerState = rememberPagerState(initialPage = homePage, pageCount = { destinations.size })
    val scope = rememberCoroutineScope()

    // A navegacao comeca "dormindo": o indicador fica oculto e o swipe
    // travado ate um toque acordar a tela. Isso evita trocar de pagina sem
    // querer enquanto o dashboard fica parado na mesa. Cada toque reinicia a
    // contagem e, apos IDLE_TIMEOUT_MS sem interacao, volta ao estado idle.
    var awake by remember { mutableStateOf(false) }
    var poke by remember { mutableIntStateOf(0) }

    LaunchedEffect(poke) {
        if (poke > 0) {
            awake = true
            delay(IDLE_TIMEOUT_MS)
            awake = false
        }
    }

    // O simbolo de voz segue o mesmo toque, mas com janela propria (mais longa):
    // aparece ao tocar e some sozinho apos VOICE_TIMEOUT_MS parado.
    var voiceVisible by remember { mutableStateOf(false) }
    LaunchedEffect(poke) {
        if (poke > 0) {
            voiceVisible = true
            delay(VOICE_TIMEOUT_MS)
            voiceVisible = false
        }
    }

    // Tap-to-talk pode ser desligado nas config do assistente (preparando a wake
    // word): desligado, o simbolo de voz da Home nao aparece.
    val tapToTalkEnabled by remember(serviceLocator) {
        serviceLocator.preferencesRepository.assistantPreferences.map { it.tapToTalkEnabled }
    }.collectAsState(initial = true)

    // Instancia unica do VM de voz, compartilhada por todas as paginas (o pager usa o
    // ViewModelStoreOwner da Activity). Serve ao board, ao dialog de confirmacao e a
    // escuta por wake word abaixo.
    val voiceVm: VoiceAssistantViewModel = viewModel(factory = serviceLocator.voiceAssistantFactory)

    // Wake word: quando ligada nas config, o VM escuta a frase-gatilho e dispara o ciclo
    // sozinho (hoje com detector no-op; o engine real entra numa fatia seguinte). Enquanto
    // o scaffold esta em tela; sai de cena -> solta o microfone.
    val wakeWordEnabled by remember(serviceLocator) {
        serviceLocator.preferencesRepository.assistantPreferences.map { it.wakeWordEnabled }
    }.collectAsState(initial = false)
    LaunchedEffect(wakeWordEnabled) {
        if (wakeWordEnabled) voiceVm.startWakeWord() else voiceVm.stopWakeWord()
    }
    DisposableEffect(Unit) {
        onDispose { voiceVm.stopWakeWord() }
    }
    // Lembrete falado: inicia uma vez (idempotente). O toggle do board liga/desliga
    // a fala em si; o observador apenas fica de prontidao.
    LaunchedEffect(Unit) { voiceVm.startProactiveReminders() }

    val indicatorAlpha by animateFloatAsState(
        targetValue = if (awake) 1f else 0f,
        label = "indicatorAlpha",
    )

    Column(
        modifier = modifier.pointerInput(Unit) {
            // Observa o primeiro toque de cada gesto sem consumi-lo, para
            // acordar a tela deixando o toque seguir para o conteudo.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                poke++
            }
        },
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            userScrollEnabled = awake,
        ) { page ->
            when (destinations[page]) {
                DeskHubDestination.Assistant -> AssistantScreen(serviceLocator)
                DeskHubDestination.Home ->
                    HomeScreen(serviceLocator, voiceButtonVisible = voiceVisible && tapToTalkEnabled)
                DeskHubDestination.Weather -> WeatherScreen(serviceLocator)
                DeskHubDestination.Agenda -> AgendaScreen(serviceLocator)
                DeskHubDestination.Notes -> NotesScreen(serviceLocator)
                DeskHubDestination.Spotify -> SpotifyScreen(serviceLocator)
                DeskHubDestination.Settings -> SettingsScreen(serviceLocator)
            }
        }
        PageIndicator(
            count = destinations.size,
            current = pagerState.currentPage,
            labels = destinations.map { it.label },
            interactive = awake,
            onLabelClick = { index ->
                scope.launch { pagerState.animateScrollToPage(index) }
            },
            modifier = Modifier.alpha(indicatorAlpha),
        )
    }

    // Confirmacao de acao destrutiva do cerebro de voz, no nivel do scaffold: o pedido
    // pode vir da Home ou do board do assistente, entao o dialog vive aqui (sobre a
    // instancia unica de [voiceVm] declarada acima).
    val pendingConfirmation by voiceVm.pendingConfirmation.collectAsStateWithLifecycle()
    pendingConfirmation?.let { request ->
        ConfirmDialog(
            title = request.title,
            message = request.message,
            confirmLabel = request.confirmLabel,
            onConfirm = { voiceVm.onConfirmationResult(true) },
            onDismiss = { voiceVm.onConfirmationResult(false) },
        )
    }
}

private const val IDLE_TIMEOUT_MS = 6_000L
private const val VOICE_TIMEOUT_MS = 15_000L

@Composable
private fun PageIndicator(
    count: Int,
    current: Int,
    labels: List<String>,
    interactive: Boolean,
    onLabelClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DeskHubTheme.colors
    val spacing = DeskHubTheme.spacing
    val typography = DeskHubTheme.typography

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = spacing.lg, top = spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(count) { i ->
                val active = i == current
                Box(
                    modifier = Modifier
                        .size(if (active) 10.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (active) colors.accent else colors.divider)
                        .clickable(enabled = interactive) { onLabelClick(i) },
                )
            }
        }
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = labels[current],
            style = typography.label,
            color = colors.textMuted,
            modifier = Modifier.alpha(0.85f),
        )
    }
}
