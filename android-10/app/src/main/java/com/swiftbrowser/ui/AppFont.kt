package com.swiftbrowser.ui

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.swiftbrowser.R
import com.swiftbrowser.core.L

/**
 * 3.0.4: Swift's own font, Google Sans Flex: Google's 2025 font, free under the SIL Open Font
 * License since November 2025, for all of Swift's own text (web pages keep their own fonts).
 *
 * One variable font (res/font/swift_sans_flex.ttf, made with fontTools: the Latin and Vietnamese
 * letters, punctuation and common symbols; letters of other scripts come from the phone's fonts, as
 * Android falls back for anything a font doesn't have), with a cut of it for each size it is shown
 * at (optical sizes, see [TextCuts]), set in res/font: the everyday regular, medium and bold (optical
 * size 14), a more open regular and medium for small text (12) and a tighter bold for big titles
 * (30). The smaller sizes are drawn wider: those cuts are narrowed to the width of the font's middle
 * size (18), so labels don't get longer. (Swift for Android 7 carries six fixed cuts: Android 7 can't
 * use a variable font's axes.)
 *
 * Most of Swift's text gets its look from [Ui.Type], which asks here; Android's and Material's own
 * parts (dialog buttons, chips, menus, text without a style) keep the phone's font.
 */
object AppFont {
    /** Swift's font with its bold; null only if it couldn't be read (the phone's font then). */
    var regular: Typeface? = null
        private set

    var medium: Typeface? = null
        private set

    var bold: Typeface? = null
        private set

    // 3.0.5: the cuts for small text and for big titles (see cut()).
    private var smallRegular: Typeface? = null
    private var smallMedium: Typeface? = null
    private var displayBold: Typeface? = null

    /** 3.0.5: whether Swift's own font is in use (its web pages follow this, as its screens do). */
    val active: Boolean get() = regular != null

    /** Called once at start, before any screen is made. */
    fun install(ctx: Context) {
        try {
            val family = ResourcesCompat.getFont(ctx, R.font.swift_sans) ?: return
            val mid = ResourcesCompat.getFont(ctx, R.font.swift_sans_medium) ?: return
            val heavy = Typeface.create(family, Typeface.BOLD)
            regular = family
            medium = mid
            bold = heavy
            // 3.0.5: if one of these can't be read, its text stays in the everyday cut (see cut()).
            fun optional(id: Int) = runCatching { ResourcesCompat.getFont(ctx, id) }.getOrNull()
            smallRegular = optional(R.font.swift_sans_small_regular)
            smallMedium = optional(R.font.swift_sans_small_medium)
            displayBold = optional(R.font.swift_sans_display_bold)
        } catch (e: Exception) {
            L.w("Couldn't use Swift's font", e)
        } catch (e: OutOfMemoryError) {
            L.w("Couldn't use Swift's font", e)
        }
    }

    /**
     * 3.0.5: the cut of Swift's font for text of [sp] in [weight] (see [TextCuts]), or null when the
     * phone's own font is used. A small or big cut that couldn't be read gives the everyday one.
     */
    fun cut(sp: Float, weight: Ui.Weight): Typeface? = when (TextCuts.of(sp, weight)) {
        TextCuts.Cut.SMALL -> (if (weight == Ui.Weight.MEDIUM) smallMedium else smallRegular) ?: everyday(weight)
        TextCuts.Cut.DISPLAY -> displayBold ?: everyday(weight)
        TextCuts.Cut.EVERYDAY -> everyday(weight)
    }

    private fun everyday(weight: Ui.Weight): Typeface? = when (weight) {
        Ui.Weight.REGULAR -> regular
        Ui.Weight.MEDIUM -> medium
        Ui.Weight.BOLD -> bold
    }

}

/**
 * 3.0.5: which cut of Swift's font text is drawn with, by its size: letters cut for their size, as
 * the font is drawn to be used (its optical size axis). Small text gets the more open cut (captions
 * and the smallest labels, up to 12.5 sp, in regular or medium: there is no small bold), big bold
 * text (display and headline, from 23 sp) the tighter one; everything between, and bold text below
 * them, the everyday one. Plain Kotlin, so it's tested on the PC (TextCutsTest).
 */
internal object TextCuts {
    enum class Cut { SMALL, EVERYDAY, DISPLAY }

    const val SMALL_UP_TO = 12.5f
    const val DISPLAY_FROM = 23f

    fun of(sp: Float, weight: Ui.Weight): Cut = when {
        sp <= SMALL_UP_TO && weight != Ui.Weight.BOLD -> Cut.SMALL
        sp >= DISPLAY_FROM && weight == Ui.Weight.BOLD -> Cut.DISPLAY
        else -> Cut.EVERYDAY
    }
}
