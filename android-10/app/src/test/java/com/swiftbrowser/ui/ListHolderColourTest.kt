package com.swiftbrowser.ui

import com.swiftbrowser.R
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.2.2: the round holder behind the icons of History, Bookmarks and Downloads (ListRows.HOLDER_FILL)
 * shows on everything a row can stand on, in both looks: it was the page's own white in the light look.
 */
class ListHolderColourTest {
    private val root = listOf("src/main", "app/src/main").first { File(it).isDirectory }
    private val entry = Regex("<color name=\"([a-z0-9_]+)\">([^<]+)</color>")

    /** What a round shape needs to be seen on its background: Chrome's pale grey on white is 1.1:1. */
    private val shows = 1.08

    /** The colours of [folders] (res/values…), later ones over earlier ones, as Android reads them. */
    private fun colours(vararg folders: String): Map<String, String> {
        val all = HashMap<String, String>()
        for (folder in folders) for (file in listOf("colors.xml", "m3.xml")) {
            val f = File("$root/res/$folder/$file")
            if (f.isFile) entry.findAll(f.readText()).forEach { all[it.groupValues[1]] = it.groupValues[2].trim() }
        }
        return all
    }

    private fun value(colours: Map<String, String>, name: String): Int {
        var v = colours.getValue(name)
        while (v.startsWith("@color/")) v = colours.getValue(v.removePrefix("@color/"))
        return v.removePrefix("#").toLong(16).toInt()
    }

    /** The role's name in the resources, read from where ListRows names it. */
    private val role: String = Regex("HOLDER_FILL = R\\.color\\.([a-z0-9_]+)")
        .find(File("$root/java/com/swiftbrowser/ui/ListRows.kt").readText())!!.groupValues[1]

    private val backgrounds = listOf("page_bg", "card_bg", "sheet_bg")

    @Test
    fun itShowsOnThePageACardAndASheetInTheStockLooks() {
        for ((look, colours) in listOf("light" to colours("values"), "dark" to colours("values", "values-night"))) {
            val holder = value(colours, role)
            for (bg in backgrounds) {
                val step = Contrast.ratio(holder, value(colours, bg))
                assertTrue("$look, on $bg: $step", step >= shows)
            }
        }
    }

    @Test
    fun theLightLooksHolderIsChromesPaleGrey() {
        // Material's surface container on the surface: the page stays white, the circle is a little darker.
        val light = colours("values")
        assertTrue(Contrast.luminance(value(light, role)) < Contrast.luminance(value(light, "page_bg")))
        assertTrue(Contrast.ratio(value(light, role), value(light, "page_bg")) < 1.2)
    }

    @Test
    fun itShowsOnYourOwnLightBackgrounds() {
        val grey = 0xFF444746.toInt()
        for (page in Palette.lightBackgrounds.map { it.seed } + listOf(0xFF8899AA, 0xFFFFE0F0).map { Palette.limitLight(it.toInt()) }) {
            val roles = Palette.lightRoles(page, grey)
            val holder = roles.getValue(ListRows.HOLDER_FILL)
            for (bg in listOf(R.color.page_bg, R.color.card_bg, R.color.sheet_bg)) {
                assertTrue("%08X".format(page), Contrast.ratio(holder, roles.getValue(bg)) >= shows)
            }
        }
    }

    @Test
    fun itShowsOnYourOwnDarkBackgrounds() {
        val grey = 0xFFC4C7C5.toInt()
        for (page in Palette.darkBackgrounds.map { it.seed } + listOf(0xFF2B1F3C, 0xFF8899AA).map { Palette.limitDark(it.toInt()) }) {
            val roles = Palette.darkRoles(page, grey)
            val holder = roles.getValue(ListRows.HOLDER_FILL)
            // On the page, where these rows are; a card or a sheet there is a step under it.
            assertTrue("%08X".format(page), Contrast.ratio(holder, roles.getValue(R.color.page_bg)) >= 1.25)
            assertTrue("%08X".format(page), Contrast.luminance(holder) > Contrast.luminance(roles.getValue(R.color.card_bg)))
        }
    }
}
