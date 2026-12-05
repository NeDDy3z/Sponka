package com.xnotes.ui

import com.xnotes.platform.PlatformContext

actual object BatteryRestriction {
    actual fun lifted(context: PlatformContext): Boolean = true
    actual fun requestLift(context: PlatformContext) {}
}
