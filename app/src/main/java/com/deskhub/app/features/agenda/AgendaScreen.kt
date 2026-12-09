package com.deskhub.app.features.agenda

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deskhub.app.core.design.ConfirmDialog
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.RecurrenceFrequency
import com.deskhub.app.domain.model.Task
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun AgendaScreen(serviceLocator: ServiceLocator, modifier: Modifier = Modifier) {
    val vm: AgendaViewModel = viewModel(
        factory = AgendaViewModel.Factory(
            taskRepository = serviceLocator.taskRepository,
            eventRepository = serviceLocator.eventRepository,
            calendarRepository = serviceLocator.calendarRepository,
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
        onStartEditEvent = vm::startEditEvent,
        onToggleTask = vm::toggleTask,
        onDeleteTask = vm::deleteTask,
        onDeleteEvent = vm::deleteEvent,
        onDeleteEventSeries = vm::deleteEventSeries,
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
    onStartEditEvent: (CalendarEvent) -> Unit,
    onToggleTask: (Task) -> Unit,
    onDeleteTask: (Task) -> Unit,
    onDeleteEvent: (CalendarEvent) -> Unit,
    onDeleteEventSeries: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = DeskHubTheme.spacing
    val typography = DeskHubTheme.typography
    val colors = DeskHubTheme.colors

    // Evento recorrente pendente de exclusao: abre o dialogo "esta / a serie".
    var pendingDelete by remember { mutableStateOf<CalendarEvent?>(null) }

    // Confirmacoes ("tem certeza?") de exclusao e de descartar edicoes.
    var pendingTaskDelete by remember { mutableStateOf<Task?>(null) }
    var pendingEventDelete by remember { mutableStateOf<CalendarEvent?>(null) }
    // Depois de escolher "esta / a serie", confirma antes de excluir de fato.
    var pendingSeriesConfirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var confirmCancel by remember { mutableStateOf(false) }

    // Snapshot do estado inicial do composer (por sessao) para so confirmar o
    // cancelamento quando houver mudanca nao salva (igualdade do data class).
    val composing = state.composing
    val composerSession = when (val c = composing) {
        null -> "none"
        is Composing.NewTask -> "task"
        is Composing.NewEvent -> "event-${c.editing?.id ?: "new"}"
    }
    val initialComposing = remember(composerSession) { composing }
    val composerDirty = composing != null && composing != initialComposing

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
                // So pergunta se houver algo nao salvo; senao cancela direto.
                onCancel = { if (composerDirty) confirmCancel = true else onCancelComposing() },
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
                    EventRow(
                        event = event,
                        editable = state.isEditable(event),
                        calendarColorHex = state.colorHexFor(event),
                        onEdit = { onStartEditEvent(event) },
                        // Serie: dialogo "esta / toda a serie"; avulso: confirma e exclui.
                        onDelete = { if (event.seriesId != null) pendingDelete = event else pendingEventDelete = event },
                    )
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
                        onDelete = { pendingTaskDelete = task },
                    )
                }
            }
        }

        pendingDelete?.let { event ->
            RecurringDeleteDialog(
                // Escolheu o escopo: agora confirma antes de excluir de fato.
                onThisEvent = {
                    pendingSeriesConfirm = Pair("this event") { onDeleteEvent(event) }
                    pendingDelete = null
                },
                onWholeSeries = {
                    pendingSeriesConfirm = Pair("the whole series") { event.seriesId?.let(onDeleteEventSeries) }
                    pendingDelete = null
                },
                onDismiss = { pendingDelete = null },
            )
        }

        pendingTaskDelete?.let { task ->
            ConfirmDialog(
                title = "Delete task",
                message = "Delete \"${task.title}\"?",
                confirmLabel = "Delete",
                onConfirm = { onDeleteTask(task); pendingTaskDelete = null },
                onDismiss = { pendingTaskDelete = null },
            )
        }

        pendingEventDelete?.let { event ->
            ConfirmDialog(
                title = "Delete event",
                message = "Delete \"${event.title}\"?",
                confirmLabel = "Delete",
                onConfirm = { onDeleteEvent(event); pendingEventDelete = null },
                onDismiss = { pendingEventDelete = null },
            )
        }

        pendingSeriesConfirm?.let { (scope, action) ->
            ConfirmDialog(
                title = "Delete event",
                message = "Delete $scope?",
                confirmLabel = "Delete",
                onConfirm = { action(); pendingSeriesConfirm = null },
                onDismiss = { pendingSeriesConfirm = null },
            )
        }

        if (confirmCancel) {
            ConfirmDialog(
                title = "Discard changes?",
                message = "Your unsaved changes will be lost.",
                confirmLabel = "Discard",
                onConfirm = { onCancelComposing(); confirmCancel = false },
                onDismiss = { confirmCancel = false },
            )
        }
    }
}

/** Dialogo para excluir um evento recorrente: so esta ocorrencia ou a serie toda. */
@Composable
private fun RecurringDeleteDialog(
    onThisEvent: () -> Unit,
    onWholeSeries: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = DeskHubTheme.colors
    val spacing = DeskHubTheme.spacing
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete recurring event", color = colors.textPrimary) },
        text = { Text("This event repeats. What do you want to delete?", color = colors.textSecondary) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onThisEvent) { Text("This event only", color = colors.accent) }
                Spacer(Modifier.height(spacing.xs))
                TextButton(onClick = onWholeSeries) { Text("Whole series", color = colors.accent) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textMuted) }
        },
    )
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

    // Qual seletor de data/hora esta aberto (null = nenhum).
    var picker by remember { mutableStateOf<ComposerPicker?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            // Rola quando o conteudo (ex.: recorrencia) passa da altura disponivel,
            // para o Save/Cancel no fim nunca sairem da tela.
            .verticalScroll(rememberScrollState())
            .padding(spacing.lg),
    ) {
        Text(
            text = when (composing) {
                is Composing.NewTask -> "New task"
                is Composing.NewEvent -> if (composing.editing != null) "Edit event" else "New event"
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

        if (composing is Composing.NewTask) {
            Spacer(Modifier.height(spacing.sm))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Due date", style = typography.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
                Switch(
                    checked = composing.hasDueDate,
                    onCheckedChange = { checked -> onUpdate { (it as Composing.NewTask).copy(hasDueDate = checked) } },
                )
            }
            if (composing.hasDueDate) {
                DateTimeRow(
                    label = "On",
                    date = composing.dueDate,
                    time = LocalTime.MIDNIGHT,
                    showTime = false,
                    onDateClick = { picker = ComposerPicker.TaskDue },
                    onTimeClick = {},
                )
            }
        }

        // Fim antes do inicio bloqueia o salvamento (em vez de corrigir calado).
        val eventRangeInvalid = (composing as? Composing.NewEvent)?.let { it.endsBeforeItStarts() } ?: false

        if (composing is Composing.NewEvent) {
            Spacer(Modifier.height(spacing.sm))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("All day", style = typography.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
                Switch(
                    checked = composing.allDay,
                    onCheckedChange = { checked -> onUpdate { (it as Composing.NewEvent).copy(allDay = checked) } },
                )
            }
            DateTimeRow(
                label = "Starts",
                date = composing.startDate,
                time = composing.startTime,
                showTime = !composing.allDay,
                onDateClick = { picker = ComposerPicker.StartDate },
                onTimeClick = { picker = ComposerPicker.StartTime },
            )
            DateTimeRow(
                label = "Ends",
                date = composing.endDate,
                time = composing.endTime,
                showTime = !composing.allDay,
                onDateClick = { picker = ComposerPicker.EndDate },
                onTimeClick = { picker = ComposerPicker.EndTime },
            )
            if (eventRangeInvalid) {
                Spacer(Modifier.height(spacing.xs))
                Text("Ends before it starts", style = typography.label, color = colors.accent)
            }
            // Recorrencia so na criacao; editar uma ocorrencia nao mexe na serie.
            if (composing.editing == null) {
                RecurrenceSection(
                    event = composing,
                    onUpdate = onUpdate,
                    onPickUntil = { picker = ComposerPicker.RecurrenceUntil },
                )
            }
        }

        Spacer(Modifier.height(spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            TextButton(onClick = onCancel) { Text("Cancel", color = colors.textMuted) }
            TextButton(onClick = onSave, enabled = !eventRangeInvalid) {
                Text("Save", color = if (eventRangeInvalid) colors.textMuted else colors.accent)
            }
        }
    }

    // Dialogos dos seletores do evento.
    val event = composing as? Composing.NewEvent
    if (event != null) {
        when (picker) {
            ComposerPicker.StartDate -> DatePickerModal(
                initial = event.startDate,
                onPick = { d ->
                    // Mantem o fim coerente: nunca antes do inicio.
                    onUpdate { (it as Composing.NewEvent).copy(startDate = d, endDate = if (it.endDate.isBefore(d)) d else it.endDate) }
                    picker = null
                },
                onDismiss = { picker = null },
            )
            ComposerPicker.EndDate -> DatePickerModal(
                initial = event.endDate,
                onPick = { d -> onUpdate { (it as Composing.NewEvent).copy(endDate = d) }; picker = null },
                onDismiss = { picker = null },
            )
            ComposerPicker.StartTime -> TimePickerModal(
                initial = event.startTime,
                onPick = { t -> onUpdate { (it as Composing.NewEvent).copy(startTime = t) }; picker = null },
                onDismiss = { picker = null },
            )
            ComposerPicker.EndTime -> TimePickerModal(
                initial = event.endTime,
                onPick = { t -> onUpdate { (it as Composing.NewEvent).copy(endTime = t) }; picker = null },
                onDismiss = { picker = null },
            )
            ComposerPicker.RecurrenceUntil -> DatePickerModal(
                initial = event.recurrenceUntil,
                onPick = { d -> onUpdate { (it as Composing.NewEvent).copy(recurrenceUntil = d) }; picker = null },
                onDismiss = { picker = null },
            )
            ComposerPicker.TaskDue, null -> Unit
        }
    }

    // Seletor de prazo da tarefa.
    val task = composing as? Composing.NewTask
    if (task != null && picker == ComposerPicker.TaskDue) {
        DatePickerModal(
            initial = task.dueDate,
            onPick = { d -> onUpdate { (it as Composing.NewTask).copy(dueDate = d) }; picker = null },
            onDismiss = { picker = null },
        )
    }
}

/** Seletor de data/hora atualmente aberto no compositor (evento ou tarefa). */
private enum class ComposerPicker { StartDate, StartTime, EndDate, EndTime, RecurrenceUntil, TaskDue }

private val pickerDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
private val pickerTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

/** Fim do evento nao posterior ao inicio (dia inteiro compara so a data). */
private fun Composing.NewEvent.endsBeforeItStarts(): Boolean =
    if (allDay) endDate.isBefore(startDate)
    else !endDate.atTime(endTime).isAfter(startDate.atTime(startTime))

@Composable
private fun DateTimeRow(
    label: String,
    date: LocalDate,
    time: LocalTime,
    showTime: Boolean,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.sm),
    ) {
        Text(label, style = typography.label, color = colors.textMuted, modifier = Modifier.width(52.dp))
        Spacer(Modifier.width(spacing.sm))
        PickerChip(text = date.format(pickerDateFormat), onClick = onDateClick, modifier = Modifier.weight(1f))
        if (showTime) {
            Spacer(Modifier.width(spacing.sm))
            PickerChip(text = time.format(pickerTimeFormat), onClick = onTimeClick)
        }
    }
}

@Composable
private fun PickerChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Text(
        text = text,
        style = typography.body,
        color = colors.textPrimary,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceMuted)
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
    )
}

/** Seletor de recorrencia do evento: frequencia, dias (semanal) e fim. */
@Composable
private fun RecurrenceSection(
    event: Composing.NewEvent,
    onUpdate: ((Composing) -> Composing) -> Unit,
    onPickUntil: () -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Spacer(Modifier.height(spacing.sm))
    Text("Repeat", style = typography.label, color = colors.textMuted)
    Spacer(Modifier.height(spacing.xs))
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
        SelectChip("Never", event.frequency == null) {
            onUpdate { (it as Composing.NewEvent).copy(frequency = null) }
        }
        SelectChip("Daily", event.frequency == RecurrenceFrequency.DAILY) {
            onUpdate { (it as Composing.NewEvent).copy(frequency = RecurrenceFrequency.DAILY) }
        }
        SelectChip("Weekdays", event.frequency == RecurrenceFrequency.WEEKDAYS) {
            onUpdate { (it as Composing.NewEvent).copy(frequency = RecurrenceFrequency.WEEKDAYS) }
        }
        SelectChip("Weekly", event.frequency == RecurrenceFrequency.WEEKLY) {
            onUpdate {
                val e = it as Composing.NewEvent
                // Semanal comeca com o dia da ancora ja marcado.
                e.copy(
                    frequency = RecurrenceFrequency.WEEKLY,
                    recurrenceWeekdays = e.recurrenceWeekdays.ifEmpty { setOf(e.startDate.dayOfWeek) },
                )
            }
        }
        SelectChip("Monthly", event.frequency == RecurrenceFrequency.MONTHLY) {
            onUpdate { (it as Composing.NewEvent).copy(frequency = RecurrenceFrequency.MONTHLY) }
        }
    }

    if (event.frequency == RecurrenceFrequency.WEEKLY) {
        Spacer(Modifier.height(spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            DayOfWeek.values().forEach { day ->
                val selected = day in event.recurrenceWeekdays
                SelectChip(day.getDisplayName(TextStyle.NARROW, Locale.getDefault()), selected) {
                    onUpdate {
                        val e = it as Composing.NewEvent
                        val next = if (selected) e.recurrenceWeekdays - day else e.recurrenceWeekdays + day
                        // Nunca deixa a serie semanal sem nenhum dia.
                        e.copy(recurrenceWeekdays = next.ifEmpty { setOf(day) })
                    }
                }
            }
        }
    }

    if (event.frequency != null) {
        DateTimeRow(
            label = "Until",
            date = event.recurrenceUntil,
            time = LocalTime.MIDNIGHT,
            showTime = false,
            onDateClick = onPickUntil,
            onTimeClick = {},
        )
    }
}

/** Chip selecionavel: texto em accent quando marcado, discreto quando nao. */
@Composable
private fun SelectChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Text(
        text = text,
        style = typography.label,
        color = if (selected) colors.accent else colors.textMuted,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceMuted)
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePickerModal(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val colors = DeskHubTheme.colors
    // O DatePicker opera em millis UTC; converte LocalDate <-> UTC meia-noite.
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            }) { Text("OK", color = colors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textMuted) }
        },
    ) {
        DatePicker(state = state)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerModal(initial: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val colors = DeskHubTheme.colors
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) { Text("OK", color = colors.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textMuted) }
        },
        text = { TimePicker(state = state) },
    )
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
            task.dueDate?.let { due ->
                Text(
                    text = "Due " + due.atZone(ZoneId.systemDefault()).format(pickerDateFormat),
                    style = typography.bodySmall,
                    color = colors.textMuted,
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
private fun EventRow(
    event: CalendarEvent,
    editable: Boolean,
    calendarColorHex: String? = null,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    // Cor do calendario de origem; cai para o accent quando ausente ou invalida.
    // visibleOn garante contraste com o fundo do card para a cor nunca sumir
    // (ex.: um calendario de cor quase preta num tema escuro).
    val dotColor = parseHexColor(calendarColorHex)?.visibleOn(colors.surfaceMuted)
        ?: colors.accentSecondary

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
                .background(dotColor),
        )
        Spacer(Modifier.width(spacing.md))
        // Tocar no corpo abre o compositor em modo edicao — so para eventos
        // editaveis; os de calendario somente leitura nao reagem ao toque.
        Column(
            modifier = Modifier
                .weight(1f)
                .then(if (editable) Modifier.clickable(onClick = onEdit) else Modifier),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = event.title,
                    style = typography.body,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (event.seriesId != null) {
                    Spacer(Modifier.width(spacing.xs))
                    Icon(
                        imageVector = Icons.Outlined.Repeat,
                        contentDescription = "Repeats",
                        tint = colors.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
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
        // Calendario somente leitura: sem excluir (nem editar); so exibe o evento.
        if (editable) {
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
}

// Converte "#RRGGBB" (ou "#AARRGGBB") do Google para Color; null se vazio ou
// malformado, para o chamador cair no accent padrao sem quebrar a renderizacao.
private fun parseHexColor(hex: String?): Color? {
    val raw = hex?.trim()?.removePrefix("#") ?: return null
    if (raw.length != 6 && raw.length != 8) return null
    val value = raw.toLongOrNull(16) ?: return null
    val argb = if (raw.length == 6) value or 0xFF000000L else value
    return Color(argb.toInt())
}

private fun luminance(c: Color): Float = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue

// Garante uma separacao minima de luminancia contra [background], misturando a
// cor na direcao do branco (fundo escuro) ou do preto (fundo claro) so o
// suficiente. Mantem o tema circadiano: a mesma cor nunca some, seja de dia ou
// de noite. Devolve a propria cor quando ja contrasta.
private fun Color.visibleOn(background: Color, minSeparation: Float = 0.25f): Color {
    val bg = luminance(background)
    val fg = luminance(this)
    val gap = kotlin.math.abs(fg - bg)
    if (gap >= minSeparation) return this
    val target = if (bg < 0.5f) Color.White else Color.Black
    val reach = kotlin.math.abs(luminance(target) - fg)
    if (reach < 0.001f) return this
    val t = ((minSeparation - gap) / reach).coerceIn(0f, 1f)
    return Color(
        red = red + (target.red - red) * t,
        green = green + (target.green - green) * t,
        blue = blue + (target.blue - blue) * t,
        alpha = alpha,
    )
}
