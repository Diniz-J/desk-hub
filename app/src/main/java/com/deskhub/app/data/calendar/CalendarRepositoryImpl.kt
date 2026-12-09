package com.deskhub.app.data.calendar

import com.deskhub.app.data.calendar.auth.CalendarAuthClient
import com.deskhub.app.data.local.dao.CalendarDao
import com.deskhub.app.data.local.entity.CalendarEntity
import com.deskhub.app.domain.model.Calendar
import com.deskhub.app.domain.repository.CalendarRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import retrofit2.HttpException
import java.io.IOException

class CalendarRepositoryImpl(
    private val api: CalendarApi,
    private val calendarDao: CalendarDao,
    private val authClient: CalendarAuthClient,
) : CalendarRepository {

    override fun observeCalendars(): Flow<List<Calendar>> =
        calendarDao.observeAll().map { list -> list.map(CalendarEntity::toDomain) }

    override suspend fun all(): List<Calendar> =
        calendarDao.getAll().map(CalendarEntity::toDomain)

    override suspend fun setSelected(calendarId: String, selected: Boolean) {
        calendarDao.setSelected(calendarId, selected)
    }

    override suspend fun refreshFromGoogle(): Boolean {
        // Sem conexao: nada a buscar (evita 401 em loop).
        if (authClient.peekAccessToken() == null) return false

        val fetched = mutableListOf<com.deskhub.app.data.calendar.dto.CalendarListEntryDto>()
        var pageToken: String? = null
        try {
            do {
                val response = api.listCalendars(pageToken = pageToken)
                fetched += response.items
                pageToken = response.nextPageToken
            } while (pageToken != null)
        } catch (e: IOException) {
            return true
        } catch (e: HttpException) {
            return e.code() in 500..599
        }

        val existing = calendarDao.getAll().associateBy { it.id }
        val valid = fetched.filter { it.id != null && it.deleted != true }
        val merged = valid.map { dto ->
            val id = dto.id!!
            CalendarEntity(
                id = id,
                summary = dto.summaryOverride ?: dto.summary ?: id,
                colorHex = dto.backgroundColor,
                accessRole = dto.accessRole ?: Calendar.ACCESS_READER,
                // Preserva a escolha do usuario; na primeira descoberta, so o
                // primary ja nasce selecionado (mantem o comportamento anterior).
                selected = existing[id]?.selected ?: (dto.primary == true),
            )
        }
        calendarDao.upsertAll(merged)
        calendarDao.deleteNotIn(valid.map { it.id!! })
        return false
    }
}
