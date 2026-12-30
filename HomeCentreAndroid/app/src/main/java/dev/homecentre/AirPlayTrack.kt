package dev.homecentre

import java.nio.ByteBuffer

internal data class AirPlayTrack(val title: String?, val artist: String?, val durationMs: Long = 0) {
    val label get() = listOfNotNull(title, artist).joinToString(" · ")
}

private val controls = Regex("[\\p{Cc}]+")

// AirPlayer forwards a DMAP item. Skip binary fields without copying their
// contents and never read a child beyond the declared size of its parent.
internal fun parseAirPlayTrack(data: ByteArray): AirPlayTrack? {
    if (data.size !in 8..262144) return null
    val input = ByteBuffer.wrap(data)
    var title: String? = null
    var artist: String? = null
    var albumArtist: String? = null
    var duration = 0L
    fun readFields(end: Int, depth: Int): Boolean {
        if (depth > 6) return false
        while (input.position() < end) {
            if (end - input.position() < 8) return false
            val tag = String(data, input.position(), 4, Charsets.US_ASCII)
            input.position(input.position() + 4)
            val size = input.int
            if (size < 0 || size > end - input.position()) return false
            val next = input.position() + size
            when (tag) {
                "astm" -> if (size == 4) duration = input.int.toLong().coerceAtLeast(0)
                "mlit", "mlcl", "mcon" -> if (!readFields(next, depth + 1)) return false
                "minm", "asar", "asaa", "cann", "cana" -> if (size in 1..4096) {
                    val text = String(data, input.position(), size, Charsets.UTF_8)
                        .replace(controls, " ").trim().take(256).ifBlank { null }
                    when (tag) {
                        "minm", "cann" -> title = text
                        "asar", "cana" -> artist = text
                        "asaa" -> albumArtist = text
                    }
                }
            }
            input.position(next)
        }
        return true
    }
    if (!readFields(data.size, 0) || (title == null && artist == null && albumArtist == null)) return null
    return AirPlayTrack(title, artist ?: albumArtist, duration)
}

internal data class Playhead(val position: Long, val duration: Long, val playing: Boolean)

// RAOP reports unsigned 32-bit sample counts at 44.1 kHz. Use a monotonic
// clock between updates and stop extrapolating when the sender pauses.
internal class AirPlayClock {
    private var position = 0L
    private var duration = 0L
    private var anchor = -1L
    private var lastAudio = -1L
    private var lastProgress = -1L

    @Synchronized fun reset() {
        position = 0
        duration = 0
        anchor = -1
        lastProgress = -1
        lastAudio = -1
    }

    @Synchronized fun trackChanged(now: Long, durationMs: Long) {
        // Some senders report the first timestamp before the title.
        if (lastProgress < 0 || now - lastProgress > 1500) {
            position = 0
            duration = durationMs
            anchor = now
        } else if (duration == 0L) duration = durationMs
        lastProgress = -1
    }

    @Synchronized fun progress(start: Long, current: Long, end: Long, now: Long) {
        fun ms(stamp: Long) = ((stamp - start) and 0xffffffffL) * 1000 / 44100
        val length = if (end == 0L) 0 else ms(end)
        val elapsed = ms(current)
        if (length in 1..86400000L) duration = length
        position = if (elapsed > 86400000L) 0L else elapsed
        lastProgress = now
        anchor = now
    }

    @Synchronized fun packet(now: Long) {
        if (anchor < 0 || (lastAudio < anchor && now - anchor > 1500)) {
            anchor = now
        } else if (lastAudio >= anchor && now - lastAudio > 1500) {
            anchor += now - lastAudio
        }
        lastAudio = now
    }

    @Synchronized fun read(now: Long): Playhead {
        val playing = lastAudio >= 0 && now - lastAudio < 1500
        val ms = position + (lastAudio - anchor).coerceAtLeast(0)
        return Playhead(if (duration > 0) ms.coerceAtMost(duration) else ms, duration, playing)
    }
}
