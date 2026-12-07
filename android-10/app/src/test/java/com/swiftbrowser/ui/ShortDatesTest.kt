package com.swiftbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ShortDatesTest {
    private val dates = ShortDates(SimpleDateFormat("HH:mm", Locale.UK), Locale.UK)

    /** The time at [hour]:[minute] on that day, in the time zone of the machine running the test. */
    private fun at(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month, day, hour, minute, 0)
        }.timeInMillis

    private val now = at(2026, Calendar.NOVEMBER, 5, 14, 30)

    @Test
    fun todayIsTheTime() {
        assertEquals("09:05", dates.text(at(2026, Calendar.NOVEMBER, 5, 9, 5), now))
        assertEquals("00:00", dates.text(at(2026, Calendar.NOVEMBER, 5, 0, 0), now))
    }

    @Test
    fun earlierThisYearIsTheDayAndMonth() {
        assertEquals("4 Nov", dates.text(at(2026, Calendar.NOVEMBER, 4, 23, 59), now))
        assertEquals("1 Jan", dates.text(at(2026, Calendar.JANUARY, 1), now))
    }

    @Test
    fun anotherYearHasTheYear() {
        assertEquals("31 Dec 2025", dates.text(at(2025, Calendar.DECEMBER, 31, 23, 59), now))
        assertEquals("5 Nov 2024", dates.text(at(2024, Calendar.NOVEMBER, 5), now))
    }

    @Test
    fun aClockSetAheadStillReadsAsADate() {
        assertEquals("6 Nov", dates.text(at(2026, Calendar.NOVEMBER, 6), now))
        assertEquals("1 Jan 2027", dates.text(at(2027, Calendar.JANUARY, 1), now))
    }

    @Test
    fun aTimeNotKnownIsNothing() {
        assertNull(dates.text(0, now))
        assertNull(dates.text(-1, now))
    }

    @Test
    fun theSameFormatterComesOutRightRowAfterRow() {
        // One object serves a whole list: each row is worked out afresh from what it is given.
        assertEquals("09:05", dates.text(at(2026, Calendar.NOVEMBER, 5, 9, 5), now))
        assertEquals("4 Nov", dates.text(at(2026, Calendar.NOVEMBER, 4), now))
        assertEquals("31 Dec 2025", dates.text(at(2025, Calendar.DECEMBER, 31), now))
        assertEquals("09:05", dates.text(at(2026, Calendar.NOVEMBER, 5, 9, 5), now))
    }

    // ------------------------------------------------------------------ 3.2.1: Chrome's day headings

    @Test
    fun theTimeAloneForARowUnderItsDaysHeading() {
        assertEquals("09:05", dates.time(at(2026, Calendar.NOVEMBER, 4, 9, 5)))
        assertEquals("23:59", dates.time(at(2025, Calendar.DECEMBER, 31, 23, 59)))
        assertNull(dates.time(0))
        assertNull(dates.time(-1))
    }

    @Test
    fun aDayRunsFromMidnightToMidnight() {
        assertEquals(at(2026, Calendar.NOVEMBER, 5, 0, 0), dates.dayStart(now))
        assertEquals(at(2026, Calendar.NOVEMBER, 6, 0, 0), dates.dayEnd(now))
        assertEquals(at(2026, Calendar.NOVEMBER, 5, 0, 0), dates.dayStart(at(2026, Calendar.NOVEMBER, 5, 0, 0)))
        assertEquals(at(2027, Calendar.JANUARY, 1, 0, 0), dates.dayEnd(at(2026, Calendar.DECEMBER, 31, 23, 59)))
    }

    @Test
    fun todayYesterdayOrAnotherDay() {
        assertEquals(ShortDates.TODAY, dates.dayKind(at(2026, Calendar.NOVEMBER, 5, 0, 0), now))
        assertEquals(ShortDates.TODAY, dates.dayKind(at(2026, Calendar.NOVEMBER, 5, 23, 59), now))
        assertEquals(ShortDates.YESTERDAY, dates.dayKind(at(2026, Calendar.NOVEMBER, 4, 0, 0), now))
        assertEquals(ShortDates.YESTERDAY, dates.dayKind(at(2026, Calendar.NOVEMBER, 4, 23, 59), now))
        assertEquals(ShortDates.ANOTHER, dates.dayKind(at(2026, Calendar.NOVEMBER, 3, 23, 59), now))
        assertEquals(ShortDates.ANOTHER, dates.dayKind(at(2025, Calendar.NOVEMBER, 5), now))
    }

    @Test
    fun historysHeadingsAreChromes() {
        assertEquals("Today - 5 Nov 2026", dates.historyHeading(at(2026, Calendar.NOVEMBER, 5, 9, 5), now))
        assertEquals("Yesterday - 4 Nov 2026", dates.historyHeading(at(2026, Calendar.NOVEMBER, 4, 23, 59), now))
        assertEquals("3 Nov 2026", dates.historyHeading(at(2026, Calendar.NOVEMBER, 3, 12, 0), now))
        assertEquals("31 Dec 2025", dates.historyHeading(at(2025, Calendar.DECEMBER, 31), now))
    }

    @Test
    fun downloadsHeadingsAreChromes() {
        assertEquals("Today", dates.downloadsHeading(at(2026, Calendar.NOVEMBER, 5, 0, 0), now))
        assertEquals("Yesterday", dates.downloadsHeading(at(2026, Calendar.NOVEMBER, 4, 12, 0), now))
        assertEquals("3 Nov 2026", dates.downloadsHeading(at(2026, Calendar.NOVEMBER, 3, 12, 0), now))
        assertEquals("5 Nov 2025", dates.downloadsHeading(at(2025, Calendar.NOVEMBER, 5), now))
    }

    @Test
    fun yesterdayAcrossANewYear() {
        val newYearsDay = at(2027, Calendar.JANUARY, 1, 10, 0)
        assertEquals("Yesterday - 31 Dec 2026", dates.historyHeading(at(2026, Calendar.DECEMBER, 31, 22, 0), newYearsDay))
        assertEquals("Yesterday", dates.downloadsHeading(at(2026, Calendar.DECEMBER, 31, 0, 0), newYearsDay))
        assertEquals("30 Dec 2026", dates.downloadsHeading(at(2026, Calendar.DECEMBER, 30, 23, 59), newYearsDay))
    }

    @Test
    fun aDayStillToComeIsNamedByItsDate() {
        // A page visited while the phone's clock was set ahead: not "today".
        assertEquals(ShortDates.ANOTHER, dates.dayKind(at(2026, Calendar.NOVEMBER, 6, 0, 0), now))
        assertEquals("6 Nov 2026", dates.historyHeading(at(2026, Calendar.NOVEMBER, 6, 8, 0), now))
        assertEquals("1 Jan 2027", dates.downloadsHeading(at(2027, Calendar.JANUARY, 1), now))
    }

    @Test
    fun headingsAndRowsShareOneFormatter() {
        // A heading worked out between two rows leaves the rows' dates right.
        assertEquals("4 Nov", dates.text(at(2026, Calendar.NOVEMBER, 4), now))
        assertEquals("Today - 5 Nov 2026", dates.historyHeading(at(2026, Calendar.NOVEMBER, 5, 9, 5), now))
        assertEquals("09:05", dates.text(at(2026, Calendar.NOVEMBER, 5, 9, 5), now))
    }
}
