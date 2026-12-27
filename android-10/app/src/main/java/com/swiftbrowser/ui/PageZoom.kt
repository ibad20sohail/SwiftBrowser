package com.swiftbrowser.ui

/**
 * 3.2.1: the maths of the tab grid coming over a page and leaving it, as Chrome's does: a picture of
 * the page shrinks from where the page is into its card (its place, its size and its corners) while
 * the grid fades in around it, and grows back out of the card when a tab is chosen. Plain numbers,
 * so it is tested on the PC (PageZoomTest); TabSwitcherView moves the views with them.
 */
object PageZoom {
    /** How long the picture takes between the page and its card: Chrome's 325 ms. */
    const val MS = 325L

    /**
     * How long the picture takes to fade once it has arrived, into what is really there: the card's
     * own picture, or the page itself. Nothing to see when the two are the same, which they nearly
     * always are.
     */
    const val SETTLE_MS = 100L

    /** How long the grid waits for the page's picture before it opens with the one it has (Chrome waits 300 ms). */
    const val PICTURE_WAIT_MS = 250L

    /** How long a closed card takes to shrink away, and the others to move into its place. */
    const val CARD_MS = 180L

    /** How small a closed card gets as it fades. */
    const val CARD_SHRINK = 0.8f

    /**
     * Where the picture is and how it is drawn there (px): its box, the corners at its top and at
     * its bottom, and [zoom]: how much bigger than "as wide as its box" the picture is drawn (1 on
     * the page, see [zoomInCard]).
     */
    data class Spot(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val cornerTop: Float = 0f,
        val cornerBottom: Float = 0f,
        val zoom: Float = 1f,
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    /** [f] of the way from [a] to [b]. */
    fun mix(a: Float, b: Float, f: Float): Float = a + (b - a) * f

    /** The picture [f] of the way from [from] to [to]: its box, its corners and its zoom all go together. */
    fun between(from: Spot, to: Spot, f: Float): Spot = Spot(
        mix(from.left, to.left, f), mix(from.top, to.top, f), mix(from.right, to.right, f), mix(from.bottom, to.bottom, f),
        mix(from.cornerTop, to.cornerTop, f), mix(from.cornerBottom, to.cornerBottom, f), mix(from.zoom, to.zoom, f),
    )

    /**
     * How much bigger than "as wide as its box" a card draws its picture: 1 when the picture is tall
     * enough to fill the box that way (its bottom is cut off), more when it isn't (a page pictured
     * on a turned phone: its sides are cut off instead), so the box is always filled.
     */
    fun zoomInCard(pictureWidth: Int, pictureHeight: Int, boxWidth: Float, boxHeight: Float): Float {
        if (pictureWidth <= 0 || pictureHeight <= 0 || boxWidth <= 0f || boxHeight <= 0f) return 1f
        val tall = pictureHeight * (boxWidth / pictureWidth)
        return if (tall >= boxHeight) 1f else boxHeight / tall
    }

    /** Where the two curves of [emphasized] meet: a sixth of the time, 40% of the way. */
    private const val JOIN_AT = 0.166666f
    private const val JOIN_WAY = 0.4f

    /**
     * Material's "emphasized" easing, which Chrome moves the picture with: most of the way in the
     * first third of the time, then a long, gentle settle. [t] is how much of the time has gone
     * (0 to 1); the answer how much of the way. Two curves, joined at a sixth of the time.
     */
    fun emphasized(t: Float): Float = when {
        t <= 0f -> 0f
        t >= 1f -> 1f
        t < JOIN_AT -> curve(t, 0f, 0.05f, 0.133333f, JOIN_AT, 0f, 0f, 0.06f, JOIN_WAY)
        else -> curve(t, JOIN_AT, 0.208333f, 0.25f, 1f, JOIN_WAY, 0.82f, 1f, 1f)
    }

    /**
     * A cubic curve's height at [x]. Its x runs up from [x0] to [x3] without turning back, so where
     * along the curve [x] is reached is found by halving.
     */
    private fun curve(x: Float, x0: Float, x1: Float, x2: Float, x3: Float, y0: Float, y1: Float, y2: Float, y3: Float): Float {
        var low = 0f
        var high = 1f
        repeat(24) {
            val u = (low + high) / 2
            if (cubic(u, x0, x1, x2, x3) < x) low = u else high = u
        }
        return cubic((low + high) / 2, y0, y1, y2, y3)
    }

    private fun cubic(u: Float, a: Float, b: Float, c: Float, d: Float): Float {
        val v = 1 - u
        return v * v * v * a + 3 * v * v * u * b + 3 * v * u * u * c + u * u * u * d
    }

    /** 3.3.1: how far along the way a new tab's picture starts turning into its card (coming). */
    const val MARK_FROM = 0.35f

    /** 3.3.1: how far along the way a new tab's card has turned into its picture (leaving). */
    const val MARK_UNTIL = 0.65f

    /**
     * 3.3.1: how much a new tab's moving picture is its card (its logo on its colour) at [way] (0 to 1,
     * eased): turning into the card over the last part of the way in ([coming]), out of it over the
     * first part of the way out, from [from] (where an earlier movement left it).
     */
    fun markShare(from: Float, way: Float, coming: Boolean): Float =
        if (coming) {
            from + (1f - from) * ((way - MARK_FROM) / (1f - MARK_FROM)).coerceIn(0f, 1f)
        } else {
            from * (1f - (way / MARK_UNTIL).coerceIn(0f, 1f))
        }

    /** How close two colours count as one in [bandColour]: a saved picture's colours vary a little. */
    private const val SAME_WITHIN = 10

    /**
     * The colour under a page's picture where the picture ends before its box does (a page is
     * taller than the picture kept of it): the one most of the picture's bottom row has, which is
     * nearly always the page's own background. [fallback] for no picture.
     */
    fun bandColour(bottomRow: IntArray, fallback: Int): Int {
        var best = fallback
        var most = 0
        for (c in bottomRow) {
            val n = bottomRow.count { alike(it, c) }
            if (n > most) {
                most = n
                best = c
            }
        }
        return best or 0xFF000000.toInt()
    }

    private fun alike(a: Int, b: Int): Boolean {
        for (shift in intArrayOf(16, 8, 0)) {
            if (kotlin.math.abs(((a shr shift) and 0xFF) - ((b shr shift) and 0xFF)) > SAME_WITHIN) return false
        }
        return true
    }
}
