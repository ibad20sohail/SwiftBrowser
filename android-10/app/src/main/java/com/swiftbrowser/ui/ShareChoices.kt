package com.swiftbrowser.ui

/**
 * 3.2.4: Swift's own buttons in Android's share sheet (ShareSheet): which ones what Swift shares gets.
 * Only a web address has them (not words chosen on a page, nor a file: or data: address), and only on
 * Android 14 and later, whose share sheet takes an app's own buttons.
 */
object ShareChoices {
    enum class Choice { COPY, QR, INCOGNITO }

    /** The first Android (14) whose share sheet shows an app's own buttons. */
    const val FIRST_SDK = 34

    private val WEB_ADDRESS = Regex("(?i)https?://\\S+")

    fun forText(text: String?, sdk: Int): List<Choice> {
        if (sdk < FIRST_SDK || text == null) return emptyList()
        if (!WEB_ADDRESS.matches(text.trim())) return emptyList()
        return listOf(Choice.COPY, Choice.QR, Choice.INCOGNITO)
    }

    /** The button tapped, from its name in the intent; null for anything else. */
    fun parse(name: String?): Choice? = Choice.entries.firstOrNull { it.name == name }
}
