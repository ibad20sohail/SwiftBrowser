package com.swiftbrowser.ui

import com.swiftbrowser.core.Profiles
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.3: the new tab page's letter shortcuts: a pale circle of the site's colour, the letter readable on it (Ui.LetterTile). */
class LetterTileTest {
    /** The holder's colours (tile_bg): the light look's and the dark look's. */
    private val light = 0xFFF0F4F9.toInt()
    private val dark = 0xFF282A2C.toInt()

    @Test
    fun theLetterReadsOnItsCircleInBothLooks() {
        for (site in Profiles.COLORS) {
            for ((base, night) in listOf(light to false, dark to true)) {
                val (fill, ink) = Ui.LetterTile.colours(site, base, night)
                assertTrue("letter on circle for ${Integer.toHexString(site)}, night=$night", Contrast.ratio(ink, fill) >= Contrast.TEXT)
                // A tint of the site's colour, not the holder's grey.
                assertNotEquals(base, fill)
            }
        }
    }

    @Test
    fun theCircleIsPaleInTheLightLookAndDeepInTheDark() {
        for (site in Profiles.COLORS) {
            val (lightFill, _) = Ui.LetterTile.colours(site, light, night = false)
            assertTrue(Contrast.luminance(lightFill) > Contrast.luminance(site))
            val (darkFill, darkInk) = Ui.LetterTile.colours(site, dark, night = true)
            assertTrue(Contrast.luminance(darkFill) < Contrast.luminance(darkInk))
        }
    }
}
