package com.swiftbrowser.core

import android.content.Context
import com.swiftbrowser.SwiftApp
import java.io.File

/**
 * 3.2.5: once a week, as Swift opens (no background job: Xiaomi's Android holds those back, and the
 * start is when Swift runs anyway), Swift tidies its own temporary files and looks at how much room it
 * takes. Old update files, private exports and old logs already go at every start (Updates, ExportUi,
 * L); here go the temporary files in its cache unchanged for a week, and the news kept for offline when
 * the news is off. If Swift's data grew by over 200 MB in the week (not counting the app itself and
 * the user's own downloads), it says so once. Never touched: downloads, bookmarks, history, sites' data.
 */
object SelfCheck {
    /**
     * Blocking: the check, when due. Returns how much Swift grew, still to be said (from this check
     * or one whose message didn't show), or 0.
     */
    fun runIfDue(ctx: Context): Long {
        val prefs = SwiftApp.prefs
        val now = System.currentTimeMillis()
        if (!SelfCheckRules.due(now, prefs.selfCheckAt)) return prefs.selfCheckGrew
        prefs.selfCheckAt = now
        try {
            val freed = deleteOldTemp(ctx, now)
            val newsGone = !prefs.newsEnabled && com.swiftbrowser.news.News.deleteKept(ctx)
            val usage = Storage.measure(ctx)
            // 3.4.0: nor the pages the user saved to read offline.
            val saved = com.swiftbrowser.offline.SavedPages.all().sumOf { it.size }
            val data = (usage.total - usage.app - usage.kept - saved).coerceAtLeast(0L)
            val grew = SelfCheckRules.growth(prefs.selfCheckBytes, data)
            prefs.selfCheckBytes = data
            if (grew > 0L) prefs.selfCheckGrew = grew
            L.d(
                "Weekly check: Swift's data ${data / MB} MB, ${if (grew > 0L) "${grew / MB} MB more than a week ago" else "no big growth"}; " +
                    "old temporary files deleted ${freed / 1024} KB${if (newsGone) "; news kept for offline deleted (news is off)" else ""}",
            )
        } catch (e: Exception) {
            L.w("Weekly check failed", e)
        }
        return prefs.selfCheckGrew
    }

    /** The growth was said: not again until a check finds it again. */
    fun said() {
        SwiftApp.prefs.selfCheckGrew = 0L
    }

    /** What Swift says about it. */
    fun message(grew: Long): String =
        "Swift is using ${UrlUtils.formatBytes(grew)} more space than a week ago — see Settings → Storage & data"

    /** Files in Swift's cache, loose ones and those in its own temporary folders, unchanged for a week. Returns the bytes freed. */
    private fun deleteOldTemp(ctx: Context, now: Long): Long {
        val cache = ctx.cacheDir
        val loose = cache.listFiles()?.filter { it.isFile }.orEmpty()
        val own = SelfCheckRules.TEMP_FOLDERS.flatMap { name -> File(cache, name).walkTopDown().filter { it.isFile }.toList() }
        val files = (loose + own).associateBy { it.path }
        var freed = 0L
        for (path in SelfCheckRules.oldTemp(files.values.map { it.path to it.lastModified() }, now)) {
            val f = files[path] ?: continue
            val n = f.length()
            if (f.delete()) freed += n
        }
        return freed
    }

    private const val MB = 1024L * 1024
}
