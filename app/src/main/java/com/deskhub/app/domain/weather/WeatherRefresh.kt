package com.deskhub.app.domain.weather

/**
 * Politica de atualizacao do clima, em um unico lugar. Antes a constante de 30
 * minutos aparecia tres vezes (repositorio, HomeViewModel e WeatherViewModel),
 * sem fonte comum: se uma delas mudasse, a tela passaria a pedir rede sem o
 * cache ter expirado (ou o contrario).
 */
object WeatherRefresh {
    /** Idade a partir da qual o cache e considerado velho e vale ir a rede. */
    const val INTERVAL_MS: Long = 30 * 60 * 1000L
}
