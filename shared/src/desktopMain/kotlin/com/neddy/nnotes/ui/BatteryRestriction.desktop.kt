package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.PlatformContext

actual object BatteryRestriction {
    actual fun lifted(context: PlatformContext): Boolean = true
    actual fun requestLift(context: PlatformContext) {}
}
