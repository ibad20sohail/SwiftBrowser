package com.swiftbrowser.ui

import android.content.Context
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 3.0.5: the one short date of Swift's lists (Downloads, Files, the recycle bin, the cleaner and the
 * network folders; before, each said it its own way, "4 Nov" here and "Nov 5" there): the time for
 * today, "5 Nov" for this year, "5 Nov 2025" for older years. Long dates (a file's details) stay as
 * they are.
 *
 * 3.2.1: and the day headings of History and Downloads as Chrome words them ("Today - 7 Dec 2026",
 * "Yesterday", "5 Dec 2026"), with the time alone for a row under its day's heading.
 *
 * One per screen: its formatters and calendars are reused, so a long list doesn't make new ones for
 * every row while it scrolls (a slow phone).
 */
class ShortDates internal constructor(private val timeOfDay: DateFormat, locale: Locale) {
    constructor(ctx: Context) : this(android.text.format.DateFormat.getTimeFormat(ctx), Locale.getDefault())

    private val dayAndMonth = SimpleDateFormat("d MMM", locale)
    private val dayMonthAndYear = SimpleDateFormat("d MMM yyyy", locale)
    private val nowCalendar = Calendar.getInstance()
    private val thenCalendar = Calendar.getInstance()

    /** [time] as a list shows it, or null when it isn't known. */
    fun text(time: Long, now: Long = System.currentTimeMillis()): String? {
        if (time <= 0) return null
        nowCalendar.timeInMillis = now
        thenCalendar.timeInMillis = time
        val sameYear = nowCalendar.get(Calendar.YEAR) == thenCalendar.get(Calendar.YEAR)
        val format = when {
            !sameYear -> dayMonthAndYear
            nowCalendar.get(Calendar.DAY_OF_YEAR) == thenCalendar.get(Calendar.DAY_OF_YEAR) -> timeOfDay
            else -> dayAndMonth
        }
        return format.format(Date(time))
    }

    /** 3.2.1: the time of day alone ("14:05"), for a row whose day its heading says; null when it isn't known. */
    fun time(time: Long): String? = if (time <= 0) null else timeOfDay.format(Date(time))

    /** 3.2.1: when the day [time] is in began, by the phone's clock. */
    fun dayStart(time: Long): Long {
        thenCalendar.timeInMillis = time
        thenCalendar.set(Calendar.HOUR_OF_DAY, 0)
        thenCalendar.set(Calendar.MINUTE, 0)
        thenCalendar.set(Calendar.SECOND, 0)
        thenCalendar.set(Calendar.MILLISECOND, 0)
        return thenCalendar.timeInMillis
    }

    /** 3.2.1: when the day after [time]'s begins (a day is 23 or 25 hours long when the clocks change). */
    fun dayEnd(time: Long): Long {
        thenCalendar.timeInMillis = dayStart(time)
        thenCalendar.add(Calendar.DAY_OF_YEAR, 1)
        return thenCalendar.timeInMillis
    }

    /**
     * 3.2.1: which day [time] is in, seen from [now]: [TODAY], [YESTERDAY] or [ANOTHER] (any earlier
     * day, and a day still to come: a visit made while the phone's clock was set ahead).
     */
    fun dayKind(time: Long, now: Long = System.currentTimeMillis()): Int {
        val today = dayStart(now)
        return when {
            time >= dayEnd(now) -> ANOTHER
            time >= today -> TODAY
            time >= dayStart(today - 1) -> YESTERDAY
            else -> ANOTHER
        }
    }

    /** 3.2.1: History's heading for the day [time] is in: "Today - 7 Dec 2026", "Yesterday - 6 Dec 2026", then the date alone. */
    fun historyHeading(time: Long, now: Long = System.currentTimeMillis()): String {
        val date = dayMonthAndYear.format(Date(time))
        return when (dayKind(time, now)) {
            TODAY -> "Today - $date"
            YESTERDAY -> "Yesterday - $date"
            else -> date
        }
    }

    /** 3.2.1: Downloads' heading for the day [time] is in: "Today", "Yesterday", then the date. */
    fun downloadsHeading(time: Long, now: Long = System.currentTimeMillis()): String = when (dayKind(time, now)) {
        TODAY -> "Today"
        YESTERDAY -> "Yesterday"
        else -> dayMonthAndYear.format(Date(time))
    }

    companion object {
        const val TODAY = 0
        const val YESTERDAY = 1
        const val ANOTHER = 2
    }
}
