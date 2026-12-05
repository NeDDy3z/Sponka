package com.neddy.nnotes.sync

import com.neddy.nnotes.platform.PlatformContext
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters

/** Background sync with the selected service: the periodic job, and the one-off job on note close or open.
 * The periodic job retries with backoff, so a flaky network recovers. */
class SyncWorker(context: PlatformContext, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!SyncManager.isConfigured(applicationContext)) return Result.success()
        val trigger = inputData.getString(TRIGGER)
        if (trigger == null && SyncManager.isRunning) return Result.success() // the periodic turn is muted while one runs
        return SyncManager.syncNow(applicationContext, trigger ?: "automatic").fold(
            { Result.success() },
            // Only the periodic job backs off and retries: a one-off one waiting to retry would mute every later trigger.
            { if (trigger == null) Result.retry() else Result.success() },
        )
    }

    // The notification an expedited sync shows on Android 11 and older, where it runs as a foreground service.
    override suspend fun getForegroundInfo(): ForegroundInfo =
        ForegroundInfo(SyncNotifications.PROGRESS_ID, SyncNotifications.progress(applicationContext, 0, 0))

    companion object {
        const val TRIGGER = "trigger"
    }
}
