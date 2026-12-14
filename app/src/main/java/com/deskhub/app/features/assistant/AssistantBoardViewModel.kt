package com.deskhub.app.features.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.core.datastore.AssistantPreferences
import com.deskhub.app.core.datastore.PreferencesRepository
import com.deskhub.app.data.llm.AssistantConfigStore
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Estado do board do assistente: preferencias + se o modelo BYOK esta configurado. */
data class AssistantBoardUiState(
    val prefs: AssistantPreferences = AssistantPreferences(),
    val configured: Boolean = false,
)

/**
 * Estado e edicao do board do assistente. Le/grava as preferencias nao sensiveis
 * (tap-to-talk, nomes, wake word) no [PreferencesRepository] e expoe se a config
 * BYOK existe (para o board dizer se a voz e neural ou do Android). As metricas de
 * atividade (ultimo comando/resposta, estado) vem do VoiceAssistantViewModel
 * compartilhado, nao daqui.
 */
class AssistantBoardViewModel(
    private val prefsRepo: PreferencesRepository,
    private val configStore: AssistantConfigStore,
) : ViewModel() {

    val state: StateFlow<AssistantBoardUiState> = prefsRepo.assistantPreferences
        .map { AssistantBoardUiState(prefs = it, configured = configStore.isConfigured) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantBoardUiState())

    fun setTapToTalk(enabled: Boolean) = viewModelScope.launch { prefsRepo.setTapToTalkEnabled(enabled) }
    fun setUserName(name: String) = viewModelScope.launch { prefsRepo.setUserName(name) }
    fun setAssistantName(name: String) = viewModelScope.launch { prefsRepo.setAssistantName(name) }
    fun setWakeWord(phrase: String) = viewModelScope.launch { prefsRepo.setWakeWord(phrase) }
    fun setWakeWordEnabled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setWakeWordEnabled(enabled) }
    fun setSpokenReminders(enabled: Boolean) = viewModelScope.launch { prefsRepo.setSpokenRemindersEnabled(enabled) }
    fun setNeuralVoice(enabled: Boolean) = viewModelScope.launch { prefsRepo.setNeuralVoiceEnabled(enabled) }

    class Factory(
        private val prefsRepo: PreferencesRepository,
        private val configStore: AssistantConfigStore,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AssistantBoardViewModel(prefsRepo, configStore) as T
    }
}
