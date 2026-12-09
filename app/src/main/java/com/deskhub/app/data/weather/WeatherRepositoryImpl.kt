package com.deskhub.app.data.weather

import com.deskhub.app.data.weather.dto.CurrentDto
import com.deskhub.app.data.weather.dto.DailyDto
import com.deskhub.app.data.weather.dto.ForecastDto
import com.deskhub.app.data.weather.dto.GeocodingResultDto
import com.deskhub.app.data.weather.dto.HourlyDto
import com.deskhub.app.data.weather.local.SelectedLocationEntity
import com.deskhub.app.data.weather.local.WeatherCacheEntity
import com.deskhub.app.data.weather.local.WeatherDao
import com.deskhub.app.domain.weather.CurrentWeather
import com.deskhub.app.domain.weather.DailyForecast
import com.deskhub.app.domain.weather.HourlyForecast
import com.deskhub.app.domain.weather.Weather
import com.deskhub.app.domain.weather.WeatherLocation
import com.deskhub.app.domain.weather.WeatherMapper
import com.deskhub.app.domain.weather.WeatherRefresh
import com.deskhub.app.domain.weather.WeatherRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Implementacao da camada de clima sobre o Open-Meteo, com cache offline-first
 * no Room. A localizacao selecionada e o ultimo forecast ficam persistidos; a
 * leitura serve o cache quando esta fresco (< [WeatherRefresh.INTERVAL_MS]) ou
 * quando a rede falha, e so vai a rede quando o cache esta velho, ausente,
 * ilegivel, de outra localizacao, ou quando [getWeather] e chamado com
 * forceRefresh.
 *
 * Todo o trabalho roda em [ioDispatcher]: a serializacao do forecast (um payload
 * de 7 dias tem ~170 entradas horarias) nao pode acontecer na thread que o
 * chamador oferecer, que para um viewModelScope e a Main.
 *
 * [currentTimeMillis] existe para o teste poder fixar o relogio e exercitar a
 * fronteira de expiracao sem depender do tempo de execucao.
 */
class WeatherRepositoryImpl(
    private val weatherApi: WeatherApi,
    private val geocodingApi: GeocodingApi,
    private val weatherDao: WeatherDao,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val currentTimeMillis: () -> Long = System::currentTimeMillis,
) : WeatherRepository {

    override suspend fun getSelectedLocation(): WeatherLocation? = withContext(ioDispatcher) {
        weatherDao.getSelectedLocation()?.toDomain()
    }

    override suspend fun setSelectedLocation(location: WeatherLocation) {
        withContext(ioDispatcher) {
            weatherDao.upsertSelectedLocation(location.toSelectedEntity())
        }
    }

    override suspend fun getWeather(
        location: WeatherLocation,
        forceRefresh: Boolean,
    ): Result<Weather> = withContext(ioDispatcher) {
        // Só interessa cache desta localizacao; o de outra cidade e tratado como
        // ausente, para nunca servir o clima do lugar errado.
        val entry = weatherDao.getCache()?.takeIf {
            it.latitude == location.latitude && it.longitude == location.longitude
        }

        // Cache fresco para a mesma localizacao: serve sem ir a rede. Se o JSON
        // gravado nao mapear (schema antigo depois de um update, linha
        // truncada), trata como cache ausente e segue para a rede, em vez de
        // devolver failure e travar a tela ate o cache envelhecer.
        if (!forceRefresh && entry != null && !isStale(entry.observedAtEpochMs)) {
            decodeCache(entry, location)?.let { return@withContext Result.success(it) }
        }

        // Caso contrario tenta a rede; se falhar, cai para o cache (mesmo velho),
        // sem apaga-lo, quando ele existe e e legivel para esta localizacao.
        runCatchingWeather { fetchAndCache(location) }
            .recoverCatching { error -> decodeCache(entry, location) ?: throw error }
    }

    override suspend fun searchLocations(query: String): Result<List<WeatherLocation>> {
        // A validacao vive aqui e nao so na UI: uma query vazia e um 400 garantido
        // no Open-Meteo, e qualquer chamador futuro herda a protecao.
        val term = query.trim()
        if (term.isEmpty()) return Result.success(emptyList())
        return withContext(ioDispatcher) {
            runCatchingWeather {
                geocodingApi
                    .search(name = term, language = Locale.getDefault().language)
                    .results
                    .orEmpty()
                    .map { it.toDomain() }
            }
        }
    }

    private suspend fun fetchAndCache(location: WeatherLocation): Weather {
        val dto = weatherApi.getForecast(location.latitude, location.longitude)
        val observedAtMs = currentTimeMillis()
        // Mapeia ANTES de gravar: uma resposta malformada (200 sem o bloco
        // current, por exemplo) nao pode ser persistida com timestamp novo. Se
        // fosse, a chamada seguinte veria um cache "fresco" ilegivel e a tela
        // ficaria indisponivel por 30 minutos mesmo com a rede boa.
        val weather = dto.toDomain(location, Instant.ofEpochMilli(observedAtMs))
        weatherDao.upsertCache(
            WeatherCacheEntity(
                latitude = location.latitude,
                longitude = location.longitude,
                forecastJson = json.encodeToString(dto),
                observedAtEpochMs = observedAtMs,
            ),
        )
        return weather
    }

    /** Cache mapeado, ou null quando ausente ou ilegivel. Nunca lanca. */
    private fun decodeCache(entry: WeatherCacheEntity?, location: WeatherLocation): Weather? =
        entry?.let { runCatchingWeather { it.toDomain(location, json) }.getOrNull() }

    private fun isStale(observedAtEpochMs: Long): Boolean {
        val age = currentTimeMillis() - observedAtEpochMs
        // Idade negativa significa que o relogio do aparelho recuou (correcao de
        // NTP, troca manual de data). Sem este piso o cache ficaria eternamente
        // "fresco" e o app nunca mais buscaria clima novo.
        return age < 0L || age >= WeatherRefresh.INTERVAL_MS
    }

    companion object {
        /** Intervalo de atualizacao enquanto a tela de clima esta ativa. */
        const val REFRESH_INTERVAL_MS = WeatherRefresh.INTERVAL_MS
    }
}

// Como runCatching, mas re-lanca CancellationException para nao quebrar o
// cancelamento estruturado de corrotinas: o cancelamento do escopo do chamador
// nao pode virar Result.failure (seria tratado como erro de rede).
private inline fun <T> runCatchingWeather(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

// Mapeamento cache/DTO -> dominio. Os arrays paralelos da API podem ter
// tamanhos diferentes e conter nulos, entao cada posicao sem o dado essencial
// (carimbo de tempo e temperatura) e descartada. Preencher com 0.0 colocaria
// "0 grau" na faixa de horas de um dia de 30 graus, indistinguivel de medicao
// real.

private fun WeatherCacheEntity.toDomain(location: WeatherLocation, json: Json): Weather =
    json.decodeFromString<ForecastDto>(forecastJson)
        .toDomain(location, Instant.ofEpochMilli(observedAtEpochMs))

private fun ForecastDto.toDomain(location: WeatherLocation, observedAt: Instant): Weather = Weather(
    location = location,
    current = requireNotNull(current) { "Open-Meteo retornou sem bloco current" }.toDomain(),
    hourly = hourly?.toDomain().orEmpty(),
    daily = daily?.toDomain().orEmpty(),
    observedAt = observedAt,
    utcOffsetSeconds = utcOffsetSeconds,
)

private fun CurrentDto.toDomain(): CurrentWeather = CurrentWeather(
    temperature = temperature,
    apparentTemperature = apparentTemperature,
    humidity = humidity,
    precipitation = precipitation,
    windSpeed = windSpeed,
    isDay = isDay == 1,
    // Usa a precipitacao medida para nao mostrar garoa num dia seco (ver mapper).
    condition = WeatherMapper.currentConditionFor(weatherCode, precipitation),
)

private fun HourlyDto.toDomain(): List<HourlyForecast> =
    time.indices.mapNotNull { i ->
        val at = time[i].toLocalDateTimeOrNull() ?: return@mapNotNull null
        val temperature = temperature.getOrNull(i) ?: return@mapNotNull null
        HourlyForecast(
            time = at,
            temperature = temperature,
            precipitationProbability = precipitationProbability.getOrNull(i) ?: 0,
            condition = WeatherMapper.conditionFor(weatherCode.getOrNull(i) ?: UNMAPPED_WMO_CODE),
        )
    }

private fun DailyDto.toDomain(): List<DailyForecast> =
    time.indices.mapNotNull { i ->
        val date = time[i].toLocalDateOrNull() ?: return@mapNotNull null
        val max = temperatureMax.getOrNull(i) ?: return@mapNotNull null
        val min = temperatureMin.getOrNull(i) ?: return@mapNotNull null
        DailyForecast(
            date = date,
            temperatureMax = max,
            temperatureMin = min,
            precipitationProbabilityMax = precipitationProbabilityMax.getOrNull(i) ?: 0,
            uvIndexMax = uvIndexMax.getOrNull(i) ?: 0.0,
            condition = WeatherMapper.conditionFor(weatherCode.getOrNull(i) ?: UNMAPPED_WMO_CODE),
            sunrise = sunrise.getOrNull(i)?.toLocalDateTimeOrNull(),
            sunset = sunset.getOrNull(i)?.toLocalDateTimeOrNull(),
        )
    }

/** Codigo fora da tabela WMO, que [WeatherMapper] resolve como UNKNOWN. */
private const val UNMAPPED_WMO_CODE = -1

// Um carimbo malformado derruba apenas a sua propria posicao, nao o payload.
private fun String.toLocalDateTimeOrNull(): LocalDateTime? =
    try {
        LocalDateTime.parse(this)
    } catch (e: DateTimeParseException) {
        null
    }

private fun String.toLocalDateOrNull(): LocalDate? =
    try {
        LocalDate.parse(this)
    } catch (e: DateTimeParseException) {
        null
    }

private fun GeocodingResultDto.toDomain(): WeatherLocation = WeatherLocation(
    name = name,
    admin1 = admin1,
    country = country,
    latitude = latitude,
    longitude = longitude,
)

private fun SelectedLocationEntity.toDomain(): WeatherLocation = WeatherLocation(
    name = name,
    admin1 = admin1,
    country = country,
    latitude = latitude,
    longitude = longitude,
)

private fun WeatherLocation.toSelectedEntity(): SelectedLocationEntity = SelectedLocationEntity(
    name = name,
    admin1 = admin1,
    country = country,
    latitude = latitude,
    longitude = longitude,
)
