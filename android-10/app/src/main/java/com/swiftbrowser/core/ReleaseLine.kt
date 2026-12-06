package com.swiftbrowser.core

/**
 * 3.1.0: Swift for Android 10's own line of releases. Both Swifts are released in one place on
 * GitHub: Swift for Android 7 as "v3.0.13" (GitHub's "latest", which that Swift asks for), Swift for
 * Android 10 as "v3.1.0-android10", never marked as the latest: an Android 7 phone can't install it.
 */
object ReleaseLine {
    private const val SUFFIX = "-android10"
    private val VERSION = Regex("^[0-9]+(\\.[0-9]+)*$")

    /** "3.1.0" for the tag "v3.1.0-android10"; null for another Swift's tag ("v3.0.13"). */
    fun version(tag: String): String? {
        val t = tag.trim()
        if (!t.endsWith(SUFFIX, ignoreCase = true)) return null
        return t.dropLast(SUFFIX.length).removePrefix("v").removePrefix("V").takeIf { VERSION.matches(it) }
    }
}
