package com.deskhub.app.di

import android.content.Context
import com.deskhub.app.core.database.DeskHubDatabase
import com.deskhub.app.core.datastore.PreferencesRepository
import com.deskhub.app.data.repository.EventRepositoryImpl
import com.deskhub.app.data.repository.NoteRepositoryImpl
import com.deskhub.app.data.repository.TaskRepositoryImpl
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.NoteRepository
import com.deskhub.app.domain.repository.TaskRepository

/**
 * Lightweight dependency wiring. The product is small enough that Hilt would
 * add more build and cognitive overhead than it would save. If the graph
 * grows (multiple feature modules, workers with injected deps, tests needing
 * fakes across many classes), swap this for Hilt or Koin without changing
 * any callers — they already receive their repositories by constructor.
 */
class ServiceLocator(context: Context) {
    val database: DeskHubDatabase = DeskHubDatabase.build(context)

    val preferencesRepository: PreferencesRepository = PreferencesRepository(context)

    val noteRepository: NoteRepository = NoteRepositoryImpl(database.noteDao())
    val taskRepository: TaskRepository = TaskRepositoryImpl(database.taskDao())
    val eventRepository: EventRepository = EventRepositoryImpl(database.eventDao())
}
