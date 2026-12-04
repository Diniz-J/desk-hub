package com.deskhub.app.features.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.domain.model.Note
import com.deskhub.app.domain.repository.NoteRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant

data class NotesUiState(
    val notes: List<Note> = emptyList(),
    val editing: EditingNote? = null,
)

data class EditingNote(
    val id: Long? = null,
    val title: String = "",
    val content: String = "",
    val originalCreatedAt: Instant? = null,
)

class NotesViewModel(private val repository: NoteRepository) : ViewModel() {

    private val editing = MutableStateFlow<EditingNote?>(null)

    val uiState: StateFlow<NotesUiState> = combineNotesWithEditing()

    private fun combineNotesWithEditing(): StateFlow<NotesUiState> =
        kotlinx.coroutines.flow.combine(
            repository.observeAll(),
            editing.asStateFlow(),
        ) { notes, edit -> NotesUiState(notes, edit) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), NotesUiState())

    fun startNew() {
        editing.value = EditingNote()
    }

    fun startEdit(note: Note) {
        editing.value = EditingNote(
            id = note.id,
            title = note.title.orEmpty(),
            content = note.content,
            originalCreatedAt = note.createdAt,
        )
    }

    fun updateTitle(value: String) {
        editing.value = editing.value?.copy(title = value)
    }

    fun updateContent(value: String) {
        editing.value = editing.value?.copy(content = value)
    }

    fun cancel() {
        editing.value = null
    }

    fun save() {
        val current = editing.value ?: return
        if (current.content.isBlank() && current.title.isBlank()) {
            editing.value = null
            return
        }
        val now = Instant.now()
        val note = Note(
            id = current.id ?: 0L,
            title = current.title.trim().ifBlank { null },
            content = current.content.trim(),
            createdAt = current.originalCreatedAt ?: now,
            updatedAt = now,
            associatedDate = null,
        )
        viewModelScope.launch {
            repository.upsert(note)
            editing.value = null
        }
    }

    fun delete(note: Note) {
        viewModelScope.launch {
            repository.delete(note.id)
            if (editing.value?.id == note.id) {
                editing.value = null
            }
        }
    }

    class Factory(private val repository: NoteRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            NotesViewModel(repository) as T
    }
}
