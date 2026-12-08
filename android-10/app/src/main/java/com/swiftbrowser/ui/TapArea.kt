package com.swiftbrowser.ui

/**
 * 3.2.3: the maths of a small button's finger-sized place (Ui.touchArea): its own box grown to at
 * least [grow]'s `min` each way, evenly round it, and kept inside the view that holds it: a button in
 * a corner (the × on a tab's card) grows inward. The button itself doesn't change or move. Plain
 * numbers, so the PC's tests check them (TapAreaTest).
 */
object TapArea {
    /**
     * The place (px: left, top, right, bottom) for a button at [left], [top], [right], [bottom] in a
     * host [hostWidth] by [hostHeight], at least [min] wide and tall where the host has the room.
     */
    fun grow(left: Int, top: Int, right: Int, bottom: Int, min: Int, hostWidth: Int, hostHeight: Int): IntArray {
        val dx = ((min - (right - left)).coerceAtLeast(0) + 1) / 2
        val dy = ((min - (bottom - top)).coerceAtLeast(0) + 1) / 2
        var l = left - dx
        var r = right + dx
        var t = top - dy
        var b = bottom + dy
        if (l < 0) {
            r -= l
            l = 0
        }
        if (r > hostWidth) {
            l -= r - hostWidth
            r = hostWidth
        }
        if (t < 0) {
            b -= t
            t = 0
        }
        if (b > hostHeight) {
            t -= b - hostHeight
            b = hostHeight
        }
        return intArrayOf(l, t, r, b)
    }
}
