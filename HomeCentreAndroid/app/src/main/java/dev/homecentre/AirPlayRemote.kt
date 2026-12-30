package dev.homecentre

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.resume

internal enum class AirAction(val path: String) {
    Previous("previtem"), Toggle("playpause"), Next("nextitem")
}

// The session's DACP id identifies its advertised remote. Never send commands to
// an arbitrary discovered player, follow redirects or retain credentials across sessions.
internal class AirPlayRemote(private val context: Context) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private class Sender(val id: String, val token: String) {
        @Volatile var address: InetSocketAddress? = null
    }
    @Volatile private var sender: Sender? = null
    private var lookup: Job? = null
    private var command: Job? = null
    val available = MutableStateFlow(false)

    @Synchronized fun reset() {
        sender = null
        lookup?.cancel()
        command?.cancel()
        available.value = false
    }

    fun close() {
        reset()
        scope.cancel()
    }

    @Synchronized fun update(id: String, token: String) {
        if (sender?.id == id && sender?.token == token) return
        reset()
        if (!id.matches(Regex("[a-fA-F0-9]{1,16}")) || !token.matches(Regex("[0-9]{1,20}"))) return
        val next = Sender(id, token)
        sender = next
        lookup = scope.launch {
            while (isActive) {
                val address = withTimeoutOrNull(8000) { resolve(next.id) }
                if (address != null) {
                    synchronized(this@AirPlayRemote) {
                        if (sender === next) {
                            next.address = address
                            available.value = true
                        }
                    }
                    return@launch
                }
                delay(4000)
            }
        }
    }

    @Suppress("DEPRECATION") // Also used on the Android 9 minimum SDK.
    private suspend fun resolve(id: String): InetSocketAddress? = suspendCancellableCoroutine { continuation ->
        val nsd = context.getSystemService(NsdManager::class.java)
        val target = NsdServiceInfo().apply {
            serviceType = "_dacp._tcp"
            serviceName = "iTunes_Ctrl_$id"
        }
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = continuation.resume(null)
            override fun onServiceResolved(info: NsdServiceInfo) {
                val hosts = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
                val host = hosts.sortedBy { it !is Inet4Address }.firstOrNull {
                    it.isSiteLocalAddress || it.isLinkLocalAddress ||
                        (it is Inet6Address && (it.address[0].toInt() and 0xfe) == 0xfc)
                }
                val address = if (host != null && info.port in 1..65535 && info.serviceName.equals(target.serviceName, true))
                    InetSocketAddress(host, info.port) else null
                continuation.resume(address)
            }
        }
        try {
            nsd.resolveService(target, listener)
            if (Build.VERSION.SDK_INT >= 34) continuation.invokeOnCancellation {
                runCatching { nsd.stopServiceResolution(listener) }
            }
        } catch (_: RuntimeException) { continuation.resume(null) }
    }

    @Synchronized fun send(action: AirAction, failed: () -> Unit) {
        val current = sender ?: return
        val address = current.address ?: return
        if (command?.isActive == true) return
        command = scope.launch {
            val ok = runCatching { sendDacp(address, current.token, action) }.getOrDefault(false)
            if (!ok) withContext(Dispatchers.Main) {
                synchronized(this@AirPlayRemote) {
                    if (sender === current) {
                        // Refresh the endpoint, but never retry a toggle/skip automatically.
                        reset()
                        update(current.id, current.token)
                        failed()
                    }
                }
            }
        }
    }
}

internal fun sendDacp(address: InetSocketAddress, token: String, action: AirAction): Boolean {
    require(token.matches(Regex("[0-9]{1,20}")))
    return Socket().use { socket ->
        socket.connect(address, 2000)
        socket.soTimeout = 2000
        val host = requireNotNull(address.address.hostAddress).let { if (':' in it) "[$it]" else it }
        val request = "GET /ctrl-int/1/${action.path} HTTP/1.1\r\nHost: $host:${address.port}\r\n" +
            "Active-Remote: $token\r\nConnection: close\r\n\r\n"
        socket.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
        val status = ByteArray(12)
        java.io.DataInputStream(socket.getInputStream()).readFully(status)
        String(status, Charsets.US_ASCII).matches(Regex("HTTP/1[.][01] 2[0-9]{2}"))
    }
}
