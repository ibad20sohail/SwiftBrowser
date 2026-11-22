package com.swiftbrowser.ui

import android.graphics.drawable.Drawable
import android.view.View
import android.widget.AbsListView
import android.widget.EdgeEffect
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.swiftbrowser.core.L

/**
 * 3.0.5: the parts of Android's own widgets that take their colour from the theme, in the accent
 * chosen. A theme can only hold fixed colours (the nearest of the six presets), so without this an
 * amber or your own accent had a salmon cursor and glow. Android 10 has methods for all of these;
 * if one of them fails, the part simply keeps the theme's colour.
 */
internal object ExactAccent {
    /** The glow's see-through part, as Android's own EdgeEffect has it (its accent is only its colour). */
    private const val GLOW_ALPHA = 0x33000000

    /** Android's selection highlight: the accent at 40%. */
    private const val HIGHLIGHT_ALPHA = 0x66000000

    private fun tinted(d: Drawable, color: Int): Drawable = d.mutate().also { it.setTint(color) }

    /** The text cursor and selection handles of [tv] (and what is selected) in [color]. Once, when made. */
    fun text(tv: TextView, color: Int) {
        tv.highlightColor = (color and 0x00FFFFFF) or HIGHLIGHT_ALPHA
        try {
            tv.textCursorDrawable?.let { tv.setTextCursorDrawable(tinted(it, color)) }
            tv.textSelectHandleLeft?.let { tv.setTextSelectHandleLeft(tinted(it, color)) }
            tv.textSelectHandleRight?.let { tv.setTextSelectHandleRight(tinted(it, color)) }
            tv.textSelectHandle?.let { tv.setTextSelectHandle(tinted(it, color)) }
        } catch (e: Exception) {
            L.d("Couldn't colour a text cursor: $e")
        }
    }

    /** RecyclerViews make their glows when needed, so every one can share this. */
    private val glowFactory = object : RecyclerView.EdgeEffectFactory() {
        override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect =
            EdgeEffect(view.context).apply { color = glowColour(Ui.accent(view.context)) }
    }

    private fun glowColour(color: Int): Int = (color and 0x00FFFFFF) or GLOW_ALPHA

    /** The glow at the ends of [v] (a list or scroll view) in [color]; none to colour when it doesn't have one. */
    fun glow(v: View, color: Int) {
        try {
            if (v is RecyclerView) {
                if (v.overScrollMode != View.OVER_SCROLL_NEVER) v.edgeEffectFactory = glowFactory
                return
            }
            val c = glowColour(color)
            when (v) {
                is ScrollView -> v.setEdgeEffectColor(c)
                is HorizontalScrollView -> v.setEdgeEffectColor(c)
                is AbsListView -> v.setEdgeEffectColor(c)
            }
        } catch (e: Exception) {
            L.d("Couldn't colour a list's glow: $e")
        }
    }
}
