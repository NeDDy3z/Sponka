package com.neddy.nnotes.platform

import java.io.File
import org.lwjgl.system.JNI
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.windows.WindowsLibrary

actual fun batteryStates(context: PlatformContext): kotlinx.coroutines.flow.Flow<BatteryState?> = kotlinx.coroutines.flow.flow {
    while (true) {
        emit(batteryState(context))
        kotlinx.coroutines.delay(5_000L)
    }
}

internal fun batteryState(context: PlatformContext): BatteryState? = runCatching {
    if (System.getProperty("os.name").startsWith("Windows")) windowsBattery() else linuxBattery(File("/sys/class/power_supply"))
}.getOrNull()

/** The machine's own battery under [root], skipping a mouse's or a pen's, which report scope "Device". */
internal fun linuxBattery(root: File): BatteryState? {
    val bat = root.listFiles().orEmpty().sortedBy { it.name }.firstOrNull { d ->
        File(d, "type").readOrNull() == "Battery" && File(d, "scope").readOrNull() != "Device" && File(d, "capacity").exists()
    } ?: return null
    val level = File(bat, "capacity").readOrNull()?.toIntOrNull() ?: return null
    val status = File(bat, "status").readOrNull()
    return BatteryState(level.coerceIn(0, 100), status == "Charging" || status == "Full")
}

private fun File.readOrNull(): String? = runCatching { readText().trim() }.getOrNull()

// SYSTEM_POWER_STATUS: ACLineStatus, BatteryFlag, BatteryLifePercent bytes, then two DWORDs.
private fun windowsBattery(): BatteryState? = WindowsLibrary("kernel32").use { k32 ->
    MemoryStack.stackPush().use { stack ->
        val status = stack.calloc(12)
        if (JNI.callPI(org.lwjgl.system.MemoryUtil.memAddress(status), k32.getFunctionAddress("GetSystemPowerStatus")) == 0) return null
        val flag = status.get(1).toInt() and 0xff
        val percent = status.get(2).toInt() and 0xff
        if (flag == 128 || flag == 255 || percent > 100) return null // no battery, or unknown
        BatteryState(percent, status.get(0).toInt() == 1)
    }
}
