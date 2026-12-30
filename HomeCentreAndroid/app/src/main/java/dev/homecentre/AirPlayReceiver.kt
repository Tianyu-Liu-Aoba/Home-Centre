package dev.homecentre

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import io.github.seancheung.airplayer.bridge.NativeBridge as Air
import io.github.seancheung.airplayer.bridge.RaopCallbackHandler
import io.github.seancheung.airplayer.discovery.NsdServiceManager
import io.github.seancheung.airplayer.renderer.AudioRenderer
import io.github.seancheung.airplayer.renderer.VideoRenderer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.BindException
import java.net.ServerSocket
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger

/** AirPlay audio and screen mirroring. Native callbacks run on worker threads. */
internal class AirPlayReceiver(private val context: Context) : RaopCallbackHandler, AutoCloseable {
    val video = VideoRenderer()
    val aspect = MutableStateFlow(16f / 9)
    val mirroring = MutableStateFlow(false)
    val audioActive = MutableStateFlow(false)
    val track = MutableStateFlow<AirPlayTrack?>(null)
    val clock = AirPlayClock()
    val remote = AirPlayRemote(context)
    val cover = MutableStateFlow<Bitmap?>(null)
    private val artwork = CoroutineScope(Dispatchers.Default.limitedParallelism(1))
    private var decoding: Job? = null
    val advertised = MutableStateFlow<String?>(null)
    val discoveryFailed = MutableStateFlow(false)
    private val audio = AudioRenderer()
    private val connections = AtomicInteger()
    private val discovery = NsdServiceManager(context) { name ->
        advertised.value = name
        discoveryFailed.value = name == null
    }
    private var handle = 0L
    private var running = false

    fun start(name: String): Int {
        // Stable, locally administered identity. No hardware address or root needed.
        val id = context.filesDir.resolve("receiver-id")
        val address = if (id.exists() && id.length() == 6L) id.readBytes() else
            SecureRandom().generateSeed(6).also {
                it[0] = (it[0].toInt() and 0xfc or 2).toByte()
                id.writeBytes(it)
            }
        val file = context.filesDir.resolve("airplay.pem")
        handle = Air.nativeInit(this, address, name, file.absolutePath, nohold = false, requirePin = false)
        check(handle != 0L)
        Air.nativeSetH265Enabled(handle, false)
        Air.nativeSetHlsEnabled(handle, false)
        Air.nativeSetCodecs(handle, true, true)
        Air.nativeSetPlist(handle, "maxFPS", 30)
        video.setResolution(1920, 1080)
        Air.nativeSetDisplaySize(handle, 1920, 1080, 30)
        // A standalone AirPlayer installation can already own the usual port.
        // Advertise the actual bound port so both can coexist.
        val requested = try {
            ServerSocket(7000).use { it.localPort }
        } catch (_: BindException) {
            ServerSocket(0).use { it.localPort }
        }
        val port = Air.nativeStart(handle, requested)
        check(port > 0)
        running = true
        discovery.acquireMulticastLock()
        discovery.registerRaop(Air.nativeGetRaopServiceName(handle) ?: name, port,
            Air.nativeGetRaopTxtRecords(handle).orEmpty())
        discovery.registerAirplay(Air.nativeGetServerName(handle) ?: name, port,
            Air.nativeGetAirplayTxtRecords(handle).orEmpty())
        return port
    }

    override fun close() {
        discovery.release()
        if (running) Air.nativeStop(handle)
        if (handle != 0L) Air.nativeDestroy(handle)
        handle = 0L
        running = false
        remote.close()
        artwork.cancel()
        clearPlayback()
        video.release()
        synchronized(audio) { audio.release() }
    }

    override fun onVideoData(data: ByteArray, ntpTimeNs: Long, isH265: Boolean) {
        mirroring.value = true
        video.feedFrame(data, ntpTimeNs, isH265)
    }
    override fun onVideoSize(srcW: Float, srcH: Float, w: Float, h: Float) {
        if (w in 1f..8192f && h in 1f..8192f) {
            aspect.value = w / h
            video.setResolution(w.toInt(), h.toInt())
        }
    }
    override fun onAudioData(data: ByteArray, ct: Int, ntpTimeNs: Long, seqNum: Int) {
        clock.packet(SystemClock.elapsedRealtime())
        audioActive.value = true
        synchronized(audio) { audio.feedAudio(data, ct, ntpTimeNs) }
    }
    override fun onVolumeChange(volume: Float) = synchronized(audio) { audio.setVolume(volume) }
    override fun onDisplayPin(pin: String) = Unit
    override fun onConnectionInit() { connections.incrementAndGet() }
    private fun clearPlayback() {
        remote.reset()
        clock.reset()
        updateTrack(null)
        mirroring.value = false
        audioActive.value = false
    }
    override fun onConnectionDestroy() {
        if (connections.updateAndGet { maxOf(0, it - 1) } == 0) {
            clearPlayback()
            video.release()
            synchronized(audio) { audio.release() }
        }
    }

    override fun onConnectionReset(reason: Int) = clearPlayback()
    override fun onAudioFormat(ct: Int, spf: Int, usingScreen: Boolean) {
        if (!usingScreen) mirroring.value = false
    }
    override fun onMetadata(data: ByteArray) {
        updateTrack(parseAirPlayTrack(data))
    }

    @Synchronized private fun updateTrack(next: AirPlayTrack?) {
        // Art can arrive before the first title. Repeated metadata for a seek
        // should not clear it, but a different song must not inherit it.
        val old = track.value
        val changed = old?.title != next?.title || old?.artist != next?.artist
        if (next == null || (old != null && changed)) clearCover()
        if (changed && next != null) clock.trackChanged(SystemClock.elapsedRealtime(), next.durationMs)
        track.value = next
    }

    private fun clearCover() {
        decoding?.cancel()
        decoding = null
        cover.value = null
    }

    @Synchronized override fun onCoverArt(data: ByteArray) {
        if (data.isEmpty() || data.size > 8 * 1024 * 1024) {
            clearCover()
            return
        }
        decoding?.cancel()
        // The bridge gives us a fresh byte array. Decode off its audio thread.
        decoding = artwork.launch {
            val image = try { decodeAirPlayCover(data) } catch (_: RuntimeException) { null }
            synchronized(this@AirPlayReceiver) {
                if (isActive) cover.value = image
            }
        }
    }
    override fun onProgress(start: Long, curr: Long, end: Long) =
        clock.progress(start, curr, end, SystemClock.elapsedRealtime())
    override fun onDacpId(dacpId: String, activeRemote: String) = remote.update(dacpId, activeRemote)
    override fun onAudioOnly(audioOnly: Boolean) {
        if (audioOnly) mirroring.value = false else updateTrack(null)
    }
    override fun onVideoPlay(location: String, startPosition: Float) = Unit
    override fun onVideoScrub(position: Float) = Unit
    override fun onVideoRate(rate: Float) = Unit
    override fun onVideoStop() = Unit
    override fun onVideoPlaybackInfo() = DoubleArray(9).apply { this[0] = -1.0 }
    override fun onVideoPlaylistRemove() = 0f
    override fun onPhoto(data: ByteArray, assetKey: String, action: String, transition: String) = Unit
}

private fun decodeAirPlayCover(data: ByteArray): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, options)
    if (options.outWidth !in 2..8192 || options.outHeight !in 2..8192) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) > 1024 * options.inSampleSize) {
        options.inSampleSize *= 2
    }
    return BitmapFactory.decodeByteArray(data, 0, data.size, options)
}
