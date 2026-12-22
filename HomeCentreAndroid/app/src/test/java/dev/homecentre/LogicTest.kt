package dev.homecentre

import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger

class LogicTest {
    @Test fun timer() {
        val start = Countdown(60000).toggle(1000)
        assertEquals("01:00", start.display(1001))
        val pause = start.toggle(11000)
        assertEquals("00:50", pause.display(17000))
        val resumed = pause.toggle(18000)
        assertEquals(68000L, resumed.end)
        assertEquals("00:00", resumed.display(69000))
        assertEquals(129000L, resumed.toggle(69000).end)
    }
    @Test fun endpoint() {
        assertTrue(validEndpoint("https://home.example.org:8123"))
        assertFalse(validEndpoint("http://home.example.org"))
        assertFalse(validEndpoint("https://secret@home.example.org"))
        assertFalse(validEndpoint("https://home.example.org?token=wrong"))
    }
    @Test fun services() {
        assertEquals("turn_off", Device("light.desk","Desk","on").action)
        assertEquals("turn_on", Device("scene.desk","Desk","on").action)
        assertFalse(Device("fan.fan","Fan","unavailable").available)
    }
    @Test fun phoneOnlyAcceptsPairedCommands() {
        val calls = AtomicInteger()
        PhoneSession(InetAddress.getByName("127.0.0.1"), byteArrayOf()) { action, data ->
            calls.incrementAndGet()
            action == "send" && data == "toast"
        }.use {
            val uri = URI(it.url)
            fun request(key: String, action: String, host: String = uri.authority): String {
                Socket(uri.host, uri.port).use { socket ->
                    socket.soTimeout = 4000
                    val raw = "POST /$action HTTP/1.1\r\nHost: $host\r\nOrigin: http://$host\r\nX-Pair: $key\r\nContent-Length: 5\r\n\r\ntoast"
                    socket.getOutputStream().write(raw.toByteArray())
                    return socket.getInputStream().bufferedReader().readLine()
                }
            }
            assertTrue(request("bad","send").contains("403"))
            assertTrue(request(uri.fragment,"delete").contains("403"))
            assertTrue(request(uri.fragment,"send","example.com").contains("403"))
            assertTrue(request(uri.fragment,"send").contains("200"))
            assertEquals(1,calls.get())
        }
    }
}
