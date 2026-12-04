package com.deskhub.app.domain.weather

/**
 * Contrato da camada de clima. A implementacao busca dados no Open-Meteo e,
 * na fase de persistencia, passara a servir cache offline. Retorna [Result]
 * para o chamador decidir o fallback (ex.: exibir cache) sem lidar com
 * excecoes de rede.
 */
interface WeatherRepository {
    /** Localizacao de clima selecionada e persistida, ou null se nenhuma. */
    suspend fun getSelectedLocation(): WeatherLocation?

    /** Define e persiste a localizacao de clima selecionada. */
    suspend fun setSelectedLocation(location: WeatherLocation)

    /**
     * Clima da [location], com cache offline-first: serve o cache quando ele
     * esta fresco ou quando a rede falha, e so vai a rede quando o cache esta
     * velho, ausente, de outra localizacao, ou quando [forceRefresh] e true.
     */
    suspend fun getWeather(location: WeatherLocation, forceRefresh: Boolean = false): Result<Weather>

    suspend fun searchLocations(query: String): Result<List<WeatherLocation>>
}
