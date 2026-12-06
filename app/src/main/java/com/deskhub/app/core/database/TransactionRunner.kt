package com.deskhub.app.core.database

/**
 * Executa um bloco suspenso dentro de uma transacao do banco. Abstrai o
 * `RoomDatabase.withTransaction` para que os repositorios garantam atomicidade
 * (escrever o evento e enfileirar a operacao pendente juntos) sem depender do
 * tipo do Room — o que os mantem testaveis em JVM com um runner pass-through.
 */
interface TransactionRunner {
    suspend operator fun <T> invoke(block: suspend () -> T): T
}
