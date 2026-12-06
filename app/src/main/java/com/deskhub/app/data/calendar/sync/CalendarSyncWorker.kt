package com.deskhub.app.data.calendar.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.deskhub.app.DeskHubApplication

/**
 * Casca do WorkManager sobre o [CalendarSyncEngine]: resolve as dependencias via
 * ServiceLocator e traduz o resultado da passada para o contrato do WorkManager.
 * A logica de verdade esta no engine (testavel em JVM).
 */
class CalendarSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val engine = (applicationContext as DeskHubApplication).serviceLocator.calendarSyncEngine
        return when (engine.sync()) {
            SyncResult.SUCCESS -> Result.success()
            SyncResult.RETRY -> Result.retry()
        }
    }
}
