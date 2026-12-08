package com.swiftbrowser.ui

/**
 * 3.2.5: how a pressed button's corners change, as Material 3 Expressive's buttons do: a fully round
 * pill or circle gets a third less round, a rounded rectangle a little rounder (never past fully
 * round). Ui.pressable springs between the two. Plain maths, tested on the PC (PressShapeTest).
 */
internal object PressShape {
    /** A pill's or a circle's corners this much less round when fully pressed. */
    const val PILL_SQUARER = 0.35f

    /** A rounded rectangle's corners this much rounder when fully pressed. */
    const val RECT_ROUNDER = 0.3f

    /** Corners at least this share of half the shorter side count as fully round. */
    const val ROUND_SHARE = 0.9f

    /**
     * The corner radius [f] of the way to pressed (0 as drawn, 1 pressed; a spring may pass a little
     * beyond either) for corners of [base] on a shape whose shorter side is [side] (both in pixels).
     * A shape of no size yet keeps its corners.
     */
    fun radius(base: Float, side: Float, f: Float): Float {
        val full = side / 2f
        if (full <= 0f || base <= 0f) return base
        return if (base >= full * ROUND_SHARE) {
            (minOf(base, full) * (1f - PILL_SQUARER * f)).coerceIn(0f, full)
        } else {
            (base * (1f + RECT_ROUNDER * f)).coerceIn(0f, full)
        }
    }
}
