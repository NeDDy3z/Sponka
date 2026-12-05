package com.neddy.nnotes.platform

/** How much memory this device has, for sizing what the app keeps cached. */
expect object DeviceMemory {
    /** The device's memory in bytes, 0 when the system will not say. */
    fun total(context: PlatformContext): Long
}
