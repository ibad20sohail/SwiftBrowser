package com.swiftbrowser.ui

import com.swiftbrowser.vpn.Vpn

/**
 * 3.2.3: the new tab page's two switches under AI Mode and Incognito, the VPN and the ad blocker:
 * what each says, and what a tap on the VPN's does. Plain rules, tested on the PC (HomeSwitchRulesTest).
 */
internal object HomeSwitchRules {
    /**
     * How a switch looks: filled while its thing is [on]; [label] on it, [says] for TalkBack.
     * 3.2.5: [short]: a shorter label for when [label] doesn't fit on one line; [note]: a small
     * second line under it.
     */
    data class Look(val on: Boolean, val label: String, val says: String, val short: String? = null, val note: String? = null)

    /** What a tap on the VPN's switch does. */
    enum class VpnTap { OPEN_SHEET, TURN_ON, TURN_OFF }

    /**
     * 3.2.5: while connected it says where: "VPN · Japan", from the location's country ([country]: its
     * two letters, [countryName]: its name); a country Swift can't tell keeps "VPN on".
     */
    fun vpnLook(state: Vpn.State, wanted: Boolean, testing: Boolean, country: String? = null, countryName: String? = null): Look = when {
        testing -> Look(false, "Testing…", "VPN, testing the locations")
        state == Vpn.State.ON -> {
            val code = country?.trim()?.uppercase(java.util.Locale.ROOT)?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }
            if (code == null) {
                Look(true, "VPN on", "VPN, on")
            } else {
                val place = shortCountry(code, countryName.orEmpty())
                Look(true, "VPN · $place", "VPN, on, $place", short = if (place == code) null else "VPN · $code")
            }
        }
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

    /**
     * [on]: ad blocking for all sites is at any level but Off. 3.2.5: while on, a small second line
     * says how much it blocked this week ([week], as Settings counts it): "149 this week".
     */
    fun adLook(on: Boolean, week: Int = 0): Look = when {
        !on -> Look(false, "Ad blocker off", "Ad blocker, off")
        week > 0 -> Look(true, "Ad blocker on", "Ad blocker, on, ${String.format(java.util.Locale.UK, "%,d", week)} blocked this week", note = "${compact(week)} this week")
        else -> Look(true, "Ad blocker on", "Ad blocker, on")
    }

    /** 3.2.5: a count in few figures: 149, 1.2k, 12k, 1.2M. */
    fun compact(n: Int): String = when {
        n < 1_000 -> n.toString()
        n < 1_000_000 -> scaled(n, 1_000, "k")
        else -> scaled(n, 1_000_000, "M")
    }

    /** [n] in [unit]s with one decimal below 10 ("1.2k"), none from 10 ("12k"); rounded down, so 999,999 isn't "1000k". */
    private fun scaled(n: Int, unit: Int, mark: String): String {
        val tenths = (n.toLong() * 10 / unit).toInt()
        return if (tenths < 100) {
            if (tenths % 10 == 0) "${tenths / 10}$mark" else "${tenths / 10}.${tenths % 10}$mark"
        } else {
            "${tenths / 10}$mark"
        }
    }

    /** 3.2.5: countries whose names are long, by a short name everyone knows. */
    private val SHORT_NAMES = mapOf(
        "US" to "USA", "GB" to "UK", "AE" to "UAE", "HK" to "Hong Kong", "KR" to "South Korea",
        "CZ" to "Czechia", "BA" to "Bosnia", "MK" to "N. Macedonia", "CD" to "DR Congo", "CG" to "Congo",
    )

    /** 3.2.5: names longer than this are given as their two letters (a pill has little room). */
    const val LONGEST_NAME = 14

    /** 3.2.5: a country's name short enough for the VPN's pill: a known short one, its own, or its two letters ([code]). */
    fun shortCountry(code: String, name: String): String =
        SHORT_NAMES[code] ?: name.trim().takeIf { it.isNotEmpty() && it.length <= LONGEST_NAME } ?: code
}
