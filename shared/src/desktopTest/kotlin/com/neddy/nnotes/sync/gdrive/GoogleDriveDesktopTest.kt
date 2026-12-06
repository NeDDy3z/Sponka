package com.neddy.nnotes.sync.gdrive

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoogleDriveDesktopTest {
    private val drive = GoogleDriveDesktop("id", "secret")

    private fun redirect(path: String): String? = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
        val browser = thread {
            Socket(InetAddress.getLoopbackAddress(), server.localPort).use { s ->
                s.getOutputStream().write("GET $path HTTP/1.1\r\nHost: x\r\n\r\n".toByteArray())
                s.getInputStream().readBytes()
            }
        }
        drive.accept(server, "st8").also { browser.join() }
    }

    @Test fun theCodeComesBackWithTheRightState() = assertEquals("4/a b", redirect("/?state=st8&code=4%2Fa+b&scope=x"))

    @Test fun aRequestWithAnotherStateIsIgnored() = assertNull(redirect("/?state=other&code=evil"))

    @Test fun faviconRequestsAreIgnored() = assertNull(redirect("/favicon.ico"))

    @Test(expected = IOException::class) fun aRefusalStopsTheSignIn() {
        redirect("/?state=st8&error=access_denied")
    }
}
