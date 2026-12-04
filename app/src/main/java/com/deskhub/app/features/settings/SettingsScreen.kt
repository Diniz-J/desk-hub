package com.deskhub.app.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deskhub.app.core.datastore.ThemeMode
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.di.ServiceLocator

@Composable
fun SettingsScreen(serviceLocator: ServiceLocator, modifier: Modifier = Modifier) {
    val vm: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(serviceLocator.preferencesRepository),
    )
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    SettingsContent(
        prefs = prefs,
        onSelectTheme = vm::setThemeMode,
        onToggleKeepScreenOn = vm::setKeepScreenOn,
        modifier = modifier,
    )
}

@Composable
fun SettingsContent(
    prefs: com.deskhub.app.core.datastore.UserPreferences,
    onSelectTheme: (ThemeMode) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
    ) {
        Text("Settings", style = typography.headline, color = colors.textPrimary)
        Spacer(Modifier.height(spacing.lg))

        SectionLabel("Theme")
        ThemeOptions(selected = prefs.themeMode, onSelect = onSelectTheme)
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = "Desk Hub shifts between day and night to suit the time. " +
                "Day starts at ${prefs.dayStartHour}:00, night at ${prefs.nightStartHour}:00.",
            style = typography.bodySmall,
            color = colors.textSecondary,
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
