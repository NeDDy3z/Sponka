package com.neddy.nnotes.platform

import java.lang.management.ManagementFactory

actual object DeviceMemory {
    actual fun total(context: PlatformContext): Long =
        (ManagementFactory.getOperatingSystemMXBean() as? com.sun.management.OperatingSystemMXBean)?.totalMemorySize ?: 0L
}
