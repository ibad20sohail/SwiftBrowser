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
