package com.mlbb.plus.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * The periodic game-data check.
 *
 * WorkManager runs it with the network constraint in place, so the job only starts
 * when the device is online, and the system decides when to run it (it survives a
 * reboot and a doze). The work itself is the same all-or-nothing update the manual
 * button runs.
 */
class GameDataUpdateWorker(
    context: Context,
    params: WorkerParameters
) : Worker(context, params) {

    override fun doWork(): Result {
        return when (GameDataUpdater(applicationContext).update()) {
            is GameDataUpdateResult.Success -> Result.success()
            // A failed run installed nothing, so trying again later is safe.
            is GameDataUpdateResult.Failed -> Result.retry()
        }
    }
}

/**
 * Schedules and cancels the periodic check.
 *
 * The job is unique: scheduling it twice keeps the one that is already queued, so
 * the interval never gets shorter by accident.
 */
object GameDataUpdateScheduler {

    private const val WORK_NAME = "mlbb_plus_game_data_update"
    private const val INTERVAL_HOURS = 6L
    private const val BACKOFF_MINUTES = 30L

    /** Starts or stops the periodic check, following the player's choice. */
    fun sync(context: Context, enabled: Boolean) {
        if (enabled) schedule(context) else cancel(context)
    }

    /** Queues the periodic check. */
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<GameDataUpdateWorker>(INTERVAL_HOURS, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.LINEAR, BACKOFF_MINUTES, TimeUnit.MINUTES)
            .build()
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }

    /** Removes the periodic check. */
    fun cancel(context: Context) {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME) }
    }
}
