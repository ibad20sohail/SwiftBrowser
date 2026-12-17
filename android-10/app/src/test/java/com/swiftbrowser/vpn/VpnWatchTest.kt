package com.swiftbrowser.vpn

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnWatchTest {
    @Test
    fun goneOnlyWhenSeenTwiceAwake() {
        assertFalse(VpnWatch.sure(gone = true, goneBefore = false, sinceLook = 30_000, every = 30_000))
        assertTrue(VpnWatch.sure(gone = true, goneBefore = true, sinceLook = 31_000, every = 30_000))
        // The phone slept in between: looked at again first.
        assertFalse(VpnWatch.sure(gone = true, goneBefore = true, sinceLook = 600_000, every = 30_000))
        assertFalse(VpnWatch.sure(gone = false, goneBefore = true, sinceLook = 30_000, every = 30_000))
    }
}
