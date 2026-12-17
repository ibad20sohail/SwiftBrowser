package com.swiftbrowser.core

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.textclassifier.TextClassifier

/**
 * 3.2.8: what was copied, read only when it can be a link. Android 12 and later say "Swift pasted from
 * your clipboard" each time an app reads what another one copied, and Swift read it (a message, a
 * password) whenever the address bar or Downloads opened, only to see whether it was a link. What
 * Android says about it without it being read (its description) tells that now.
 */
object CopiedLink {
    /** How sure Android has to be that a link is in it. */
    private const val SURE = 0.5f

    /** What is on the clipboard was copied in Swift (a page's copy button): Android says nothing when Swift reads it. */
    private var own = false

    /** From Swift's start, on the main thread: Android tells an app of a copy only while it is the one in use. */
    fun watch(ctx: Context) {
        ctx.getSystemService(ClipboardManager::class.java)?.addPrimaryClipChangedListener { own = com.swiftbrowser.SwiftApp.onScreen }
    }

    /** Swift left the screen: what is copied from here on is other apps'. */
    fun leftScreen() {
        own = false
    }

    /**
     * The copied text if it may be a link; null: nothing, or something else. [asked]: the user looks
     * for what it may be (a magnet link, which Android doesn't know for a link): read all the same.
     */
    fun read(ctx: Context, asked: Boolean = false): String? {
        val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return null
        return try {
            if (!own && !asked && !mayBeLink(cm.primaryClipDescription)) return null
            cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()
        } catch (_: Exception) {
            null
        }
    }

    private fun mayBeLink(d: ClipDescription?): Boolean {
        if (d == null) return false
        // Android 10 and 11 say nothing when it is read (and don't tell what is in it).
        if (Build.VERSION.SDK_INT < 31) return true
        // Copied as a link: by Swift itself, or as an address.
        if (d.label?.toString() == OWN_LABEL || d.hasMimeType("text/uri-list")) return true
        if (d.classificationStatus != ClipDescription.CLASSIFICATION_COMPLETE) return false
        return d.getConfidenceScore(TextClassifier.TYPE_URL) >= SURE
    }

    /** What Swift calls the addresses it copies (MainActivity.copy). */
    const val OWN_LABEL = "link"
}
