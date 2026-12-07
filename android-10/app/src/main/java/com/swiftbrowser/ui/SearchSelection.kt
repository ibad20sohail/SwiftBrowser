package com.swiftbrowser.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.swiftbrowser.core.L

/**
 * 3.2.1: "Search with Swift" in the menu of text selected in another app. Android starts what is
 * in that menu to get an answer back, and such a screen is made inside the other app's own row of
 * screens, whatever its launch mode: as another name for the browser, a second browser would be
 * made there, next to the one already open. So this is a screen of its own that shows nothing:
 * it hands the text to the browser in Swift's own place (MainActivity.handleIntent) and is gone.
 */
class SearchSelection : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val text = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim()?.take(MAX_LENGTH)
            if (!text.isNullOrEmpty()) {
                startActivity(
                    Intent(this, MainActivity::class.java).setAction(Intent.ACTION_PROCESS_TEXT)
                        .putExtra(Intent.EXTRA_PROCESS_TEXT, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        } catch (e: Exception) {
            L.w("Couldn't hand the selected text to the browser", e)
        }
        // Before it is ever shown (it has no window to show).
        finish()
    }

    private companion object {
        /** Longer than any search or address worth opening; a whole page selected isn't handed over. */
        const val MAX_LENGTH = 2000
    }
}
