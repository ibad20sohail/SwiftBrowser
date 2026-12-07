package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.2.1: the address bar's suggestions in the order the list shows them, with their cards' corners and gaps (SuggestionRows). */
class SuggestionRowsTest {
    private fun search(words: String) = Suggestion(Suggestion.Kind.SEARCH, words, "https://search.test/?q=$words")

    private fun site(name: String, kind: Suggestion.Kind = Suggestion.Kind.HISTORY) = Suggestion(kind, name, "https://$name/")

    /** A group as the builder takes it: its heading (or none) and its suggestions. */
    private fun group(title: String?, vararg items: Suggestion): Pair<String?, List<Suggestion>> = Pair(title, items.toList())

    /** Each row in short: P the page's card, T the tiles, a heading by its title in brackets, a suggestion by its title. */
    private fun names(rows: List<SuggestionRows.Placed>): List<String> = rows.map {
        when (val r = it.row) {
            SuggestionRows.PageCard -> "P"
            SuggestionRows.Tiles -> "T"
            is SuggestionRows.Heading -> "[${r.title}]"
            is SuggestionRows.Item -> r.suggestion.title
        }
    }

    private val typing = listOf(
        group(null, search("tea")),
        group("Search suggestions", search("tea time"), search("tea tree"), search("teapot")),
        group("Open tabs"),
        group("Bookmarks", site("tea.example", Suggestion.Kind.BOOKMARK)),
        group("History", site("a.example"), site("b.example")),
    )

    private val nothingTyped = listOf(
        group(null, Suggestion(Suggestion.Kind.CLIPBOARD, "Link you copied", "https://copied.example/")),
        group("Bookmarks", site("one.example", Suggestion.Kind.BOOKMARK), site("two.example", Suggestion.Kind.BOOKMARK)),
        group("Recent sites", site("three.example")),
    )

    @Test
    fun whileTypingEachGroupIsACardUnderItsHeading() {
        val rows = SuggestionRows.build(page = false, tiles = false, groups = typing, bottom = false)
        assertEquals(
            listOf("tea", "[Search suggestions]", "tea time", "tea tree", "teapot", "[Bookmarks]", "tea.example", "[History]", "a.example", "b.example"),
            names(rows),
        )
        // What was typed is a card of its own; a group's first and last rows have the card's corners.
        assertEquals(RowCorners.SINGLE, rows[0].corners)
        assertEquals(listOf(RowCorners.FIRST, RowCorners.MIDDLE, RowCorners.LAST), rows.subList(2, 5).map { it.corners })
        assertEquals(RowCorners.SINGLE, rows[6].corners)
        assertEquals(listOf(RowCorners.FIRST, RowCorners.LAST), rows.subList(8, 10).map { it.corners })
    }

    @Test
    fun rowsOfACardAreAHairApartAndNothingElseIs() {
        val rows = SuggestionRows.build(page = false, tiles = false, groups = typing, bottom = false)
        assertEquals(listOf(0, 0, 0, 1, 1, 0, 0, 0, 0, 1), rows.map { it.gapAbove })
    }

    @Test
    fun beforeAnythingIsTypedThePageThenTheCopiedLinkThenTheTiles() {
        val rows = SuggestionRows.build(page = true, tiles = true, groups = nothingTyped, bottom = false)
        assertEquals(
            listOf("P", "Link you copied", "T", "[Bookmarks]", "one.example", "two.example", "[Recent sites]", "three.example"),
            names(rows),
        )
        // The page's card and the copied link's are two cards, kept apart.
        assertEquals(RowCorners.SINGLE, rows[0].corners)
        assertEquals(RowCorners.SINGLE, rows[1].corners)
        assertEquals(0, rows[0].gapAbove)
        assertEquals(SuggestionRows.CARD_GAP, rows[1].gapAbove)
        // The tiles and a heading have their own room.
        assertEquals(0, rows[2].gapAbove)
        assertEquals(0, rows[3].gapAbove)
        assertEquals(0, rows[4].gapAbove)
        assertEquals(SuggestionRows.ROW_GAP, rows[5].gapAbove)
    }

    @Test
    fun theTilesComeLastWhenNoGroupHasAHeading() {
        val rows = SuggestionRows.build(page = true, tiles = true, groups = listOf(group(null), group("Bookmarks")), bottom = false)
        assertEquals(listOf("P", "T"), names(rows))
        assertEquals(listOf("T"), names(SuggestionRows.build(page = false, tiles = true, groups = emptyList(), bottom = false)))
    }

    @Test
    fun emptyGroupsLeaveNothingBehind() {
        val rows = SuggestionRows.build(page = false, tiles = false, groups = listOf(group(null), group("Open tabs")), bottom = false)
        assertTrue(rows.isEmpty())
    }

    @Test
    fun withTheBarAtTheBottomTheSameOrderRunsUpFromTheBar() {
        // The list is laid out from the bottom up: its first row is the one next to the bar.
        val rows = SuggestionRows.build(page = true, tiles = true, groups = nothingTyped, bottom = true)
        assertEquals(
            listOf("P", "Link you copied", "T", "two.example", "one.example", "[Bookmarks]", "three.example", "[Recent sites]"),
            names(rows),
        )
        // On the screen, top to bottom, each group still reads downwards under its heading.
        assertEquals(
            listOf("[Recent sites]", "three.example", "[Bookmarks]", "one.example", "two.example", "T", "Link you copied", "P"),
            names(rows.reversed()),
        )
    }

    @Test
    fun withTheBarAtTheBottomCornersAndGapsAreAsTheScreenShowsThem() {
        val rows = SuggestionRows.build(page = true, tiles = true, groups = nothingTyped, bottom = true)
        val seen = rows.reversed()
        // "one.example" is the upper row of its card on the screen, "two.example" the lower one, a hair under it.
        assertEquals(RowCorners.FIRST, seen[3].corners)
        assertEquals(RowCorners.LAST, seen[4].corners)
        assertEquals(0, seen[3].gapAbove)
        assertEquals(SuggestionRows.ROW_GAP, seen[4].gapAbove)
        // The page's card, next to the bar, is kept apart from the copied link's card above it.
        assertEquals(RowCorners.SINGLE, seen[7].corners)
        assertEquals(SuggestionRows.CARD_GAP, seen[7].gapAbove)
        assertEquals(0, seen[6].gapAbove)
        assertEquals(0, seen[0].gapAbove)
    }

    @Test
    fun theSameSuggestionsGiveTheSameListTopOrBottomButForTheirOrder() {
        val top = SuggestionRows.build(page = false, tiles = false, groups = typing, bottom = false)
        val bottom = SuggestionRows.build(page = false, tiles = false, groups = typing, bottom = true)
        assertEquals(names(top).sorted(), names(bottom).sorted())
        // What was typed is next to the bar either way: first in both lists.
        assertEquals("tea", names(top).first())
        assertEquals("tea", names(bottom).first())
    }
}
