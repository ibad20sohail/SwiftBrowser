package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class BookmarkFoldersTest {
    @Test
    fun aNameIsTrimmedAndKeptShort() {
        assertEquals("Recipes", BookmarkFolders.clean("  Recipes \n"))
        assertEquals("", BookmarkFolders.clean("   "))
        assertEquals(BookmarkFolders.MAX_NAME, BookmarkFolders.clean("x".repeat(200)).length)
    }

    @Test
    fun foldersInUseAndNewOnesShowTogetherByName() {
        // "" is the top of the list: not a folder.
        val used = listOf("", "work", "Recipes", "work", "")
        assertEquals(listOf("Albums", "Recipes", "work", "Zoo"), BookmarkFolders.all(used, setOf("Zoo", "Albums")))
    }

    @Test
    fun aNewFolderAlreadyInUseShowsOnce() {
        assertEquals(listOf("Recipes"), BookmarkFolders.all(listOf("Recipes"), setOf("Recipes")))
    }

    @Test
    fun noFoldersAtAll() {
        assertEquals(emptyList<String>(), BookmarkFolders.all(listOf("", ""), emptySet()))
    }

    @Test
    fun aNewFolderStopsWaitingWithItsFirstBookmark() {
        assertEquals(setOf("Zoo"), BookmarkFolders.stillWaiting(setOf("Zoo", "Recipes"), listOf("", "Recipes", "work")))
        assertEquals(setOf("Zoo", "Recipes"), BookmarkFolders.stillWaiting(setOf("Zoo", "Recipes"), listOf("", "work")))
        assertEquals(emptySet<String>(), BookmarkFolders.stillWaiting(emptySet(), listOf("work")))
    }

    @Test
    fun aWaitingFolderIsRenamedOrRemoved() {
        assertEquals(setOf("Zoo", "Food"), BookmarkFolders.renamed(setOf("Zoo", "Recipes"), "Recipes", "Food"))
        assertEquals(setOf("Zoo"), BookmarkFolders.renamed(setOf("Zoo", "Recipes"), "Recipes", ""))
    }

    @Test
    fun aFolderThatIsNotWaitingChangesNothing() {
        val waiting = setOf("Zoo")
        assertSame(waiting, BookmarkFolders.renamed(waiting, "work", "Work"))
        assertSame(waiting, BookmarkFolders.renamed(waiting, "work", ""))
    }
}
