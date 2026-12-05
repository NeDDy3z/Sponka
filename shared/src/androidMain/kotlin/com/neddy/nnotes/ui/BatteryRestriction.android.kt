package com.neddy.nnotes.ui

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import com.neddy.nnotes.platform.PlatformContext

/** Whether Android lets the app run in the background without battery limits, which background sync needs. */
actual object BatteryRestriction {
    actual fun lifted(context: PlatformContext): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Asks with the system dialog, or opens the battery settings list where a device has no such dialog. */
    actual fun requestLift(context: PlatformContext) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
        }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }
}
