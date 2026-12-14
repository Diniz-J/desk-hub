package com.deskhub.app.features.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.features.voice.VoiceAssistantViewModel
import com.deskhub.app.features.voice.VoiceMicButton
import com.deskhub.app.features.voice.VoiceState
import com.deskhub.app.features.voice.wakeword.WakeWordStatus

@Composable
fun AssistantScreen(serviceLocator: ServiceLocator, modifier: Modifier = Modifier) {
    val boardVm: AssistantBoardViewModel = viewModel(
        factory = AssistantBoardViewModel.Factory(
            serviceLocator.preferencesRepository,
            serviceLocator.assistantConfigStore,
        ),
    )
    val ui by boardVm.state.collectAsStateWithLifecycle()

    // Mesma instancia do VoiceAssistantViewModel da Home (o pager compartilha o
    // ViewModelStoreOwner da Activity), entao o visualizador e as metricas refletem
    // a atividade real de voz, venha o comando da Home ou daqui.
    val voiceVm: VoiceAssistantViewModel = viewModel(factory = serviceLocator.voiceAssistantFactory)
    val voiceState by voiceVm.state.collectAsStateWithLifecycle()
    val lastCommand by voiceVm.lastCommand.collectAsStateWithLifecycle()
    val lastResponse by voiceVm.lastMessage.collectAsStateWithLifecycle()
    val wakeStatus by voiceVm.wakeWordStatus.collectAsStateWithLifecycle()

    val context = androidx.compose.ui.platform.LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) voiceVm.onMicTap() }
    val onMicTap: () -> Unit = {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) voiceVm.onMicTap() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    AssistantBoard(
        ui = ui,
        voiceState = voiceState,
        wakeStatus = wakeStatus,
        lastCommand = lastCommand,
        lastResponse = lastResponse,
        onMicTap = onMicTap,
        onTapToTalk = boardVm::setTapToTalk,
        onUserName = boardVm::setUserName,
        onAssistantName = boardVm::setAssistantName,
        onWakeWord = boardVm::setWakeWord,
        onWakeWordEnabled = boardVm::setWakeWordEnabled,
        onSpokenReminders = boardVm::setSpokenReminders,
        onNeuralVoice = boardVm::setNeuralVoice,
        modifier = modifier,
    )
}

@Composable
fun AssistantBoard(
    ui: AssistantBoardUiState,
    modifier: Modifier = Modifier,
    voiceState: VoiceState = VoiceState.IDLE,
    wakeStatus: WakeWordStatus = WakeWordStatus.OFF,
    lastCommand: String? = null,
    lastResponse: String? = null,
    onMicTap: () -> Unit = {},
    onTapToTalk: (Boolean) -> Unit = {},
    onUserName: (String) -> Unit = {},
    onAssistantName: (String) -> Unit = {},
    onWakeWord: (String) -> Unit = {},
    onWakeWordEnabled: (Boolean) -> Unit = {},
    onSpokenReminders: (Boolean) -> Unit = {},
    onNeuralVoice: (Boolean) -> Unit = {},
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
        horizontalArrangement = Arrangement.spacedBy(spacing.xl),
    ) {
        // Lado esquerdo: o visualizador (ondas por estado) como peca central.
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = ui.prefs.assistantName.ifBlank { "Assistente" },
                style = typography.headline,
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(spacing.xl))
            VoiceMicButton(state = voiceState, onClick = onMicTap, diameter = 220.dp)
            Spacer(Modifier.height(spacing.xl))
            Text(
                text = statusLabel(voiceState, ui.prefs),
                style = typography.body,
                color = colors.textSecondary,
            )
        }

        // Lado direito: metricas ao vivo + configuracao.
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
        ) {
            BoardSectionLabel("Status")
            MetricRow("Modelo", if (ui.configured) "Conectado" else "Nao configurado")
            MetricRow("Voz", if (ui.configured && ui.prefs.neuralVoiceEnabled) "Neural (Gemini Flash)" else "Android")
            MetricRow("Tap-to-talk", if (ui.prefs.tapToTalkEnabled) "Ligado" else "Desligado")
            MetricRow("Wake word", wakeWordLabel(ui.prefs.wakeWordEnabled, wakeStatus))
            MetricRow("Ultimo comando", lastCommand?.ifBlank { null } ?: "—")
            MetricRow("Ultima resposta", lastResponse?.ifBlank { null } ?: "—")

            Spacer(Modifier.height(spacing.xl))

            BoardSectionLabel("Configuracao")
            BoardToggleRow(
                title = "Tap-to-talk",
                description = "Tocar para falar. Desligue quando a wake word assumir.",
                checked = ui.prefs.tapToTalkEnabled,
                onCheckedChange = onTapToTalk,
            )
            Spacer(Modifier.height(spacing.sm))
            BoardTextField(
                label = "Seu nome",
                value = ui.prefs.userName,
                placeholder = "Como o assistente te chama",
                onCommit = onUserName,
            )
            Spacer(Modifier.height(spacing.sm))
            BoardTextField(
                label = "Nome do assistente",
                value = ui.prefs.assistantName,
                placeholder = "Ex.: Jarvis",
                onCommit = onAssistantName,
            )
            Spacer(Modifier.height(spacing.sm))
            BoardTextField(
                label = "Wake word",
                value = ui.prefs.wakeWord,
                placeholder = "Ex.: ei assistente",
                onCommit = onWakeWord,
            )
            Spacer(Modifier.height(spacing.sm))
            BoardToggleRow(
                title = "Wake word",
                description = "Acorda o assistente ao ouvir a frase, sem tocar. Baixa a voz no 1o uso.",
                checked = ui.prefs.wakeWordEnabled,
                onCheckedChange = onWakeWordEnabled,
            )
            Spacer(Modifier.height(spacing.sm))
            BoardToggleRow(
                title = "Lembrete falado",
                description = "Avisa por voz 15 min antes de um evento. Em silencio das 21h as 6h.",
                checked = ui.prefs.spokenRemindersEnabled,
                onCheckedChange = onSpokenReminders,
            )
            Spacer(Modifier.height(spacing.sm))
            BoardToggleRow(
                title = "Voz neural",
                description = "Fala com a voz do modelo BYOK. Desligue para usar o TTS do Android, sem consumir credito.",
                checked = ui.prefs.neuralVoiceEnabled,
                onCheckedChange = onNeuralVoice,
            )
        }
    }
}

private fun statusLabel(state: VoiceState, prefs: com.deskhub.app.core.datastore.AssistantPreferences): String =
    when (state) {
        VoiceState.LISTENING -> "Ouvindo..."
        VoiceState.THINKING -> "Pensando..."
        VoiceState.SPEAKING -> "Falando..."
        VoiceState.IDLE -> when {
            prefs.tapToTalkEnabled -> "Toque para falar"
            prefs.wakeWordEnabled -> "Aguardando a wake word"
            else -> "Voz desativada"
        }
    }

// Rotulo da metrica de wake word: desligada quando o flag esta off; senao reflete o
// estado real da escuta (preparar o modelo no 1o uso, ouvindo, ou erro).
private fun wakeWordLabel(enabled: Boolean, status: WakeWordStatus): String = when {
    !enabled -> "Desligada"
    status == WakeWordStatus.PREPARING -> "Preparando voz..."
    status == WakeWordStatus.LISTENING -> "Ouvindo o gatilho"
    status == WakeWordStatus.ERROR -> "Falha ao preparar"
    else -> "Ligada"
}

@Composable
private fun BoardSectionLabel(label: String) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Text(
        text = label.uppercase(),
        style = typography.label,
        color = colors.textMuted,
        modifier = Modifier.padding(bottom = spacing.sm),
    )
}

@Composable
private fun MetricRow(label: String, value: String) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = typography.body, color = colors.textMuted, modifier = Modifier.weight(1f))
        Text(
            value,
            style = typography.body,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.4f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

@Composable
private fun BoardToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xs),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = typography.body, color = colors.textPrimary)
            Text(description, style = typography.bodySmall, color = colors.textMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.background,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textMuted,
                uncheckedTrackColor = colors.surface,
            ),
        )
    }
}

@Composable
private fun BoardTextField(
    label: String,
    value: String,
    placeholder: String,
    onCommit: (String) -> Unit,
) {
    val colors = DeskHubTheme.colors
    // Estado local do campo, semeado pelo valor persistido; evita briga de cursor
    // com o round-trip do DataStore e atualiza se o valor mudar por fora.
    val text = rememberSaveable { mutableStateOf(value) }
    LaunchedEffect(value) { if (text.value != value) text.value = value }
    OutlinedTextField(
        value = text.value,
        onValueChange = { text.value = it; onCommit(it) },
        singleLine = true,
        label = { Text(label, color = colors.textMuted) },
        placeholder = { Text(placeholder, color = colors.textMuted) },
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Done),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = colors.textPrimary,
            unfocusedTextColor = colors.textPrimary,
            focusedBorderColor = colors.accent,
            unfocusedBorderColor = colors.divider,
            cursorColor = colors.accent,
        ),
    )
}
