package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.PlatformContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.neddy.nnotes.platform.LocalPlatformContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Whether the system lets the app run in the background without battery limits, which background sync needs. */
expect object BatteryRestriction {
    fun lifted(context: PlatformContext): Boolean

    /** Asks the system to lift the limit, through whatever settings screen it has. */
    fun requestLift(context: PlatformContext)
}

@Composable
fun rememberBatteryUnrestricted(): Boolean {
    val context = LocalPlatformContext.current
    return rememberOnResume { BatteryRestriction.lifted(context) }
}

/** [check] run again on every resume, so the answer follows a change made in the system settings. */
@Composable
fun <T> rememberOnResume(check: () -> T): T {
    var value by remember { mutableStateOf(check()) }
    LifecycleResumeEffect(Unit) {
        value = check()
        onPauseOrDispose {}
    }
    return value
}
