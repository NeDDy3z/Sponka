package com.neddy.nnotes.sync

import com.neddy.nnotes.platform.PlatformContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// shortcut: syncs run only while the app is open and ignore "Wi-Fi only"; a background service is M5 work if wanted.
internal actual object SyncScheduler {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var now: Job? = null
    private var close: Job? = null
    private var periodic: Job? = null

    @Synchronized
    actual fun enqueue(context: PlatformContext, trigger: String, wifiOnly: Boolean, delaySeconds: Long) {
        if (delaySeconds > 0) {
            close?.cancel()
            close = scope.launch {
                delay(delaySeconds * 1000)
                SyncManager.syncNow(context, trigger)
            }
        } else if (now?.isActive != true) {
            now = scope.launch { SyncManager.syncNow(context, trigger) }
        }
    }

    @Synchronized
    actual fun cancelPendingClose(context: PlatformContext) {
        // A close sync already running is left to finish; only one still waiting goes.
        close?.takeIf { !SyncManager.isRunning }?.cancel()
    }

    @Synchronized
    actual fun schedulePeriodic(context: PlatformContext, intervalMinutes: Long, wifiOnly: Boolean) {
        periodic?.cancel()
        periodic = scope.launch {
            while (isActive) {
                delay(intervalMinutes * 60_000)
                if (!SyncManager.isRunning && SyncManager.isConfigured(context)) SyncManager.syncNow(context, "automatic")
            }
        }
    }

    @Synchronized
    actual fun cancelPeriodic(context: PlatformContext) {
        periodic?.cancel()
        periodic = null
    }
}

// shortcut: no system notifications on desktop yet; the in-app sync status shows progress and errors.
actual object SyncNotifications {
    actual fun showProgress(context: PlatformContext, done: Int, total: Int) {}
    actual fun finish(context: PlatformContext, error: String?) {}
}
