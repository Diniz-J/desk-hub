package com.deskhub.app.di

import android.content.Context
import com.deskhub.app.core.database.DeskHubDatabase
import com.deskhub.app.core.datastore.PreferencesRepository
import com.deskhub.app.data.calendar.auth.CalendarAuthClient
import com.deskhub.app.data.calendar.auth.CalendarConnectionStore
import com.deskhub.app.data.calendar.auth.GoogleCalendarAuthClient
import com.deskhub.app.data.repository.EventRepositoryImpl
import com.deskhub.app.data.repository.NoteRepositoryImpl
import com.deskhub.app.data.repository.TaskRepositoryImpl
import com.deskhub.app.data.weather.GeocodingApi
import com.deskhub.app.data.weather.WeatherApi
import com.deskhub.app.data.weather.WeatherRepositoryImpl
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.NoteRepository
import com.deskhub.app.domain.repository.TaskRepository
import com.deskhub.app.domain.weather.WeatherRepository
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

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

    // Autorizacao da conta Google para o Calendar (Google Identity Services).
    val calendarAuthClient: CalendarAuthClient =
        GoogleCalendarAuthClient(context, CalendarConnectionStore(context))

    val noteRepository: NoteRepository = NoteRepositoryImpl(database.noteDao())
    val taskRepository: TaskRepository = TaskRepositoryImpl(database.taskDao())
    val eventRepository: EventRepository = EventRepositoryImpl(database.eventDao())

    // Clima (Open-Meteo). JSON tolerante a campos novos/ausentes da API.
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonConverter = json.asConverterFactory("application/json".toMediaType())

    private val weatherApi: WeatherApi = Retrofit.Builder()
        .baseUrl(WeatherApi.BASE_URL)
        .addConverterFactory(jsonConverter)
        .build()
        .create(WeatherApi::class.java)

    private val geocodingApi: GeocodingApi = Retrofit.Builder()
        .baseUrl(GeocodingApi.BASE_URL)
        .addConverterFactory(jsonConverter)
        .build()
        .create(GeocodingApi::class.java)

    val weatherRepository: WeatherRepository =
        WeatherRepositoryImpl(weatherApi, geocodingApi, database.weatherDao(), json)
}
