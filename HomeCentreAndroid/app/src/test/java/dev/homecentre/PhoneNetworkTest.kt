package dev.homecentre

import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo
import org.robolectric.util.ReflectionHelpers.callConstructor
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@Suppress("DEPRECATION")
class PhoneNetworkTest {
    @Test fun selectsWifiAddressWithVpnAsDefault() {
        val app = RuntimeEnvironment.getApplication()
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val connectivity = shadowOf(manager)
        connectivity.clearAllNetworks()

        val vpnType = ConnectivityManager.TYPE_VPN
        connectivity.setActiveNetworkInfo(connected(vpnType))
        val vpn = requireNotNull(manager.activeNetwork)
        val vpnCapabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(vpnCapabilities).apply {
            addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
        connectivity.setNetworkCapabilities(vpn, vpnCapabilities)
        connectivity.setLinkProperties(vpn, link("10.8.0.2/24"))

        val wifi = ShadowNetwork.newInstance(ConnectivityManager.TYPE_WIFI)
        connectivity.addNetwork(wifi, connected(ConnectivityManager.TYPE_WIFI))
        val wifiCapabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(wifiCapabilities).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        connectivity.setNetworkCapabilities(wifi, wifiCapabilities)
        connectivity.setLinkProperties(wifi, link("192.168.31.240/24"))

        assertEquals("192.168.31.240", wifiAddress(app)?.hostAddress)
        connectivity.removeNetwork(wifi)
        assertNull(wifiAddress(app))
    }

    private fun connected(type: Int) = ShadowNetworkInfo.newInstance(
        NetworkInfo.DetailedState.CONNECTED, type, 0, true, NetworkInfo.State.CONNECTED
    )

    private fun link(cidr: String) = LinkProperties().apply {
        val address = callConstructor(LinkAddress::class.java, ClassParameter.from(String::class.java, cidr))
        setLinkAddresses(listOf(address))
    }
}
