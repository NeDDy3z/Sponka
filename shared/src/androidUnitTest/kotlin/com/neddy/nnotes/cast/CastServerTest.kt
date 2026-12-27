package com.neddy.nnotes.cast

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class CastServerTest {
    private val counts = LinkedBlockingQueue<Int>()
    private val server = CastServer("<p>viewer</p>") { counts.add(it) }
    private val host = InetAddress.getLoopbackAddress()

    @Before fun start() = server.start(host)

    @After fun stop() = server.stop()

    private fun ask(path: String) = Socket(host, server.port).apply {
        soTimeout = 3000
        getOutputStream().write("GET $path HTTP/1.1\r\nHost: x\r\n\r\n".toByteArray())
    }

    private fun answer(path: String) = ask(path).use { it.getInputStream().readBytes().decodeToString() }

    private fun InputStream.readUntil(end: String): String {
        val text = StringBuilder()
        while (!text.endsWith(end)) text.append(read().also { check(it >= 0) { "closed after $text" } }.toChar())
        return text.toString()
    }

    @Test fun servesTheViewerAndNothingElse() {
        assertTrue(answer("/").endsWith("<p>viewer</p>"))
        assertTrue(answer("/ping").startsWith("HTTP/1.1 200"))
        assertTrue(answer("/../secret").startsWith("HTTP/1.1 404"))
    }

    @Test fun streamsTheCurrentFrameThenEachNewOne() {
        server.show("one".toByteArray())
        ask("/stream").use { s ->
            val input = BufferedInputStream(s.getInputStream())
            input.readUntil("--sponkaframe\r\n")
            assertTrue(input.readUntil("--sponkaframe\r\n").contains("\r\n\r\none\r\n"))
            server.show("two".toByteArray())
            assertTrue(input.readUntil("--sponkaframe\r\n").contains("\r\n\r\ntwo\r\n"))
            assertEquals(1, counts.poll(3, TimeUnit.SECONDS))
        }
        server.show("three".toByteArray())
        server.stop()
        assertEquals(0, counts.poll(3, TimeUnit.SECONDS))
    }

    @Test fun aTakenPortFallsBackToAFreeOne() {
        val second = CastServer("") {}
        second.start(host)
        assertTrue(second.port > 0 && second.port != server.port)
        second.stop()
    }
}
