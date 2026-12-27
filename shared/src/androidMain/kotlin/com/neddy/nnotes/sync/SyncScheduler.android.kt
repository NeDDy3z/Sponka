package com.neddy.nnotes.sync

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.neddy.nnotes.platform.PlatformContext
import java.util.concurrent.TimeUnit

internal actual object SyncScheduler {
    private const val WORK_NAME = "cloud_periodic_sync_2"
    /** The one-off job note close and app open start; one at a time, kept alive when the app goes to the background. */
    private const val NOW_WORK_NAME = "cloud_sync_now"
    private const val CLOSE_WORK_NAME = "cloud_sync_close"
    /** Old job names whose stored worker class no longer exists: Filen-only sync, and the com.xnotes package. */
    private val LEGACY_WORK_NAMES = listOf("filen_periodic_sync", "cloud_periodic_sync")

    private fun network(wifiOnly: Boolean) = Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build()

    actual fun enqueue(context: PlatformContext, trigger: String, wifiOnly: Boolean, delaySeconds: Long) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(network(wifiOnly))
            .setInputData(workDataOf(SyncWorker.TRIGGER to trigger))
            // Expedited work cannot be delayed.
            .apply { if (delaySeconds > 0) setInitialDelay(delaySeconds, TimeUnit.SECONDS) else setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
            .build()
        val wm = WorkManager.getInstance(context)
        if (delaySeconds > 0) wm.enqueueUniqueWork(CLOSE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        else wm.enqueueUniqueWork(NOW_WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    actual fun cancelPendingClose(context: PlatformContext) {
        val wm = WorkManager.getInstance(context)
        // Only one still waiting: a close sync already running is left to finish.
        if (wm.getWorkInfosForUniqueWork(CLOSE_WORK_NAME).get().any { it.state == WorkInfo.State.ENQUEUED }) {
            wm.cancelUniqueWork(CLOSE_WORK_NAME)
        }
    }

    actual fun schedulePeriodic(context: PlatformContext, intervalMinutes: Long, wifiOnly: Boolean) {
        val wm = WorkManager.getInstance(context)
        LEGACY_WORK_NAMES.forEach { wm.cancelUniqueWork(it) }
        val request = PeriodicWorkRequestBuilder<SyncWorker>(intervalMinutes, TimeUnit.MINUTES)
            .setConstraints(network(wifiOnly))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    actual fun cancelPeriodic(context: PlatformContext) {
        val wm = WorkManager.getInstance(context)
        LEGACY_WORK_NAMES.forEach { wm.cancelUniqueWork(it) }
        wm.cancelUniqueWork(WORK_NAME)
    }
}
