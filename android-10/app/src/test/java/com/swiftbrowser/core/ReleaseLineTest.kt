package com.swiftbrowser.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseLineTest {
    @Test
    fun onlyAndroid10Tags() {
        assertEquals("3.1.0", ReleaseLine.version("v3.1.0-android10"))
        assertEquals("3.2", ReleaseLine.version(" v3.2-Android10 "))
        // Swift for Android 7's releases.
        assertNull(ReleaseLine.version("v3.0.13"))
        assertNull(ReleaseLine.version("v3.1.0"))
        assertNull(ReleaseLine.version(""))
        // Not a version.
        assertNull(ReleaseLine.version("v-android10"))
        assertNull(ReleaseLine.version("v3.1.0-beta-android10"))
    }
}
