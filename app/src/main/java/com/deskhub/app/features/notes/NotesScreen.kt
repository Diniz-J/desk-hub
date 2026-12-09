package com.deskhub.app.features.notes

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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deskhub.app.core.design.ConfirmDialog
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.domain.model.Note
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun NotesScreen(serviceLocator: ServiceLocator, modifier: Modifier = Modifier) {
    val vm: NotesViewModel = viewModel(factory = NotesViewModel.Factory(serviceLocator.noteRepository))
    val state by vm.uiState.collectAsStateWithLifecycle()
    NotesContent(
        state = state,
        onStartNew = vm::startNew,
        onStartEdit = vm::startEdit,
        onTitleChange = vm::updateTitle,
        onContentChange = vm::updateContent,
        onSave = vm::save,
        onCancel = vm::cancel,
        onDelete = vm::delete,
        modifier = modifier,
    )
}

@Composable
fun NotesContent(
    state: NotesUiState,
    onStartNew: () -> Unit,
    onStartEdit: (Note) -> Unit,
    onTitleChange: (String) -> Unit,
    onContentChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDelete: (Note) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = DeskHubTheme.spacing
    val typography = DeskHubTheme.typography
    val colors = DeskHubTheme.colors

    // Confirmacoes: excluir nota e descartar edicao nao salva.
    var pendingNoteDelete by remember { mutableStateOf<Note?>(null) }
    var confirmCancel by remember { mutableStateOf(false) }

    // Snapshot do estado inicial do editor (por sessao) para so confirmar o
    // cancelamento quando houver mudanca nao salva.
    val editing = state.editing
    val editorSession = editing?.let { "note-${it.id ?: "new"}" } ?: "none"
    val initialEditing = remember(editorSession) { editing }
    val editorDirty = editing != null && editing != initialEditing

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
    ) {
        SectionHeader(title = "Notes", action = "New note", onAction = onStartNew)

        Spacer(Modifier.height(spacing.lg))

        if (state.editing != null) {
            NoteEditor(
                editing = state.editing,
                onTitleChange = onTitleChange,
                onContentChange = onContentChange,
                onSave = onSave,
                // So pergunta se houver algo nao salvo; senao cancela direto.
                onCancel = { if (editorDirty) confirmCancel = true else onCancel() },
            )
            Spacer(Modifier.height(spacing.lg))
        }

        if (state.notes.isEmpty() && state.editing == null) {
            Text(
                text = "Nothing on the pad yet. Tap New note to jot something down.",
                style = typography.body,
                color = colors.textSecondary,
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(spacing.md),
                contentPadding = PaddingValues(bottom = spacing.xl),
            ) {
                items(items = state.notes, key = { it.id }) { note ->
                    NoteRow(
                        note = note,
                        onClick = { onStartEdit(note) },
                        onDelete = { pendingNoteDelete = note },
                    )
                }
            }
        }

        pendingNoteDelete?.let { note ->
            val label = note.title?.takeIf { it.isNotBlank() }
            ConfirmDialog(
                title = "Delete note",
                message = label?.let { "Delete \"$it\"?" } ?: "Delete this note?",
                confirmLabel = "Delete",
                onConfirm = { onDelete(note); pendingNoteDelete = null },
                onDismiss = { pendingNoteDelete = null },
            )
        }

        if (confirmCancel) {
            ConfirmDialog(
                title = "Discard changes?",
                message = "Your unsaved changes will be lost.",
                confirmLabel = "Discard",
                onConfirm = { onCancel(); confirmCancel = false },
                onDismiss = { confirmCancel = false },
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, action: String, onAction: () -> Unit) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = typography.headline,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .clickable { onAction() }
                .padding(horizontal = spacing.md, vertical = spacing.sm),
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                tint = colors.textPrimary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(spacing.xs))
            Text(action, style = typography.label, color = colors.textPrimary)
        }
    }
}

@Composable
private fun NoteEditor(
    editing: EditingNote,
    onTitleChange: (String) -> Unit,
    onContentChange: (String) -> Unit,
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
        OutlinedTextField(
            value = editing.title,
            onValueChange = onTitleChange,
            placeholder = { Text("Title (optional)", color = colors.textMuted) },
            textStyle = typography.title.copy(color = colors.textPrimary),
            singleLine = true,
            colors = quietFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(spacing.sm))
        OutlinedTextField(
            value = editing.content,
            onValueChange = onContentChange,
            placeholder = { Text("What's on your mind?", color = colors.textMuted) },
            textStyle = typography.body.copy(color = colors.textPrimary),
            colors = quietFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
        )
        Spacer(Modifier.height(spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            TextButton(onClick = onCancel) {
                Text("Cancel", color = colors.textMuted)
            }
            TextButton(onClick = onSave) {
                Text("Save", color = colors.accent, fontWeight = FontWeight.Medium)
            }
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
private fun NoteRow(note: Note, onClick: () -> Unit, onDelete: () -> Unit) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceMuted)
            .clickable(onClick = onClick)
            .padding(spacing.lg),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(colors.accent),
        )
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            if (!note.title.isNullOrBlank()) {
                Text(
                    text = note.title,
                    style = typography.title,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(spacing.xs))
            }
            Text(
                text = note.content,
                style = typography.body,
                color = colors.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = note.updatedAt.atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.getDefault())),
                style = typography.label,
                color = colors.textMuted,
            )
        }
        Icon(
            imageVector = Icons.Outlined.Delete,
            contentDescription = "Delete",
            tint = colors.textMuted,
            modifier = Modifier
                .padding(start = spacing.md)
                .size(20.dp)
                .clickable(onClick = onDelete),
        )
    }
}
