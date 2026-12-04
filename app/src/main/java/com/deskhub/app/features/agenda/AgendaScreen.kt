package com.deskhub.app.features.agenda

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.Task
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun AgendaScreen(serviceLocator: ServiceLocator, modifier: Modifier = Modifier) {
    val vm: AgendaViewModel = viewModel(
        factory = AgendaViewModel.Factory(
            taskRepository = serviceLocator.taskRepository,
            eventRepository = serviceLocator.eventRepository,
        ),
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    AgendaContent(
        state = state,
        onUpdateComposing = vm::updateComposing,
        onSaveComposing = vm::saveComposing,
        onCancelComposing = vm::cancelComposing,
        onStartNewEvent = vm::startNewEvent,
        onStartNewTask = vm::startNewTask,
        onToggleTask = vm::toggleTask,
        onDeleteTask = vm::deleteTask,
        onDeleteEvent = vm::deleteEvent,
        modifier = modifier,
    )
}

@Composable
fun AgendaContent(
    state: AgendaUiState,
    onUpdateComposing: ((Composing) -> Composing) -> Unit,
    onSaveComposing: () -> Unit,
    onCancelComposing: () -> Unit,
    onStartNewEvent: () -> Unit,
    onStartNewTask: () -> Unit,
    onToggleTask: (Task) -> Unit,
    onDeleteTask: (Task) -> Unit,
    onDeleteEvent: (CalendarEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = DeskHubTheme.spacing
    val typography = DeskHubTheme.typography
    val colors = DeskHubTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
    ) {
        Text(
            text = "Agenda",
            style = typography.headline,
            color = colors.textPrimary,
        )

        Spacer(Modifier.height(spacing.lg))

        state.composing?.let { c ->
            Composer(
                composing = c,
                onUpdate = onUpdateComposing,
                onSave = onSaveComposing,
                onCancel = onCancelComposing,
            )
            Spacer(Modifier.height(spacing.lg))
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(spacing.md),
            contentPadding = PaddingValues(bottom = spacing.xl),
        ) {
            item {
                SubHeader(
                    label = "Events",
                    action = "New event",
                    onAction = onStartNewEvent,
                )
            }
            if (state.events.isEmpty()) {
                item { Text("No events scheduled.", style = typography.body, color = colors.textSecondary) }
            } else {
                items(items = state.events, key = { "e-${it.id}" }) { event ->
                    EventRow(event = event, onDelete = { onDeleteEvent(event) })
                }
            }

            item { Spacer(Modifier.height(spacing.md)) }

            item {
                SubHeader(
                    label = "Tasks",
                    action = "New task",
                    onAction = onStartNewTask,
                )
            }
            if (state.tasks.isEmpty()) {
                item { Text("No tasks yet.", style = typography.body, color = colors.textSecondary) }
            } else {
                items(items = state.tasks, key = { "t-${it.id}" }) { task ->
                    TaskRow(
                        task = task,
                        onToggle = { onToggleTask(task) },
                        onDelete = { onDeleteTask(task) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SubHeader(label: String, action: String, onAction: () -> Unit) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(bottom = spacing.sm),
    ) {
        Text(
            text = label.uppercase(Locale.getDefault()),
            style = typography.label,
            color = colors.textMuted,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surface)
                .clickable { onAction() }
                .padding(horizontal = spacing.md, vertical = spacing.xs),
        ) {
            Icon(Icons.Outlined.Add, null, tint = colors.textPrimary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(spacing.xs))
            Text(action, style = typography.label, color = colors.textPrimary)
        }
    }
}

@Composable
private fun Composer(
    composing: Composing,
    onUpdate: ((Composing) -> Composing) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = DeskHubTheme.colors
    val spacing = DeskHubTheme.spacing
    val typography = DeskHubTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .padding(spacing.lg),
    ) {
        Text(
            text = when (composing) {
                is Composing.NewTask -> "New task"
                is Composing.NewEvent -> "New event"
            },
            style = typography.title,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(spacing.sm))

        val (titleValue, line2Value, line2Hint) = when (composing) {
            is Composing.NewTask -> Triple(composing.title, composing.description, "Description (optional)")
            is Composing.NewEvent -> Triple(composing.title, composing.location, "Location (optional)")
        }

        OutlinedTextField(
            value = titleValue,
            onValueChange = { v ->
                onUpdate {
                    when (it) {
                        is Composing.NewTask -> it.copy(title = v)
                        is Composing.NewEvent -> it.copy(title = v)
                    }
                }
            },
            placeholder = { Text("Title", color = colors.textMuted) },
            textStyle = typography.body.copy(color = colors.textPrimary),
            singleLine = true,
            colors = quietFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(spacing.xs))
        OutlinedTextField(
            value = line2Value,
            onValueChange = { v ->
                onUpdate {
                    when (it) {
                        is Composing.NewTask -> it.copy(description = v)
                        is Composing.NewEvent -> it.copy(location = v)
                    }
                }
            },
            placeholder = { Text(line2Hint, color = colors.textMuted) },
            textStyle = typography.body.copy(color = colors.textPrimary),
            colors = quietFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        if (composing is Composing.NewEvent) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "Scheduled one hour from now · one-hour block",
                style = typography.label,
                color = colors.textMuted,
            )
        }

        Spacer(Modifier.height(spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            TextButton(onClick = onCancel) { Text("Cancel", color = colors.textMuted) }
            TextButton(onClick = onSave) { Text("Save", color = colors.accent) }
        }
    }
}

@Composable
private fun quietFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = DeskHubTheme.colors.accent,
    unfocusedBorderColor = Color.Transparent,
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    cursorColor = DeskHubTheme.colors.accent,
)

@Composable
private fun TaskRow(task: Task, onToggle: () -> Unit, onDelete: () -> Unit) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceMuted)
            .padding(spacing.md),
    ) {
        Icon(
            imageVector = if (task.isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (task.isCompleted) colors.accent else colors.textMuted,
            modifier = Modifier
                .size(22.dp)
                .clickable(onClick = onToggle),
        )
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.title,
                style = typography.body,
                color = if (task.isCompleted) colors.textMuted else colors.textPrimary,
                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!task.description.isNullOrBlank()) {
                Text(
                    text = task.description,
                    style = typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = Icons.Outlined.Delete,
            contentDescription = "Delete",
            tint = colors.textMuted,
            modifier = Modifier
                .size(20.dp)
                .clickable(onClick = onDelete),
        )
    }
}

@Composable
private fun EventRow(event: CalendarEvent, onDelete: () -> Unit) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceMuted)
            .padding(spacing.md),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(colors.accentSecondary),
        )
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(event.title, style = typography.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val dt = event.startAt.atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", Locale.getDefault()))
            Text(
                text = buildString {
                    append(dt)
                    event.location?.let { append(" · ").append(it) }
                },
                style = typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Outlined.Delete,
            contentDescription = "Delete",
            tint = colors.textMuted,
            modifier = Modifier
                .size(20.dp)
                .clickable(onClick = onDelete),
        )
    }
}
