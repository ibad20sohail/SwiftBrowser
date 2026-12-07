package com.swiftbrowser.ui

import com.swiftbrowser.R
import com.swiftbrowser.ui.PipRules.Button.NEXT
import com.swiftbrowser.ui.PipRules.Button.PAUSE
import com.swiftbrowser.ui.PipRules.Button.PLAY
import com.swiftbrowser.ui.PipRules.Button.PREVIOUS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PipRulesTest {
    private fun enters(
        setting: Boolean = true, supported: Boolean = true, playing: Boolean = true, video: Boolean = true,
        pageOnScreen: Boolean = true, covered: Boolean = false, ownLaunch: Boolean = false,
    ) = PipRules.enters(setting, supported, playing, video, pageOnScreen, covered, ownLaunch)

    @Test
    fun aVideoPlayingOnThePageGoesIntoTheSmallWindow() {
        assertTrue(enters())
    }

    @Test
    fun notWithTheSettingOffOrOnAPhoneWithoutSmallWindows() {
        assertFalse(enters(setting = false))
        assertFalse(enters(supported = false))
    }

    @Test
    fun notForAPausedVideoOrForMusic() {
        assertFalse(enters(playing = false))
        // Sound alone (a song, with a silent clip beside it or not) keeps playing in the background, as before.
        assertFalse(enters(video = false))
        assertFalse(enters(playing = false, video = false))
    }

    @Test
    fun notWhileSomethingCoversThePage() {
        // The tab grid, the home page, Swift out of sight.
        assertFalse(enters(pageOnScreen = false))
        // A sheet or a question of Swift's.
        assertFalse(enters(covered = true))
    }

    @Test
    fun notWhenSwiftOpensAnotherScreenItself() {
        assertFalse(enters(ownLaunch = true))
    }

    @Test
    fun aLeavingJustAfterSwiftOpenedAScreenIsItsOwn() {
        assertTrue(PipRules.ownLaunch(now = 5_000, launchedAt = 5_000))
        assertTrue(PipRules.ownLaunch(now = 5_400, launchedAt = 5_000))
        assertTrue(PipRules.ownLaunch(now = 5_999, launchedAt = 5_000))
        // A second later it is the user leaving.
        assertFalse(PipRules.ownLaunch(now = 6_000, launchedAt = 5_000))
        assertFalse(PipRules.ownLaunch(now = 60_000, launchedAt = 5_000))
        // Nothing was opened.
        assertFalse(PipRules.ownLaunch(now = 500, launchedAt = 0))
        // A clock that went back is no opening.
        assertFalse(PipRules.ownLaunch(now = 4_000, launchedAt = 5_000))
    }

    @Test
    fun theWindowTakesTheVideosOwnShape() {
        assertEquals(16 to 9, PipRules.aspect(1920, 1080))
        assertEquals(4 to 3, PipRules.aspect(640, 480))
        // A phone's upright video.
        assertEquals(9 to 16, PipRules.aspect(1080, 1920))
        assertEquals(1 to 1, PipRules.aspect(720, 720))
    }

    @Test
    fun theSameShapeAtAnotherSizeIsTheSameShape() {
        // A stream that changes its quality as it plays doesn't change the window.
        assertEquals(PipRules.aspect(640, 360), PipRules.aspect(1920, 1080))
        assertEquals(PipRules.aspect(1280, 720), PipRules.aspect(3840, 2160))
        assertEquals(PipRules.aspect(480, 360), PipRules.aspect(1440, 1080))
    }

    @Test
    fun anUnknownSizeIsSixteenByNine() {
        assertEquals(16 to 9, PipRules.aspect(0, 0))
        assertEquals(16 to 9, PipRules.aspect(1920, 0))
        assertEquals(16 to 9, PipRules.aspect(0, 1080))
        assertEquals(16 to 9, PipRules.aspect(-5, 1080))
    }

    @Test
    fun aShapeAndroidRefusesIsBroughtWithinItsLimits() {
        // Wider than 2.39:1.
        assertEquals(239 to 100, PipRules.aspect(3840, 1080))
        assertEquals(239 to 100, PipRules.aspect(2400, 1000))
        // Taller than 1:2.39.
        assertEquals(100 to 239, PipRules.aspect(1080, 3840))
        assertEquals(100 to 239, PipRules.aspect(1000, 2400))
        // Exactly at the limits, and just inside them: kept.
        assertEquals(239 to 100, PipRules.aspect(2390, 1000))
        assertEquals(100 to 239, PipRules.aspect(1000, 2390))
        assertEquals(2389 to 1000, PipRules.aspect(2389, 1000))
        // Cinema films (2.35:1) fit.
        assertEquals(1920 to 817, PipRules.aspect(1920, 817))
        // Sizes too big to multiply as whole numbers of 32 bits.
        assertEquals(239 to 100, PipRules.aspect(Int.MAX_VALUE, 2))
        assertEquals(100 to 239, PipRules.aspect(2, Int.MAX_VALUE))
    }

    @Test
    fun everyShapeIsOneAndroidAllows() {
        for ((w, h) in listOf(1 to 1, 1 to 100_000, 100_000 to 1, 239 to 100, 240 to 100, 100 to 240, 16 to 9, 9 to 16, 21 to 9)) {
            val (a, b) = PipRules.aspect(w, h)
            assertTrue("$w x $h", a > 0 && b > 0)
            val ratio = a.toDouble() / b
            assertTrue("$w x $h gave $ratio", ratio <= 2.39 + 1e-9 && ratio >= 1 / 2.39 - 1e-9)
        }
    }

    @Test
    fun aFramesWordOnItsVideoIsChecked() {
        assertEquals(PipRules.Picture.SIZE, PipRules.picture(1280, 720))
        assertEquals(PipRules.Picture.SIZE, PipRules.picture(1, 1))
        assertEquals(PipRules.Picture.SIZE, PipRules.picture(7680, 4320))
        // No video plays there any more.
        assertEquals(PipRules.Picture.NONE, PipRules.picture(0, 0))
        // Nothing was said (a message without its numbers).
        assertNull(PipRules.picture(-1, -1))
        // Not sizes a video has.
        assertNull(PipRules.picture(1280, 0))
        assertNull(PipRules.picture(0, 720))
        assertNull(PipRules.picture(-1280, 720))
        assertNull(PipRules.picture(1280, -720))
        assertNull(PipRules.picture(40_000, 720))
        assertNull(PipRules.picture(1280, Int.MAX_VALUE))
    }

    private fun buttons(playing: Boolean = true, previous: Boolean = false, next: Boolean = false, max: Int = 3) =
        PipRules.buttons(playing, previous, next, max)

    @Test
    fun theWindowAlwaysHasPauseOrPlay() {
        assertEquals(listOf(PipRules.Button.PAUSE), buttons(playing = true))
        // Paused, or ended.
        assertEquals(listOf(PipRules.Button.PLAY), buttons(playing = false))
    }

    @Test
    fun previousAndNextOnlyWhenThePageOffersThemAndInTheirOrder() {
        assertEquals(listOf(PREVIOUS, PAUSE, NEXT), buttons(previous = true, next = true))
        assertEquals(listOf(PREVIOUS, PLAY, NEXT), buttons(playing = false, previous = true, next = true))
        // The first of a list has nothing before it, the last nothing after.
        assertEquals(listOf(PAUSE, NEXT), buttons(next = true))
        assertEquals(listOf(PREVIOUS, PAUSE), buttons(previous = true))
    }

    @Test
    fun whenNotAllButtonsFitPauseOrPlayIsKept() {
        assertEquals(listOf(PAUSE), buttons(previous = true, next = true, max = 2))
        assertEquals(listOf(PLAY), buttons(playing = false, previous = true, next = true, max = 1))
        assertEquals(listOf(PAUSE), buttons(next = true, max = 1))
        // What fits is shown.
        assertEquals(listOf(PAUSE, NEXT), buttons(next = true, max = 2))
        assertEquals(listOf(PREVIOUS, PAUSE, NEXT), buttons(previous = true, next = true, max = 5))
        // A phone that shows none.
        assertTrue(buttons(previous = true, next = true, max = 0).isEmpty())
    }

    @Test
    fun theButtonsHaveTheNotificationsPicturesAndWords() {
        assertEquals(listOf("Previous", "Play", "Pause", "Next"), listOf(PREVIOUS, PLAY, PAUSE, NEXT).map { it.title })
        assertEquals(R.drawable.ic_fast_rewind, PREVIOUS.icon)
        assertEquals(R.drawable.ic_play, PLAY.icon)
        assertEquals(R.drawable.ic_pause, PAUSE.icon)
        assertEquals(R.drawable.ic_fast_forward, NEXT.icon)
    }

    @Test
    fun aStoppedScreenMeansTheWindowWasClosed() {
        // Older Androids stop the screen first, then say the window went.
        assertEquals(PipRules.Left.CLOSED, PipRules.left(stopped = true, resumed = false))
    }

    @Test
    fun aScreenInFrontMeansItWasOpenedUp() {
        assertEquals(PipRules.Left.OPENED, PipRules.left(stopped = false, resumed = true))
    }

    @Test
    fun otherwiseWhatComesNextTells() {
        assertEquals(PipRules.Left.UNKNOWN, PipRules.left(stopped = false, resumed = false))
        // The screen stops soon after: it was closed.
        assertTrue(PipRules.closedByStop(now = 20_300, leftAt = 20_000))
        assertTrue(PipRules.closedByStop(now = 30_000, leftAt = 20_000))
        // Much later: something else (the screen turned off after the window was opened up).
        assertFalse(PipRules.closedByStop(now = 30_001, leftAt = 20_000))
        // The window didn't go, or the screen came to the front since.
        assertFalse(PipRules.closedByStop(now = 20_300, leftAt = 0))
    }
}
