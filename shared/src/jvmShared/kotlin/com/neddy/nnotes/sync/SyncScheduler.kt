package com.neddy.nnotes.sync

import com.neddy.nnotes.platform.PlatformContext

/** Runs [SyncManager.syncNow] in the background: now, after a delay, or every so often. */
internal expect object SyncScheduler {
    /** One sync for [trigger]; a delayed one replaces the delayed one before it, an immediate one is dropped while another waits. */
    fun enqueue(context: PlatformContext, trigger: String, wifiOnly: Boolean, delaySeconds: Long)

    /** Drops a delayed sync that has not started yet. */
    fun cancelPendingClose(context: PlatformContext)
    fun schedulePeriodic(context: PlatformContext, intervalMinutes: Long, wifiOnly: Boolean)
    fun cancelPeriodic(context: PlatformContext)
}

/** The ongoing notice while a sync runs, and the one left behind when a sync fails. */
expect object SyncNotifications {
    /** [total] 0 means the files are still being listed. */
    fun showProgress(context: PlatformContext, done: Int, total: Int)

    /** Ends the progress notice and posts [error] in its place, or clears an earlier failure once a sync goes through. */
    fun finish(context: PlatformContext, error: String?)
}
