package com.swiftbrowser.ui

import android.content.Context

/**
 * 3.2.4: Swift's own screens with the phone's text made bigger (Settings → Display → Font size, up to
 * 200% on Android 14). Rows, pills and buttons keep their usual height as the least and grow with
 * their text (a minimum height, not a fixed one), so nothing changes at the usual size. A label kept
 * to a few lines gets twice as many from [LARGE] on, so it isn't cut down to a word or two.
 */
object LargeText {
    /** From Android's 130% on, labels get more lines. */
    const val LARGE = 1.3f

    /** How many lines a label kept to [usual] lines (0: no limit) may take at [fontScale]. */
    fun lines(usual: Int, fontScale: Float): Int = if (usual > 0 && fontScale >= LARGE - 0.001f) usual * 2 else usual

    /** The same at the phone's font size now. */
    fun lines(ctx: Context, usual: Int): Int = lines(usual, ctx.resources.configuration.fontScale)
}
