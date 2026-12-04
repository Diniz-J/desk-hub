package com.deskhub.app.domain.weather

/**
 * Contrato da camada de clima. A implementacao busca dados no Open-Meteo e,
 * na fase de persistencia, passara a servir cache offline. Retorna [Result]
 * para o chamador decidir o fallback (ex.: exibir cache) sem lidar com
 * excecoes de rede.
 */
interface WeatherRepository {
    suspend fun getWeather(location: WeatherLocation): Result<Weather>
    suspend fun searchLocations(query: String): Result<List<WeatherLocation>>
}
