package com.neddy.nnotes.desktop

import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopSystemTest {
    @Test fun autostartExecQuotesPathsAsTheSpecAsks() {
        val entry = autostartEntry("/home/a b/50%/\$x/Sponka.AppImage")
        assertTrue(entry, entry.contains("Exec=\"/home/a b/50%%/\\\\\$x/Sponka.AppImage\" --background\n"))
    }
}
