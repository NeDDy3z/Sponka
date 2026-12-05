package com.neddy.nnotes.platform

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryTest {
    private val root = Files.createTempDirectory("power").toFile()

    private fun supply(name: String, vararg files: Pair<String, String>) {
        val d = File(root, name).apply { mkdirs() }
        files.forEach { (f, v) -> File(d, f).writeText("$v\n") }
    }

    @Test
    fun skipsAMouseBatteryAndReadsTheLaptops() {
        supply("hidpp_battery_0", "type" to "Battery", "scope" to "Device", "capacity" to "40", "status" to "Discharging")
        supply("AC", "type" to "Mains", "online" to "1")
        assertNull(linuxBattery(root))
        supply("BAT0", "type" to "Battery", "scope" to "System", "capacity" to "87", "status" to "Charging")
        val b = linuxBattery(root)!!
        assertEquals(87 to true, b.level to b.charging)
    }
}
