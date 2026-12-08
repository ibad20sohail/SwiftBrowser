package com.swiftbrowser.ui

import com.swiftbrowser.vpn.Vpn

/**
 * 3.2.3: the new tab page's two switches under AI Mode and Incognito, the VPN and the ad blocker:
 * what each says, and what a tap on the VPN's does. Plain rules, tested on the PC (HomeSwitchRulesTest).
 */
internal object HomeSwitchRules {
    /** How a switch looks: filled while its thing is [on]; [label] on it, [says] for TalkBack. */
    data class Look(val on: Boolean, val label: String, val says: String)

    /** What a tap on the VPN's switch does. */
    enum class VpnTap { OPEN_SHEET, TURN_ON, TURN_OFF }

    fun vpnLook(state: Vpn.State, wanted: Boolean, testing: Boolean): Look = when {
        testing -> Look(false, "Testing…", "VPN, testing the locations")
        state == Vpn.State.ON -> Look(true, "VPN on", "VPN, on")
        state == Vpn.State.CONNECTING -> Look(false, "Connecting…", "VPN, connecting")
        state == Vpn.State.FAILED && wanted -> Look(false, "Not connected", "VPN, not connected")
        else -> Look(false, "VPN off", "VPN, off")
    }

    /**
     * Off: on (at the fastest location); on or connecting: off. With no location yet, while the
     * locations are tested, or when it should be on but dropped, the VPN sheet opens instead: it
     * says how to add one, or offers Reconnect and Turn off.
     */
    fun vpnTap(state: Vpn.State, wanted: Boolean, testing: Boolean, hasLocations: Boolean): VpnTap = when {
        !hasLocations || testing -> VpnTap.OPEN_SHEET
        state == Vpn.State.ON || state == Vpn.State.CONNECTING -> VpnTap.TURN_OFF
        state == Vpn.State.FAILED && wanted -> VpnTap.OPEN_SHEET
        else -> VpnTap.TURN_ON
    }

    /** [on]: ad blocking for all sites is at any level but Off. */
    fun adLook(on: Boolean): Look =
        if (on) Look(true, "Ad blocker on", "Ad blocker, on") else Look(false, "Ad blocker off", "Ad blocker, off")
}
