package com.swiftbrowser.vpn

/** 3.2.8: when the VPN's server counts as gone (Vpn.watch), apart from Android so it is tested on the PC. */
object VpnWatch {
    /**
     * The last answer is too old ([gone]): only believed when the look before found the same
     * ([goneBefore]) and the phone didn't sleep in between ([sinceLook] is far more than [every]):
     * asleep, WireGuard renews nothing, and the first look after waking came before it could.
     */
    fun sure(gone: Boolean, goneBefore: Boolean, sinceLook: Long, every: Long): Boolean =
        gone && goneBefore && sinceLook < every * 2
}
