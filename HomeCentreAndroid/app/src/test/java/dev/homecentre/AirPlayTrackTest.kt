package dev.homecentre

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

internal fun dmap(tag: String, data: ByteArray): ByteArray =
    ByteBuffer.allocate(8 + data.size).put(tag.toByteArray()).putInt(data.size).put(data).array()

internal fun dmap(tag: String, text: String) = dmap(tag, text.toByteArray())

class AirPlayTrackTest {
    @Test fun playbackFollowsAudioAcrossPauseAndSeek() {
        val clock = AirPlayClock()
        clock.progress(10, 10+44_100*30L, 10+44_100*60L, 100)
        clock.trackChanged(150, 0)
        clock.packet(100)
        clock.packet(1100)
        assertEquals(Playhead(31_000, 60_000, true), clock.read(1150))
        assertEquals(Playhead(31_000, 60_000, false), clock.read(5100))
        clock.packet(6100)
        clock.packet(6600)
        assertEquals(Playhead(31_500, 60_000, true), clock.read(6600))
        clock.progress(0, 44_100*59L, 44_100*60L, 6700)
        clock.packet(7800)
        assertEquals(Playhead(60_000, 60_000, true), clock.read(7800))
        clock.trackChanged(8800, 253_000)
        assertEquals(Playhead(0, 253_000, true), clock.read(8800))
        clock.reset()
        assertEquals(Playhead(0, 0, false), clock.read(9000))
    }

    @Test fun wrappedTimestampsAndUnknownLength() {
        val clock = AirPlayClock()
        clock.progress(0x100000000L - 44_100, 44_100, 3 * 44_100L, 1)
        assertEquals(Playhead(2000, 4000, false), clock.read(1))
        clock.reset()
        clock.packet(1)
        clock.packet(501)
        assertEquals(Playhead(500, 0, true), clock.read(501))
    }

    @Test fun pausedSeekDoesNotAdvanceUntilAudioResumes() {
        val clock = AirPlayClock()
        clock.packet(100)
        clock.progress(0, 44_100*12L, 0, 2_000)
        clock.trackChanged(2_010, 130_000)
        clock.packet(62_000)
        assertEquals(Playhead(12_000, 130_000, true), clock.read(62_000))
        clock.trackChanged(62_100, 80_000)
        assertEquals(Playhead(0, 80_000, true), clock.read(62_100))
    }

    @Test fun playbackCommandsUseTheActiveRemoteAndCheckTheResult() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            server.soTimeout = 3000
            val address = InetSocketAddress(server.inetAddress, server.localPort)
            val commands = mapOf(AirAction.Previous to "previtem", AirAction.Toggle to "playpause", AirAction.Next to "nextitem")
            commands.forEach { (action, path) ->
                val response = if (action == AirAction.Next) 403 else 204
                val request = CompletableFuture.supplyAsync {
                    server.accept().use { socket ->
                        socket.soTimeout = 3000
                        val input = socket.getInputStream().bufferedReader()
                        val lines = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                        socket.getOutputStream().write("HTTP/1.1 $response Test\r\n\r\n".toByteArray())
                        lines
                    }
                }
                assertEquals(response == 204, sendDacp(address, "1024", action))
                val headers = request.get(3, TimeUnit.SECONDS)
                assertEquals("GET /ctrl-int/1/$path HTTP/1.1", headers.first())
                assertEquals("Active-Remote: 1024", headers.single { it.startsWith("Active-Remote:") })
            }
        }
    }

    @Test fun nestedTextAndBinaryFields() {
        val item = dmap("minm", "  星空\u0000") + dmap("astm", byteArrayOf(0, 1, 2, 3)) +
            dmap("asaa", "Ensemble") + dmap("asar", "明月 & Sol")
        val data = dmap("mlcl", dmap("mlit", item))
        assertEquals(AirPlayTrack("星空", "明月 & Sol", 66051L), parseAirPlayTrack(data))
    }

    @Test fun partialAndEmptyFields() {
        assertEquals(AirPlayTrack("Next", null), parseAirPlayTrack(dmap("minm", "Next")))
        assertEquals(AirPlayTrack(null, "Group"), parseAirPlayTrack(dmap("asaa", "Group")))
        assertEquals("Track · Singer", parseAirPlayTrack(dmap("cann", "Track") + dmap("cana", "Singer"))?.label)
        assertNull(parseAirPlayTrack(dmap("minm", " \u0000\n ")))
        assertNull(parseAirPlayTrack(dmap("mlit", "")))
    }

    @Test fun invalidLengthsAndNesting() {
        val field = dmap("minm", "Single")
        assertNull(parseAirPlayTrack(field + byteArrayOf(1)))
        assertNull(parseAirPlayTrack(dmap("mlit", field.copyOf(9)) + field))
        assertNull(parseAirPlayTrack(field.clone().also { it[4] = -1 }))
        assertNull(parseAirPlayTrack(field.clone().also { it[4] = 127 }))
        assertNull(parseAirPlayTrack((1..32).fold(field) { data, _ -> dmap("mlit", data) }))
        assertNull(parseAirPlayTrack(dmap("minm", ByteArray(262144))))
    }
}
