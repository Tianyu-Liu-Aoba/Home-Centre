package dev.homecentre

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Test

/** Requires Wi-Fi. Advertise a unique test id without opening a port or contacting a music app. */
class AirPlayDiscoveryTest {
    @Test fun discoversOnlyTheSessionRemote() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val nsd = context.getSystemService(NsdManager::class.java)
        val id = UUID.randomUUID().toString().replace("-", "").take(16).uppercase()
        val target = NsdServiceInfo().apply {
            serviceName = "iTunes_Ctrl_$id"
            serviceType = "_dacp._tcp"
            port = 45678
        }
        val ready = CompletableFuture<Unit>()
        val registration = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) { ready.complete(Unit) }
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) {
                ready.completeExceptionally(IllegalStateException("Test registration failed ($code)"))
            }
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = Unit
        }
        val remote = AirPlayRemote(context)
        nsd.registerService(target, NsdManager.PROTOCOL_DNS_SD, registration)
        try {
            ready.get(10, TimeUnit.SECONDS)
            remote.update(id, "1234")
            runBlocking { withTimeout(20_000) { remote.available.first { it } } }
            remote.reset()
            assertFalse(remote.available.value)
        } finally {
            remote.close()
            nsd.unregisterService(registration)
        }
    }
}
