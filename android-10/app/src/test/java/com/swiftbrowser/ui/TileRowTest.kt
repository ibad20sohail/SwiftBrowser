package com.swiftbrowser.ui

import com.swiftbrowser.core.TopSites
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.1: the home page's shortcuts row: where Chrome's tiles stand, and moving a shortcut along it (TileRow). */
class TileRowTest {
    private fun tile(key: String, pinned: Boolean = false) = TopSites.Tile(key, "https://$key/", key, pinned)

    @Test
    fun theShortcutsStandWhereChromesTilesDo() {
        // Measured on a 360 dp wide phone: the card 16 dp from the sides, the round holders' centres
        // 68, 144, 220 and 296 dp from the screen's left.
        val card = 16
        val centres = (0 until 4).map { card + TileRow.EDGE + it * TileRow.PITCH + TileRow.PITCH / 2 }
        assertEquals(listOf(68, 144, 220, 296), centres)
        // Chrome's tiles are 80 dp wide, 12 dp inside the card, and overlap by 4: the same centres.
        assertEquals(centres, (0 until 4).map { card + 12 + it * (80 - 4) + 40 })
        // A name is narrower than its place, so two names never touch.
        assertTrue(TileRow.LABEL_WIDTH < TileRow.PITCH)
        // The holder with its name under it fits in the card, with the icon in the holder.
        assertTrue(TileRow.HOLDER_TOP + TileRow.HOLDER + TileRow.LABEL_ABOVE < TileRow.CARD_HEIGHT)
        assertTrue(TileRow.ICON < TileRow.HOLDER)
    }

    @Test
    fun aFifthShortcutShowsAtTheCardsEndWhereMoreFollow() {
        // The card is 328 dp wide on that phone: four whole places and the start of the fifth.
        val inside = 328 - TileRow.EDGE
        assertEquals(4, inside / TileRow.PITCH)
        assertTrue(inside % TileRow.PITCH > 0)
    }

    @Test
    fun halfWayIntoTheNextPlaceIsFarEnough() {
        val pitch = 152f
        assertEquals(2, TileRow.placeAt(2, 0f, pitch, 6))
        assertEquals(2, TileRow.placeAt(2, 70f, pitch, 6))
        assertEquals(3, TileRow.placeAt(2, 80f, pitch, 6))
        assertEquals(1, TileRow.placeAt(2, -80f, pitch, 6))
        assertEquals(5, TileRow.placeAt(2, 3 * pitch, pitch, 6))
    }

    @Test
    fun aHeldShortcutNeverLeavesTheRow() {
        assertEquals(0, TileRow.placeAt(1, -5000f, 152f, 6))
        assertEquals(5, TileRow.placeAt(1, 5000f, 152f, 6))
        // Nothing to move among, and a row with no size yet.
        assertEquals(0, TileRow.placeAt(0, 300f, 152f, 1))
        assertEquals(3, TileRow.placeAt(3, 300f, 0f, 6))
    }

    @Test
    fun inARowThatRunsRightToLeftThePlacesCountTheOtherWay() {
        // The places are a negative step apart there: moving left goes towards the row's end.
        assertEquals(3, TileRow.placeAt(2, -152f, -152f, 6))
        assertEquals(1, TileRow.placeAt(2, 152f, -152f, 6))
    }

    @Test
    fun theShortcutsBetweenMakeWayByOnePlace() {
        // From the second place to the fifth: the three after it move back one; the rest stay.
        assertEquals(listOf(0, 4, 1, 2, 3, 5), (0..5).map { TileRow.placeOf(it, 1, 4) })
        // From the fifth to the second: the three before it move on one.
        assertEquals(listOf(0, 2, 3, 4, 1, 5), (0..5).map { TileRow.placeOf(it, 4, 1) })
        // Held over its own place: nothing moves.
        assertEquals((0..5).toList(), (0..5).map { TileRow.placeOf(it, 3, 3) })
    }

    @Test
    fun everyPlaceIsTakenOnceWhateverIsHeldWhere() {
        for (from in 0..5) for (to in 0..5) {
            assertEquals((0..5).toList(), (0..5).map { TileRow.placeOf(it, from, to) }.sorted())
        }
    }

    @Test
    fun theRowScrollsOnlyWithTheFingerNearAnEnd() {
        val zone = 80f
        val most = 12f
        assertEquals(0, TileRow.edgeStep(300f, 656, zone, most))
        assertEquals(0, TileRow.edgeStep(80f, 656, zone, most))
        assertEquals(0, TileRow.edgeStep(576f, 656, zone, most))
        // Faster the nearer the end, never more than the most, also with the finger past the end.
        assertEquals(-6, TileRow.edgeStep(40f, 656, zone, most))
        assertEquals(-12, TileRow.edgeStep(0f, 656, zone, most))
        assertEquals(-12, TileRow.edgeStep(-50f, 656, zone, most))
        assertEquals(6, TileRow.edgeStep(616f, 656, zone, most))
        assertEquals(12, TileRow.edgeStep(656f, 656, zone, most))
        assertEquals(12, TileRow.edgeStep(900f, 656, zone, most))
        // Just inside the zone it still moves, a pixel at a time.
        assertEquals(-1, TileRow.edgeStep(79f, 656, zone, most))
        assertEquals(1, TileRow.edgeStep(577f, 656, zone, most))
        // A row not laid out yet.
        assertEquals(0, TileRow.edgeStep(10f, 0, zone, most))
    }

    @Test
    fun aMovedShortcutAndThoseBeforeItBecomeYourOwn() {
        val shown = listOf(tile("a", true), tile("b", true), tile("c"), tile("d"), tile("e"), tile("f"))
        // The fifth goes third: it is yours there; the most visited sites after it are left to change.
        val order = TileRow.afterMove(shown, setOf("a", "b"), 4, 2)
        assertEquals(listOf("a", "b", "e", "c", "d", "f"), order.map { it.key })
        assertEquals(listOf("a", "b", "e"), order.filter { it.pinned }.map { it.key })
    }

    @Test
    fun movedTowardsTheEndItTakesWhatItPassedWithIt() {
        val shown = listOf(tile("a", true), tile("b", true), tile("c"), tile("d"), tile("e"), tile("f"))
        // The third goes fifth: the two it passed stand before it now, so they are kept there too.
        val order = TileRow.afterMove(shown, setOf("a", "b"), 2, 4)
        assertEquals(listOf("a", "b", "d", "e", "c", "f"), order.map { it.key })
        assertEquals(listOf("a", "b", "d", "e", "c"), order.filter { it.pinned }.map { it.key })
    }

    @Test
    fun yourOwnShortcutsStayYourOwnWhereverOneGoes() {
        val shown = listOf(tile("a", true), tile("b", true), tile("c", true), tile("d"))
        // The last of your own goes first: the two it passed come after it now and are still yours.
        val order = TileRow.afterMove(shown, setOf("a", "b", "c"), 2, 0)
        assertEquals(listOf("c", "a", "b", "d"), order.map { it.key })
        assertEquals(listOf("c", "a", "b"), order.filter { it.pinned }.map { it.key })
    }

    @Test
    fun aMoveToNowhereChangesNothing() {
        val shown = listOf(tile("a", true), tile("b"))
        assertSame(shown, TileRow.afterMove(shown, setOf("a"), 5, 0))
        assertSame(shown, TileRow.afterMove(shown, setOf("a"), 0, -1))
    }
}
