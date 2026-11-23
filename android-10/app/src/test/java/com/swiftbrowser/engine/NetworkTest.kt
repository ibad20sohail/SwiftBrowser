package com.swiftbrowser.engine

import com.swiftbrowser.engine.MobileData.Net
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0: mobile data behind a VPN (MobileData) and the user agent sites are told (UserAgent). */
class NetworkTest {
    private val vpn = Net(vpn = true, wifi = false, cellular = false)
    private val wifi = Net(vpn = false, wifi = true, cellular = false)
    private val cellular = Net(vpn = false, wifi = false, cellular = true)

    @Test
    fun withoutAVpn() {
        assertTrue(MobileData.onMobile(cellular, emptyList()))
        assertFalse(MobileData.onMobile(wifi, emptyList()))
        assertFalse(MobileData.onMobile(Net(vpn = false, wifi = true, cellular = true), emptyList()))
        // Swift for Android 10: a phone's hotspot (a Wi-Fi Android says is metered) is mobile data, also behind a VPN.
        val hotspot = Net(vpn = false, wifi = true, cellular = false, metered = true)
        assertTrue(MobileData.onMobile(hotspot, emptyList()))
        assertTrue(MobileData.onMobile(vpn, listOf(hotspot)))
        assertFalse(MobileData.onMobile(vpn, listOf(hotspot, wifi)))
    }

    @Test
    fun behindAVpnTheNetworkUnderneathCounts() {
        // Android 7 gives apps the VPN, which says neither: 2.9 took mobile data for Wi-Fi.
        assertTrue(MobileData.onMobile(vpn, listOf(vpn, cellular)))
        assertFalse(MobileData.onMobile(vpn, listOf(vpn, wifi)))
        // Both up (mobile data kept on while Wi-Fi is checked): Android uses Wi-Fi.
        assertFalse(MobileData.onMobile(vpn, listOf(cellular, wifi)))
        // Mobile data without internet doesn't count; nothing at all is not mobile data.
        assertFalse(MobileData.onMobile(vpn, listOf(Net(vpn = false, wifi = false, cellular = true, internet = false))))
        assertFalse(MobileData.onMobile(vpn, emptyList()))
    }

    private val engines = "Mozilla/5.0 (Android 15; Mobile; rv:160.0) Gecko/160.0 Firefox/160.0"

    @Test
    fun desktopUserAgent() {
        // The desktop version, as the engine makes it (GeckoViewSettings.getDesktopUserAgent).
        assertEquals("Mozilla/5.0 (X11; Linux x86_64; rv:160.0) Gecko/20100101 Firefox/160.0", UserAgent.desktopOf(engines))
        assertEquals(
            "Mozilla/5.0 (X11; Linux x86_64; rv:160.0) Gecko/20100101 Firefox/160.0",
            UserAgent.desktopOf("Mozilla/5.0 (Android 10; Mobile; rv:160.0) Gecko/160.0 Firefox/160.0"),
        )
    }
}
