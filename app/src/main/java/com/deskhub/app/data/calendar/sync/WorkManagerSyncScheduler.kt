package com.deskhub.app.data.calendar.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.deskhub.app.core.sync.SyncScheduler
import java.util.concurrent.TimeUnit

/**
 * Agenda o [CalendarSyncWorker] via WorkManager. Trabalho unico (por
 * [UNIQUE_WORK_NAME]) com politica KEEP: varios pedidos proximos coalescem em
 * uma unica passada enfileirada. So roda com rede ([NetworkType.CONNECTED]) e
 * refaz com backoff exponencial quando o worker pede retry.
 */
class WorkManagerSyncScheduler(context: Context) : SyncScheduler {

    private val workManager = WorkManager.getInstance(context.applicationContext)

    override fun requestSync() {
        val request = OneTimeWorkRequestBuilder<CalendarSyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()

        workManager.enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    private companion object {
        const val UNIQUE_WORK_NAME = "calendar_sync"
        const val BACKOFF_SECONDS = 30L
    }
}
