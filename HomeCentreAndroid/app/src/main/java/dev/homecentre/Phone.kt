package dev.homecentre

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.BufferedInputStream
import java.io.Closeable
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

fun wifiAddress(context: Context): InetAddress? {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    fun privateAddress(network: Network): InetAddress? {
        val capabilities = cm.getNetworkCapabilities(network) ?: return null
        if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) return null
        return cm.getLinkProperties(network)?.linkAddresses
            ?.firstOrNull { it.address is Inet4Address && it.address.isSiteLocalAddress }?.address
    }

    cm.activeNetwork?.let(::privateAddress)?.let { return it }
    // Pairing is a one-time lookup. The app's default network can be a VPN over Wi-Fi.
    @Suppress("DEPRECATION")
    return cm.allNetworks.firstNotNullOfOrNull(::privateAddress)
}

fun qrCode(link: String): Bitmap {
    val grid = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 512, 512)
    val pixels = IntArray(512 * 512) { if (grid[it % 512, it / 512]) -16777216 else -1 }
    return Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888)
}

// Short, user-initiated sessions only. The phone never receives credentials or saved items.
class PhoneSession(address: InetAddress, private val page: ByteArray,
                   private val handle: (String, String) -> Boolean) : Closeable {
    private val socket = ServerSocket(0, 4, address)
    private val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(24).also { SecureRandom().nextBytes(it) })
    private val host = "${address.hostAddress}:${socket.localPort}"
    val url = "http://$host/#$secret"
    private val worker = Executors.newSingleThreadExecutor()
    private val deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(10)
    val active get() = !socket.isClosed && System.nanoTime() < deadline

    init {
        socket.soTimeout = 1000
        worker.execute {
            try {
                while (active) {
                    try {
                        socket.accept().use { client ->
                            client.soTimeout = 2000
                            runCatching { respond(client) }
                        }
                    } catch (_: java.net.SocketTimeoutException) {
                        continue
                    }
                }
            } catch (_: java.io.IOException) {
                // Closing the listening socket interrupts accept.
            } finally { close() }
        }
    }
    override fun close() {
        socket.close()
        worker.shutdown()
    }

    private fun respond(client: Socket) {
        val input = BufferedInputStream(client.getInputStream())
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val c = input.read()
            if (c < 0 || head.length >= 8192 || !active) return
            head.append(c.toChar())
        }
        val lines = head.toString().split("\r\n")
        fun header(name: String) = lines.drop(1).singleOrNull { it.startsWith("$name:", true) }?.substringAfter(':')?.trim()
        fun reply(code: String, body: ByteArray = byteArrayOf()) {
            val response = "HTTP/1.1 $code\r\nConnection: close\r\nCache-Control: no-store\r\n" +
                "Content-Type: text/html; charset=utf-8\r\nX-Frame-Options: DENY\r\nReferrer-Policy: no-referrer\r\n" +
                "Content-Length: ${body.size}\r\n\r\n"
            client.getOutputStream().apply { write(response.toByteArray()); write(body); flush() }
        }
        if (header("Host") != host) return reply("403 Forbidden")
        if (lines.first() == "GET / HTTP/1.1") return reply("200 OK", page)
        val action = lines.first().substringAfter("POST /", "").substringBefore(" HTTP/")
        if (header("X-Pair") != secret || header("Origin") != "http://$host" ||
            action !in setOf("toggle", "previous", "next", "send", "light")) return reply("403 Forbidden")
        val length = header("Content-Length")?.toIntOrNull() ?: 0
        if (length !in 0..16384) return reply("413 Too Large")
        val data = ByteArray(length)
        var index = 0
        while (index < length) {
            val read = input.read(data, index, length - index)
            if (read <= 0 || !active) return
            index += read
        }
        if (active && handle(action, String(data, Charsets.UTF_8))) reply("200 OK") else reply("409 Conflict")
    }
}
