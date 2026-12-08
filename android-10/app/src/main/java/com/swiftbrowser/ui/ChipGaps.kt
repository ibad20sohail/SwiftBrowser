package com.swiftbrowser.ui

/**
 * 3.2.5: the room between chips that wrap onto more lines (Sheets.chips), so the gaps are the same
 * both ways ([GAP_DP]) whatever the chips' size. A chip smaller than a finger keeps a touch room of
 * [TOUCH_DP] around it, invisible, above and below: that room is part of the gap between two lines,
 * and the lines are set apart only by what it leaves. Plain maths, tested on the PC (ChipGapsTest).
 */
internal object ChipGaps {
    /** The gap between two chips, beside each other or one line under another (dp). */
    const val GAP_DP = 8

    /** How tall a chip's touch room is at least (dp): Material's 48. */
    const val TOUCH_DP = 48

    /** How far apart lines of chips [chipDp] tall are set (dp), for a [GAP_DP] gap between what is seen. */
    fun lineSpacing(chipDp: Float): Float {
        val roomAbove = ((TOUCH_DP - chipDp) / 2f).coerceAtLeast(0f)
        return (GAP_DP - 2 * roomAbove).coerceAtLeast(0f)
    }
}
