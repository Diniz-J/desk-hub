package com.deskhub.app.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deskhub.app.core.datastore.ThemeMode
import com.deskhub.app.core.datastore.UserPreferences
import com.deskhub.app.core.design.ColorPalette
import com.deskhub.app.core.design.ConfirmDialog
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.core.design.ThemePhase
import com.deskhub.app.core.design.scheme
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.domain.calendar.CalendarConnection
import com.deskhub.app.domain.model.Calendar
import com.deskhub.app.domain.weather.WeatherLocation
import com.deskhub.app.features.voice.llm.LlmPreset

@Composable
fun SettingsScreen(serviceLocator: ServiceLocator, modifier: Modifier = Modifier) {
    val vm: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(
            serviceLocator.preferencesRepository,
            serviceLocator.weatherRepository,
            serviceLocator.calendarAuthClient,
            serviceLocator.eventRepository,
            serviceLocator.syncScheduler,
            serviceLocator.calendarConflictResolver,
            serviceLocator.calendarRepository,
            serviceLocator.assistantConfigStore,
            serviceLocator.webSearchConfigStore,
            serviceLocator.llmClient,
        ),
    )
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val weatherLocation by vm.weatherLocation.collectAsStateWithLifecycle()
    val calendar by vm.calendar.collectAsStateWithLifecycle()
    val calendars by vm.calendars.collectAsStateWithLifecycle()
    val assistant by vm.assistant.collectAsStateWithLifecycle()

    // Lanca o consentimento do Google quando o ViewModel pede, via o PendingIntent
    // do Identity Services; o resultado volta para completar a autorizacao.
    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result -> vm.onConsentResult(result.data) }

    LaunchedEffect(calendar.consentRequest) {
        calendar.consentRequest?.let { pendingIntent ->
            consentLauncher.launch(IntentSenderRequest.Builder(pendingIntent).build())
            vm.consentRequestHandled()
        }
    }

    SettingsContent(
        prefs = prefs,
        weatherLocation = weatherLocation,
        calendar = calendar,
        calendars = calendars,
        assistant = assistant,
        onToggleCalendar = vm::toggleCalendar,
        onSelectTheme = vm::setThemeMode,
        onSelectPalette = vm::setPalette,
        onSetPhaseHour = vm::setPhaseStartHour,
        onToggleKeepScreenOn = vm::setKeepScreenOn,
        onLocationQueryChange = vm::onLocationQueryChange,
        onSelectLocation = vm::selectLocation,
        onConnectCalendar = vm::connectCalendar,
        onDisconnectCalendar = vm::disconnectCalendar,
        onSyncNow = vm::syncNow,
        onKeepLocal = vm::keepLocalVersion,
        onKeepGoogle = vm::keepGoogleVersion,
        onAssistantBaseUrlChange = vm::onAssistantBaseUrlChange,
        onAssistantApiKeyChange = vm::onAssistantApiKeyChange,
        onAssistantModelChange = vm::onAssistantModelChange,
        onApplyAssistantPreset = vm::applyAssistantPreset,
        onSaveAssistant = vm::saveAssistant,
        onTestAssistant = vm::testAssistant,
        onClearAssistant = vm::clearAssistant,
        onWebSearchKeyChange = vm::onWebSearchKeyChange,
        onSaveWebSearch = vm::saveWebSearch,
        onClearWebSearch = vm::clearWebSearch,
        modifier = modifier,
    )
}

@Composable
fun SettingsContent(
    prefs: UserPreferences,
    weatherLocation: WeatherLocationUiState,
    calendar: CalendarUiState,
    calendars: List<Calendar>,
    assistant: AssistantUiState,
    onToggleCalendar: (String, Boolean) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectPalette: (ColorPalette) -> Unit,
    onSetPhaseHour: (ThemePhase, Int) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onLocationQueryChange: (String) -> Unit,
    onSelectLocation: (WeatherLocation) -> Unit,
    onConnectCalendar: () -> Unit,
    onDisconnectCalendar: () -> Unit,
    onSyncNow: () -> Unit,
    onKeepLocal: (Long) -> Unit,
    onKeepGoogle: (Long) -> Unit,
    onAssistantBaseUrlChange: (String) -> Unit,
    onAssistantApiKeyChange: (String) -> Unit,
    onAssistantModelChange: (String) -> Unit,
    onApplyAssistantPreset: (LlmPreset) -> Unit,
    onSaveAssistant: () -> Unit,
    onTestAssistant: () -> Unit,
    onClearAssistant: () -> Unit,
    onWebSearchKeyChange: (String) -> Unit,
    onSaveWebSearch: () -> Unit,
    onClearWebSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
    ) {
        Text("Settings", style = typography.headline, color = colors.textPrimary)
        Spacer(Modifier.height(spacing.lg))

        SectionLabel("Theme")
        ThemeOptions(selected = prefs.themeMode, onSelect = onSelectTheme)
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = "On Automatic, Desk Hub follows the time of day: a warm tone at " +
                "dawn and dusk, a gentle light at midday — never a harsh white — " +
                "and dark at night.",
            style = typography.bodySmall,
            color = colors.textSecondary,
        )

        Spacer(Modifier.height(spacing.xl))

        SectionLabel("Palette")
        PaletteOptions(selected = prefs.palette, onSelect = onSelectPalette)
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = "Choose the color identity. Day and night each keep their own " +
                "shade of the palette you pick.",
            style = typography.bodySmall,
            color = colors.textSecondary,
        )

        Spacer(Modifier.height(spacing.xl))

        SectionLabel("Day times")
        DayTimesEditor(prefs = prefs, onSetPhaseHour = onSetPhaseHour)
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = "When each part of the day begins. These drive the Automatic theme.",
            style = typography.bodySmall,
            color = colors.textSecondary,
        )

        Spacer(Modifier.height(spacing.xl))

        SectionLabel("Weather location")
        WeatherLocationField(
            state = weatherLocation,
            onQueryChange = onLocationQueryChange,
            onSelect = onSelectLocation,
        )

        Spacer(Modifier.height(spacing.xl))

        SectionLabel("Google Calendar")
        CalendarSection(
            state = calendar,
            calendars = calendars,
            onToggleCalendar = onToggleCalendar,
            onConnect = onConnectCalendar,
            onDisconnect = onDisconnectCalendar,
            onSyncNow = onSyncNow,
            onKeepLocal = onKeepLocal,
            onKeepGoogle = onKeepGoogle,
        )

        Spacer(Modifier.height(spacing.xl))

        SectionLabel("Voice assistant")
        AssistantSection(
            state = assistant,
            onBaseUrlChange = onAssistantBaseUrlChange,
            onApiKeyChange = onAssistantApiKeyChange,
            onModelChange = onAssistantModelChange,
            onApplyPreset = onApplyAssistantPreset,
            onSave = onSaveAssistant,
            onTest = onTestAssistant,
            onClear = onClearAssistant,
            onWebSearchKeyChange = onWebSearchKeyChange,
            onSaveWebSearch = onSaveWebSearch,
            onClearWebSearch = onClearWebSearch,
        )

        Spacer(Modifier.height(spacing.xl))

        SectionLabel("Display")
        ToggleRow(
            title = "Keep screen on",
            description = "The display stays on while Desk Hub is in the foreground.",
            checked = prefs.keepScreenOn,
            onCheckedChange = onToggleKeepScreenOn,
        )

        Spacer(Modifier.height(spacing.xl))

        SectionLabel("About")
        Text(
            text = "Desk Hub · Version 0.1.0",
            style = typography.body,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "All data is stored locally on this device.",
            style = typography.bodySmall,
            color = colors.textMuted,
        )
    }
}

@Composable
private fun WeatherLocationField(
    state: WeatherLocationUiState,
    onQueryChange: (String) -> Unit,
    onSelect: (WeatherLocation) -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    state.selected?.let { selected ->
        Text(
            text = "Current: ${formatLocation(selected)}",
            style = typography.body,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(spacing.sm))
    }

    OutlinedTextField(
        value = state.query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text("Search city", color = colors.textMuted) },
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = colors.textPrimary,
            unfocusedTextColor = colors.textPrimary,
            focusedBorderColor = colors.accent,
            unfocusedBorderColor = colors.divider,
            cursorColor = colors.accent,
        ),
    )

    if (state.searching) {
        Spacer(Modifier.height(spacing.sm))
        Text("Searching...", style = typography.bodySmall, color = colors.textMuted)
    } else if (state.failed) {
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = "Could not search right now",
            style = typography.bodySmall,
            color = colors.textMuted,
        )
    } else if (state.query.isNotBlank() && state.results.isEmpty()) {
        Spacer(Modifier.height(spacing.sm))
        Text("No city found", style = typography.bodySmall, color = colors.textMuted)
    }

    state.results.forEach { location ->
        LocationRow(
            location = location,
            selected = location == state.selected,
            onClick = { onSelect(location) },
        )
    }
}

@Composable
private fun LocationRow(location: WeatherLocation, selected: Boolean, onClick: () -> Unit) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = spacing.sm),
    ) {
        Text(
            text = formatLocation(location),
            style = typography.body,
            color = if (selected) colors.accent else colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun formatLocation(location: WeatherLocation): String =
    listOfNotNull(
        location.name,
        location.admin1,
        location.country,
    ).joinToString(" · ")

@Composable
private fun CalendarSection(
    state: CalendarUiState,
    calendars: List<Calendar>,
    onToggleCalendar: (String, Boolean) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSyncNow: () -> Unit,
    onKeepLocal: (Long) -> Unit,
    onKeepGoogle: (Long) -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    val connected = state.connection is CalendarConnection.Connected

    val statusText = when (val conn = state.connection) {
        is CalendarConnection.Connected ->
            conn.email?.let { "Connected as $it" } ?: "Connected"
        CalendarConnection.Disconnected -> "Not connected"
    }
    Text(statusText, style = typography.body, color = colors.textPrimary)

    if (connected) {
        Spacer(Modifier.height(spacing.xs))
        val syncStatus = when {
            state.pendingCount > 0 ->
                "${state.pendingCount} change(s) waiting to sync"
            else -> "Everything is in sync"
        }
        Text(syncStatus, style = typography.bodySmall, color = colors.textMuted)
    }

    state.error?.let { message ->
        Spacer(Modifier.height(spacing.xs))
        Text(message, style = typography.bodySmall, color = colors.textSecondary)
    }

    var confirmDisconnect by remember { mutableStateOf(false) }
    if (confirmDisconnect) {
        ConfirmDialog(
            title = "Disconnect calendar",
            message = "This removes the Google Calendar connection and its synced events from this device.",
            confirmLabel = "Disconnect",
            onConfirm = { onDisconnect(); confirmDisconnect = false },
            onDismiss = { confirmDisconnect = false },
        )
    }

    Spacer(Modifier.height(spacing.sm))
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
        if (connected) {
            PillButton(label = "Sync now", filled = true, onClick = onSyncNow)
            PillButton(label = "Disconnect", filled = false, onClick = { confirmDisconnect = true })
        } else {
            PillButton(
                label = if (state.connecting) "Connecting..." else "Connect",
                filled = true,
                enabled = !state.connecting,
                onClick = onConnect,
            )
        }
    }

    if (connected && calendars.isNotEmpty()) {
        Spacer(Modifier.height(spacing.md))
        Text(
            text = "Calendars to sync",
            style = typography.bodySmall,
            color = colors.textMuted,
        )
        Spacer(Modifier.height(spacing.xs))
        calendars.forEach { calendar ->
            CalendarToggleRow(
                calendar = calendar,
                onToggle = { selected -> onToggleCalendar(calendar.id, selected) },
            )
        }
    }

    if (state.conflicts.isNotEmpty()) {
        Spacer(Modifier.height(spacing.md))
        Text(
            text = "${state.conflicts.size} event(s) in conflict — pick which version to keep:",
            style = typography.bodySmall,
            color = colors.textSecondary,
        )
        state.conflicts.forEach { event ->
            ConflictRow(
                event = event,
                onKeepLocal = { onKeepLocal(event.id) },
                onKeepGoogle = { onKeepGoogle(event.id) },
            )
        }
    }
}

@Composable
private fun ConflictRow(
    event: com.deskhub.app.domain.model.CalendarEvent,
    onKeepLocal: () -> Unit,
    onKeepGoogle: () -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Column(modifier = Modifier.padding(top = spacing.sm)) {
        Text(
            text = event.title.ifBlank { "(untitled)" },
            style = typography.body,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            PillButton(label = "Keep mine", filled = true, onClick = onKeepLocal)
            PillButton(label = "Keep Google's", filled = false, onClick = onKeepGoogle)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantSection(
    state: AssistantUiState,
    onBaseUrlChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onApplyPreset: (LlmPreset) -> Unit,
    onSave: () -> Unit,
    onTest: () -> Unit,
    onClear: () -> Unit,
    onWebSearchKeyChange: (String) -> Unit,
    onSaveWebSearch: () -> Unit,
    onClearWebSearch: () -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Text(
        text = "Connect your own model to understand free-form speech. Your API key " +
            "is stored encrypted on this device and only the current command is sent.",
        style = typography.bodySmall,
        color = colors.textSecondary,
    )
    Spacer(Modifier.height(spacing.sm))

    // Presets so pre-preenchem URL + dica de modelo; a chave e sempre da pessoa.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        LlmPreset.values().forEach { preset ->
            PillButton(label = preset.label, filled = false, onClick = { onApplyPreset(preset) })
        }
    }
    Spacer(Modifier.height(spacing.md))

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        focusedBorderColor = colors.accent,
        unfocusedBorderColor = colors.divider,
        cursorColor = colors.accent,
    )

    OutlinedTextField(
        value = state.baseUrl,
        onValueChange = onBaseUrlChange,
        singleLine = true,
        label = { Text("Base URL", color = colors.textMuted) },
        placeholder = { Text("https://.../v1", color = colors.textMuted) },
        modifier = Modifier.fillMaxWidth(),
        colors = fieldColors,
    )
    Spacer(Modifier.height(spacing.sm))
    OutlinedTextField(
        value = state.apiKey,
        onValueChange = onApiKeyChange,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        label = { Text("API key", color = colors.textMuted) },
        modifier = Modifier.fillMaxWidth(),
        colors = fieldColors,
    )
    Spacer(Modifier.height(spacing.sm))
    OutlinedTextField(
        value = state.model,
        onValueChange = onModelChange,
        singleLine = true,
        label = { Text("Model", color = colors.textMuted) },
        modifier = Modifier.fillMaxWidth(),
        colors = fieldColors,
    )

    Spacer(Modifier.height(spacing.sm))
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
        PillButton(label = "Save", filled = true, onClick = onSave)
        PillButton(
            label = if (state.testing) "Testing..." else "Test connection",
            filled = false,
            enabled = !state.testing,
            onClick = onTest,
        )
        if (state.saved) {
            PillButton(label = "Remove", filled = false, onClick = onClear)
        }
    }

    state.testResult?.let { message ->
        Spacer(Modifier.height(spacing.sm))
        Text(message, style = typography.bodySmall, color = colors.textSecondary)
    }

    // Busca na web (Tavily): chave propria, so o termo da busca e enviado.
    Spacer(Modifier.height(spacing.lg))
    Text(
        text = "Web search (Tavily)",
        style = typography.body,
        color = colors.textPrimary,
    )
    Spacer(Modifier.height(spacing.xs))
    Text(
        text = "Let the assistant answer general-knowledge questions. Create a key at " +
            "tavily.com; it is stored encrypted on this device and only the search term is sent.",
        style = typography.bodySmall,
        color = colors.textSecondary,
    )
    Spacer(Modifier.height(spacing.sm))
    OutlinedTextField(
        value = state.webSearchKey,
        onValueChange = onWebSearchKeyChange,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        label = { Text("Tavily API key", color = colors.textMuted) },
        placeholder = { Text("tvly-...", color = colors.textMuted) },
        modifier = Modifier.fillMaxWidth(),
        colors = fieldColors,
    )
    Spacer(Modifier.height(spacing.sm))
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
        PillButton(label = "Save", filled = true, onClick = onSaveWebSearch)
        if (state.webSearchSaved) {
            PillButton(label = "Remove", filled = false, onClick = onClearWebSearch)
        }
    }
}

@Composable
private fun PillButton(
    label: String,
    filled: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Text(
        text = label,
        style = typography.body,
        color = when {
            !enabled -> colors.textMuted
            filled -> colors.background
            else -> colors.textPrimary
        },
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (filled) colors.accent else colors.surface)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
    )
}

@Composable
private fun SectionLabel(label: String) {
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
private fun ThemeOptions(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val spacing = DeskHubTheme.spacing
    val options = listOf(
        ThemeMode.AUTO to "Automatic",
        ThemeMode.LIGHT to "Day",
        ThemeMode.DARK to "Night",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
        options.forEach { (mode, label) ->
            ThemeChip(selected = selected == mode, label = label) { onSelect(mode) }
        }
    }
}

@Composable
private fun DayTimesEditor(prefs: UserPreferences, onSetPhaseHour: (ThemePhase, Int) -> Unit) {
    val spacing = DeskHubTheme.spacing
    // Cada fase so pode se mover entre as vizinhas, mantendo a ordem crescente
    // dawn < day < dusk < night com ao menos uma hora de folga.
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        HourStepper(
            label = "Dawn",
            hour = prefs.dawnStartHour,
            min = 0,
            max = prefs.dayStartHour - 1,
            onChange = { onSetPhaseHour(ThemePhase.DAWN, it) },
        )
        HourStepper(
            label = "Day",
            hour = prefs.dayStartHour,
            min = prefs.dawnStartHour + 1,
            max = prefs.duskStartHour - 1,
            onChange = { onSetPhaseHour(ThemePhase.DAY, it) },
        )
        HourStepper(
            label = "Dusk",
            hour = prefs.duskStartHour,
            min = prefs.dayStartHour + 1,
            max = prefs.nightStartHour - 1,
            onChange = { onSetPhaseHour(ThemePhase.DUSK, it) },
        )
        HourStepper(
            label = "Night",
            hour = prefs.nightStartHour,
            min = prefs.duskStartHour + 1,
            max = 23,
            onChange = { onSetPhaseHour(ThemePhase.NIGHT, it) },
        )
    }
}

@Composable
private fun HourStepper(
    label: String,
    hour: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit,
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
        Text(
            text = label,
            style = typography.body,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        StepButton(symbol = "−", enabled = hour > min) { onChange(hour - 1) }
        Text(
            text = "%02d:00".format(hour),
            style = typography.body,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(72.dp),
        )
        StepButton(symbol = "+", enabled = hour < max) { onChange(hour + 1) }
    }
}

@Composable
private fun StepButton(symbol: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(colors.surface)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Text(
            text = symbol,
            style = typography.body,
            color = if (enabled) colors.textPrimary else colors.textMuted,
        )
    }
}

@Composable
private fun ThemeChip(selected: Boolean, label: String, onClick: () -> Unit) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) colors.accent else colors.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (selected) colors.background else colors.textMuted),
        )
        Spacer(Modifier.width(spacing.sm))
        Text(
            text = label,
            style = typography.body,
            color = if (selected) colors.background else colors.textPrimary,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaletteOptions(selected: ColorPalette, onSelect: (ColorPalette) -> Unit) {
    val spacing = DeskHubTheme.spacing
    // A amostra segue o modo atual (dia/noite), que e ortogonal a paleta.
    val isDark = DeskHubTheme.colors.isDark
    // FlowRow quebra linha: com 8 paletas uma Row unica estouraria a largura.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        ColorPalette.values().forEach { palette ->
            PaletteSwatch(
                palette = palette,
                selected = palette == selected,
                isDark = isDark,
                onClick = { onSelect(palette) },
            )
        }
    }
}

@Composable
private fun PaletteSwatch(
    palette: ColorPalette,
    selected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    val preview = palette.scheme().let { if (isDark) it.dark else it.light }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(spacing.xs),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(preview.surface)
                .then(
                    if (selected) Modifier.border(2.dp, colors.accent, CircleShape) else Modifier,
                ),
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(preview.accent),
            )
        }
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = palette.displayName,
            style = typography.bodySmall,
            color = if (selected) colors.textPrimary else colors.textMuted,
        )
    }
}

@Composable
private fun CalendarToggleRow(
    calendar: Calendar,
    onToggle: (Boolean) -> Unit,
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
            Text(calendar.summary, style = typography.body, color = colors.textPrimary)
            // So leitura (feriados, calendarios assinados): aparecem mas nao podem
            // ser editados — a agenda esconde editar/excluir para esses eventos.
            if (!calendar.writable) {
                Text("Read-only", style = typography.bodySmall, color = colors.textMuted)
            }
        }
        Switch(
            checked = calendar.selected,
            onCheckedChange = onToggle,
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
private fun ToggleRow(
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
