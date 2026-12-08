package com.swiftbrowser.ui

import com.swiftbrowser.vpn.Vpn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.3: the new tab page's VPN and ad blocker switches (HomeSwitchRules). */
class HomeSwitchRulesTest {
    @Test
    fun theVpnSwitchIsFilledOnlyWhileConnected() {
        val on = HomeSwitchRules.vpnLook(Vpn.State.ON, wanted = true, testing = false)
        assertTrue(on.on)
        assertEquals("VPN on", on.label)
        assertEquals("VPN, on", on.says)
        val off = HomeSwitchRules.vpnLook(Vpn.State.OFF, wanted = false, testing = false)
        assertFalse(off.on)
        assertEquals("VPN off", off.label)
        assertEquals("VPN, off", off.says)
        // Off after a failed try that wasn't wanted any more.
        assertEquals("VPN off", HomeSwitchRules.vpnLook(Vpn.State.FAILED, wanted = false, testing = false).label)
    }

    @Test
    fun theVpnSwitchSaysWhileItWorks() {
        val connecting = HomeSwitchRules.vpnLook(Vpn.State.CONNECTING, wanted = true, testing = false)
        assertFalse(connecting.on)
        assertEquals("Connecting…", connecting.label)
        assertEquals("Testing…", HomeSwitchRules.vpnLook(Vpn.State.CONNECTING, wanted = false, testing = true).label)
        assertEquals("Not connected", HomeSwitchRules.vpnLook(Vpn.State.FAILED, wanted = true, testing = false).label)
    }

    @Test
    fun aTapTurnsItOnOrOffOrOpensTheSheet() {
        val tap = HomeSwitchRules::vpnTap
        assertEquals(HomeSwitchRules.VpnTap.TURN_ON, tap(Vpn.State.OFF, false, false, true))
        assertEquals(HomeSwitchRules.VpnTap.TURN_ON, tap(Vpn.State.FAILED, false, false, true))
        assertEquals(HomeSwitchRules.VpnTap.TURN_OFF, tap(Vpn.State.ON, true, false, true))
        assertEquals(HomeSwitchRules.VpnTap.TURN_OFF, tap(Vpn.State.CONNECTING, true, false, true))
        // No location yet: the sheet, which says how to add one.
        assertEquals(HomeSwitchRules.VpnTap.OPEN_SHEET, tap(Vpn.State.OFF, false, false, false))
        // Testing, or dropped while wanted: the sheet's own buttons.
        assertEquals(HomeSwitchRules.VpnTap.OPEN_SHEET, tap(Vpn.State.CONNECTING, false, true, true))
        assertEquals(HomeSwitchRules.VpnTap.OPEN_SHEET, tap(Vpn.State.FAILED, true, false, true))
    }

    @Test
    fun connectedItSaysWhere() {
        val japan = HomeSwitchRules.vpnLook(Vpn.State.ON, wanted = true, testing = false, country = "JP", countryName = "Japan")
        assertTrue(japan.on)
        assertEquals("VPN · Japan", japan.label)
        assertEquals("VPN, on, Japan", japan.says)
        assertEquals("VPN · JP", japan.short)
        // Long names by a short one; a country it can't tell keeps "VPN on".
        assertEquals("VPN · USA", HomeSwitchRules.vpnLook(Vpn.State.ON, true, false, "us", "United States").label)
        assertEquals("VPN · UK", HomeSwitchRules.vpnLook(Vpn.State.ON, true, false, "GB", "United Kingdom").label)
        assertEquals("VPN · ZZ", HomeSwitchRules.vpnLook(Vpn.State.ON, true, false, "ZZ", "A very long country name").label)
        assertEquals(null, HomeSwitchRules.vpnLook(Vpn.State.ON, true, false, "ZZ", "").short)
        assertEquals("VPN on", HomeSwitchRules.vpnLook(Vpn.State.ON, true, false, "", "NL-FREE#1").label)
        assertEquals("VPN on", HomeSwitchRules.vpnLook(Vpn.State.ON, true, false, null, null).label)
        // Only while connected.
        assertEquals("Connecting…", HomeSwitchRules.vpnLook(Vpn.State.CONNECTING, true, false, "JP", "Japan").label)
    }

    @Test
    fun theAdBlockerSaysHowMuchItBlockedThisWeek() {
        val on = HomeSwitchRules.adLook(true, 149)
        assertEquals("Ad blocker on", on.label)
        assertEquals("149 this week", on.note)
        assertEquals("Ad blocker, on, 149 blocked this week", on.says)
        assertEquals("1.2k this week", HomeSwitchRules.adLook(true, 1234).note)
        assertEquals("Ad blocker, on, 1,234 blocked this week", HomeSwitchRules.adLook(true, 1234).says)
        // Nothing yet: no second line; off: just off.
        assertEquals(null, HomeSwitchRules.adLook(true, 0).note)
        assertEquals(null, HomeSwitchRules.adLook(false, 500).note)
        assertEquals("Ad blocker off", HomeSwitchRules.adLook(false, 500).label)
    }

    @Test
    fun bigCountsInFewFigures() {
        val c = HomeSwitchRules::compact
        assertEquals("0", c(0))
        assertEquals("999", c(999))
        assertEquals("1k", c(1000))
        assertEquals("1.2k", c(1250))
        assertEquals("9.9k", c(9999))
        assertEquals("12k", c(12_345))
        assertEquals("999k", c(999_999))
        assertEquals("1.2M", c(1_234_567))
        assertEquals("15M", c(15_000_000))
    }

    @Test
    fun theAdBlockerSwitchSaysWhetherItIsOn() {
        val on = HomeSwitchRules.adLook(true)
        assertTrue(on.on)
        assertEquals("Ad blocker on", on.label)
        assertEquals("Ad blocker, on", on.says)
        val off = HomeSwitchRules.adLook(false)
        assertFalse(off.on)
        assertEquals("Ad blocker off", off.label)
        assertEquals("Ad blocker, off", off.says)
    }
}
