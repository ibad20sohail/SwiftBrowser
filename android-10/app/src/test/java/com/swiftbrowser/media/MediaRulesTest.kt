package com.swiftbrowser.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.MediaSession.Feature

class MediaRulesTest {
    @Test
    fun webAddressesOfVideosAreKept() {
        assertTrue(MediaRules.acceptable("https://cdn.example.com/v/movie.mp4"))
        assertTrue(MediaRules.acceptable("http://example.com:8080/live/master.m3u8?token=abc"))
        assertTrue(MediaRules.acceptable("HTTPS://Example.com/a.mp4"))
    }

    @Test
    fun otherSchemesFromAPageAreDropped() {
        for (url in listOf(
            "javascript:alert(1)", "data:video/mp4;base64,AAAA", "blob:https://example.com/123",
            "file:///sdcard/a.mp4", "content://media/1", "intent://x#Intent;end", "ftp://example.com/a.mp4",
        )) assertFalse(url, MediaRules.acceptable(url))
    }

    @Test
    fun brokenOrHugeAddressesAreDropped() {
        assertFalse(MediaRules.acceptable(""))
        assertFalse(MediaRules.acceptable("https:///no-host.mp4"))
        assertFalse(MediaRules.acceptable("https://:443/no-host.mp4"))
        assertFalse(MediaRules.acceptable("https://example.com/a b.mp4"))
        assertFalse(MediaRules.acceptable("https://example.com/a.mp4\nX-Header: 1"))
        assertFalse(MediaRules.acceptable("https://example.com/" + "a".repeat(MediaRules.MAX_URL)))
    }

    @Test
    fun aPageWithAPlaylistHasTracksToGoTo() {
        val plain = Feature.PLAY or Feature.PAUSE or Feature.STOP or Feature.SEEK_TO or Feature.SEEK_FORWARD or Feature.SEEK_BACKWARD
        // A single video: nothing to go to.
        assertFalse(MediaRules.hasNext(plain))
        assertFalse(MediaRules.hasPrevious(plain))
        // The first of a list has a next one only, the last a previous one only.
        assertTrue(MediaRules.hasNext(plain or Feature.NEXT_TRACK))
        assertFalse(MediaRules.hasPrevious(plain or Feature.NEXT_TRACK))
        assertTrue(MediaRules.hasPrevious(plain or Feature.PREVIOUS_TRACK))
        assertFalse(MediaRules.hasNext(plain or Feature.PREVIOUS_TRACK))
        assertTrue(MediaRules.hasNext(plain or Feature.NEXT_TRACK or Feature.PREVIOUS_TRACK))
        assertTrue(MediaRules.hasPrevious(plain or Feature.NEXT_TRACK or Feature.PREVIOUS_TRACK))
        // A page that has said nothing (or is gone).
        assertFalse(MediaRules.hasNext(0L))
        assertFalse(MediaRules.hasPrevious(0L))
    }
}
