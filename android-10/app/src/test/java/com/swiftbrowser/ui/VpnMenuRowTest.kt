package com.swiftbrowser.ui

import com.swiftbrowser.core.Clearing
import com.swiftbrowser.vpn.Vpn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.3.0: the menu's VPN row says what the new tab page's button says; cookies for a time up to now. */
class VpnMenuRowTest {
    private fun label(state: Vpn.State, wanted: Boolean = false, testing: Boolean = false, country: String? = null, name: String? = null) =
        MenuRows.vpnLabel(HomeSwitchRules.vpnLook(state, wanted, testing, country, name), state)

    @Test
    fun theRowSaysWhereOrWhatItIsDoing() {
        assertEquals("VPN", label(Vpn.State.OFF))
        assertEquals("VPN · Japan", label(Vpn.State.ON, wanted = true, country = "JP", name = "Japan"))
        assertEquals("VPN on", label(Vpn.State.ON, wanted = true))
        assertEquals("VPN · connecting…", label(Vpn.State.CONNECTING, wanted = true))
        assertEquals("VPN · not connected", label(Vpn.State.FAILED, wanted = true))
        assertEquals("VPN · testing…", label(Vpn.State.OFF, testing = true))
    }

    @Test
    fun theRowIsOnTheNewTabPageToo() {
        val home = MenuRows.State(home = true, vpn = true, vpnLabel = "VPN · Japan")
        val row = MenuRows.rows(home).filterNotNull().first { it.action == MenuRows.Action.VPN }
        assertTrue(row.enabled)
        assertEquals(true, row.checked)
        assertEquals("VPN · Japan", row.label)
    }

    @Test
    fun cookiesGoByTimeOnlyForATimeUpToNow() {
        val now = 1_000_000L
        assertTrue(Clearing.CookieRules.byTime(Long.MAX_VALUE, now))
        assertTrue(Clearing.CookieRules.byTime(now + 5, now))
        assertFalse(Clearing.CookieRules.byTime(now - 86_400_000L, now))
    }
}
