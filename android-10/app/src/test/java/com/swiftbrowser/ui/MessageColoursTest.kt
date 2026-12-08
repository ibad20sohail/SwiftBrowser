package com.swiftbrowser.ui

import com.swiftbrowser.R
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.3: short messages in reversed colours (Messages, Palette): their text reads on your own backgrounds too. */
class MessageColoursTest {
    /** The stock text of a reversed message (values/m3.xml, values-night/m3.xml: m3_inverse_on_surface). */
    private val lightLookText = 0xFFF2F2F2.toInt()
    private val darkLookText = 0xFF303030.toInt()
    private val grey = 0xFF808080.toInt()

    @Test
    fun stockMessagesRead() {
        assertTrue(Contrast.ratio(lightLookText, 0xFF303030.toInt()) >= Contrast.TEXT)
        assertTrue(Contrast.ratio(darkLookText, 0xFFE3E3E3.toInt()) >= Contrast.TEXT)
    }

    @Test
    fun readsOnYourOwnLightBackgrounds() {
        for (page in Palette.lightBackgrounds.map { it.seed } + listOf(0xFF8899AA, 0xFFFFE0F0, 0xFFFFFFFF).map { Palette.limitLight(it.toInt()) }) {
            val bg = Palette.lightRoles(page, grey).getValue(R.color.message_bg)
            assertTrue("%08X".format(page), Contrast.ratio(lightLookText, bg) >= Contrast.TEXT)
            // Dark on a light page: it stands out.
            assertTrue("%08X".format(page), Contrast.luminance(bg) < Contrast.luminance(page))
        }
    }

    @Test
    fun readsOnYourOwnDarkBackgrounds() {
        for (page in Palette.darkBackgrounds.map { it.seed } + listOf(0xFF2B1F3C, 0xFF8899AA, 0xFF000000).map { Palette.limitDark(it.toInt()) }) {
            val bg = Palette.darkRoles(page, grey).getValue(R.color.message_bg)
            assertTrue("%08X".format(page), Contrast.ratio(darkLookText, bg) >= Contrast.TEXT)
            assertTrue("%08X".format(page), Contrast.luminance(bg) > Contrast.luminance(page))
        }
    }
}
