package com.deskhub.app.data.calendar

import com.deskhub.app.data.calendar.dto.CalendarListResponseDto
import com.deskhub.app.data.calendar.dto.EventListResponseDto
import com.deskhub.app.data.calendar.dto.GoogleEventDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Recurso Events da Google Calendar API v3. O DeskHub opera sempre sobre o
 * calendario [PRIMARY] (o principal da conta autorizada). O Bearer e injetado
 * pelo CalendarAuthInterceptor, fora daqui.
 *
 * O [list] suporta tanto o pull completo (via timeMin/pageToken) quanto o
 * incremental (via syncToken); a documentacao do Google proibe combinar
 * syncToken com a maioria dos demais filtros, entao o chamador envia um ou
 * outro. [delete] e [patch] levam If-Match com o etag para idempotencia e
 * deteccao de conflito (412 quando a versao do servidor mudou).
 *
 * Insert/patch/delete retornam Response<...> para o chamador inspecionar o
 * status (ex.: 412 Precondition Failed, 410 Gone) sem desserializar o corpo.
 */
interface CalendarApi {
    // Lista os calendarios da conta autorizada. Usado pela tela de selecao e pelo
    // pull multi-calendario. minAccessRole = "reader" cobre leitura e escrita.
    @GET("users/me/calendarList")
    suspend fun listCalendars(
        @Query("pageToken") pageToken: String? = null,
        @Query("minAccessRole") minAccessRole: String? = "reader",
        @Query("showHidden") showHidden: Boolean? = null,
    ): CalendarListResponseDto

    @GET("calendars/{calendarId}/events")
    suspend fun listEvents(
        @Path("calendarId") calendarId: String = PRIMARY,
        @Query("syncToken") syncToken: String? = null,
        @Query("pageToken") pageToken: String? = null,
        @Query("timeMin") timeMin: String? = null,
        @Query("timeMax") timeMax: String? = null,
        @Query("showDeleted") showDeleted: Boolean? = null,
        @Query("singleEvents") singleEvents: Boolean = true,
        @Query("maxResults") maxResults: Int = 250,
    ): EventListResponseDto

    @GET("calendars/{calendarId}/events/{eventId}")
    suspend fun getEvent(
        @Path("eventId") eventId: String,
        @Path("calendarId") calendarId: String = PRIMARY,
    ): GoogleEventDto

    @POST("calendars/{calendarId}/events")
    suspend fun insertEvent(
        @Body event: GoogleEventDto,
        @Path("calendarId") calendarId: String = PRIMARY,
    ): GoogleEventDto

    @PATCH("calendars/{calendarId}/events/{eventId}")
    suspend fun patchEvent(
        @Path("eventId") eventId: String,
        @Body event: GoogleEventDto,
        @Header("If-Match") etag: String? = null,
        @Path("calendarId") calendarId: String = PRIMARY,
    ): GoogleEventDto

    @DELETE("calendars/{calendarId}/events/{eventId}")
    suspend fun deleteEvent(
        @Path("eventId") eventId: String,
        @Header("If-Match") etag: String? = null,
        @Path("calendarId") calendarId: String = PRIMARY,
    ): Response<Unit>

    companion object {
        /** Calendario principal da conta autorizada. */
        const val PRIMARY = "primary"
    }
}
