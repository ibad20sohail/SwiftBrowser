package com.swiftbrowser.core

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import com.swiftbrowser.BuildConfig
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.adblock.AdBlock
import com.swiftbrowser.tabs.TabManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the app knows about how its runs end, for a problem report the user can send:
 *  - crashes of the engine (recorded by [com.swiftbrowser.engine.CrashReportService] in a process
 *    of its own, so they are caught even when the app's main process goes down),
 *  - Android closing the app while it was on screen, which on a 2 GB phone almost always means
 *    it ran out of memory (Android 7 doesn't say why an app was closed),
 *  - the app's log of the previous run.
 */
object Diagnostics {
    private const val STATE = "run_state.txt"
    private const val LOG = "run_log.txt"
    private const val PREVIOUS_LOG = "previous_run_log.txt"
    private const val CRASHES = "engine_crashes.txt"
    private const val MAX_CRASH_LINES = 30
    private const val MB = 1024L * 1024L

    /** How the previous run ended, if it ended badly; shown once on the next start. */
    enum class Problem {
        /** For lack of memory, as far as is known. */
        CLOSED_BY_ANDROID,

        /** 3.2.8: Swift was frozen, and closed for it. */
        NOT_RESPONDING,

        /** 3.2.8: closed for another reason Android gave (it is in the log). */
        CLOSED,
        ENGINE_CRASH,
    }

    var problem: Problem? = null
        private set
    var problemDetail: String? = null
        private set

    private lateinit var app: Context
    private val io = Background.single("diagnostics")
    private var runStart = 0L

    /** 3.0.8: when the previous run began (0: not known), for reading only its lines of Android's log. */
    var previousRunStart = 0L
        private set

    /** 3.0.8: when this run began (Swift's start). */
    val thisRunStart: Long get() = runStart
    private val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    /**
     * How Swift's last run ended, by what Android 11 and newer say of it; null: on purpose, nothing
     * to tell (3.2.6: Force stop in the phone's settings, or by a PC over USB). 3.2.8: not always
     * memory: a freeze and other reasons are told as such.
     */
    private fun endedBy(ctx: Context, since: Long): Problem? {
        if (android.os.Build.VERSION.SDK_INT < 30) return Problem.CLOSED_BY_ANDROID
        return try {
            val am = ctx.getSystemService(android.app.ActivityManager::class.java) ?: return Problem.CLOSED_BY_ANDROID
            val info = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 10)
                .firstOrNull { it.processName == ctx.packageName && it.timestamp >= since } ?: return Problem.CLOSED_BY_ANDROID
            L.w("Android says the last run ended for reason ${info.reason} (status ${info.status})")
            problemFor(info.reason, info.status)
        } catch (_: Exception) {
            Problem.CLOSED_BY_ANDROID
        }
    }

    /** 3.2.8: what an ApplicationExitInfo [reason] (and [status]: the signal, for a killed process) means; null: nothing to tell. */
    fun problemFor(reason: Int, status: Int): Problem? = when (reason) {
        // Force stop, the phone's user switched or stopped, a permission taken away, Swift turned off or updated.
        10, 11, 8, 15, 16 -> null
        // ANR
        6 -> Problem.NOT_RESPONDING
        // LOW_MEMORY; SIGNALED with 9 (SIGKILL) is how many phones close an app for memory; UNKNOWN.
        3, 0 -> Problem.CLOSED_BY_ANDROID
        2 -> if (status == 9) Problem.CLOSED_BY_ANDROID else Problem.CLOSED
        else -> Problem.CLOSED
    }

    /** Main process only, early in Application.onCreate. */
    fun onAppStart(ctx: Context) {
        app = ctx.applicationContext
        runStart = System.currentTimeMillis()
        val dir = ctx.filesDir
        try {
            val old = File(dir, STATE).takeIf { it.exists() }?.readLines().orEmpty()
            val oldStart = old.getOrNull(0)?.toLongOrNull() ?: 0L
            previousRunStart = oldStart
            val wasOnScreen = old.getOrNull(1) == "fg"
            // The phone was switched off (or its battery ran out), or Swift was updated or installed
            // again: Android didn't close it for lack of memory, so there is nothing to tell.
            val sameBoot = old.getOrNull(2)?.let { it == bootId() } ?: true
            val sameVersion = old.getOrNull(3)?.let { it == BuildConfig.VERSION_CODE.toString() } ?: true
            val reinstalled = try {
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime > oldStart
            } catch (_: Exception) {
                false
            }
            if (wasOnScreen && sameBoot && sameVersion && !reinstalled && !File(dir, "last_crash.txt").exists()) {
                // The app's own crashes have their own report (Crash); this is everything else.
                val ended = endedBy(ctx, oldStart)
                val crash = engineCrashes(ctx).lastOrNull { it.time >= oldStart && it.fatal }
                if (ended != null && crash != null) {
                    problem = Problem.ENGINE_CRASH
                    problemDetail = crash.reason
                } else {
                    problem = ended
                }
            }
            // The run logs before 2.7; the day files (L) replace them.
            File(dir, LOG).delete()
            File(dir, PREVIOUS_LOG).delete()
        } catch (e: Exception) {
            L.w("Could not read the last run's state", e)
        }
        writeState(onScreen = false)
        if (problem != null) L.w("Previous run ended unexpectedly: $problem ${problemDetail.orEmpty()}")
    }

    /** What a crash's notes mean, in plain words (2.7); null when they don't say. */
    fun plainReason(reason: String?): String? {
        val r = reason?.lowercase() ?: return null
        return when {
            "out of memory" in r -> "It ran out of memory."
            listOf("libgles", "libegl", "adreno", "libgsl", "graphics").any { it in r } -> "It crashed in the phone's graphics driver."
            "ipc:" in r -> "Its page process stopped answering."
            "libxul" in r -> "It crashed inside the engine."
            "libc.so" in r || "libart" in r -> "It crashed in Android's own code."
            else -> null
        }
    }

    fun clearProblem() {
        problem = null
        problemDetail = null
    }

    /** The browser screen is (no longer) on screen. */
    fun setOnScreen(onScreen: Boolean) {
        io.execute { writeState(onScreen) }
        com.swiftbrowser.core.Health.onScreen(onScreen)
        com.swiftbrowser.tabs.TabManager.onScreen(onScreen)
        L.d(if (onScreen) "On screen" else "Out of sight")
        if (!onScreen) L.writeSoon()
    }

    /** Before the app closes itself (e.g. to restart): that isn't a problem. */
    fun markCleanExit() {
        writeState(onScreen = false)
        L.d("Swift closes itself")
        L.flushNow()
    }

    private fun writeState(onScreen: Boolean) {
        try {
            File(app.filesDir, STATE).writeText(
                "$runStart\n${if (onScreen) "fg" else "bg"}\n${bootId()}\n${BuildConfig.VERSION_CODE}\n",
            )
        } catch (_: Exception) {
        }
    }

    private var cachedBootId: String? = null

    /** Changes when the phone restarts. */
    private fun bootId(): String = cachedBootId ?: (
        try {
            File("/proc/sys/kernel/random/boot_id").readText().trim()
        } catch (_: Exception) {
            null
        } ?: ((System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()) / 600_000L).toString()
        ).also { cachedBootId = it }

    /**
     * Clearing all history (2.6): the logs, which name the sites of blocked pop-ups, start over.
     * 3.0: so do the notes of the last crash (they hold the log before it) and a report made earlier.
     */
    fun clearLogs() {
        if (!::app.isInitialized) return
        L.clear()
        Crash.clear(app)
        File(app.filesDir, REPORTS).deleteRecursively()
    }

    /** 3.0: clearing history for a time: the log lines of that time, and crash notes or a report made then. */
    fun clearLogsBetween(from: Long, to: Long) {
        if (!::app.isInitialized) return
        L.clearBetween(from, to)
        File(app.filesDir, "last_crash.txt").takeIf { it.lastModified() in from..to }?.delete()
        File(app.filesDir, REPORTS).listFiles()?.filter { it.lastModified() in from..to }?.forEach { it.delete() }
    }

    // ------------------------------------------------------------------ memory

    private fun memoryInfo(): ActivityManager.MemoryInfo {
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    }

    fun memoryText(): String {
        if (!::app.isInitialized) return "unknown"
        val mi = memoryInfo()
        return "${mi.availMem / MB} MB free of ${mi.totalMem / MB} MB" +
            " (Android starts closing apps below ${mi.threshold / MB} MB${if (mi.lowMemory) ", low now" else ""})"
    }

    /** The phone is close to the point where Android closes apps, possibly this one. */
    fun memoryLow(): Boolean {
        if (!::app.isInitialized) return false
        val mi = memoryInfo()
        return MemoryGuard.isLow(mi.availMem, mi.threshold, mi.lowMemory, PhoneSize.isSmall(mi.totalMem))
    }

    // ------------------------------------------------------------------ engine crashes

    class EngineCrash(val time: Long, val fatal: Boolean, val reason: String, val line: String, val version: String? = null)

    /** Called by the crash service, in its own process. */
    fun recordEngineCrash(ctx: Context, fatal: Boolean, process: String, reason: String) {
        try {
            val file = File(ctx.filesDir, CRASHES)
            // 3.0.11: and the version of Swift that crashed (a report couldn't tell which version each was).
            val lines = (file.takeIf { it.exists() }?.readLines().orEmpty() +
                "${System.currentTimeMillis()}\t${if (fatal) "fatal" else "page"}\t$process\t${reason.replace('\n', ' ').replace('\t', ' ')}\t${BuildConfig.VERSION_NAME}")
                .takeLast(MAX_CRASH_LINES)
            file.writeText(lines.joinToString("\n") + "\n")
        } catch (_: Exception) {
        }
    }

    fun engineCrashes(ctx: Context): List<EngineCrash> = try {
        File(ctx.filesDir, CRASHES).takeIf { it.exists() }?.readLines().orEmpty().mapNotNull { line ->
            val parts = line.split('\t')
            val t = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            EngineCrash(t, parts.getOrNull(1) == "fatal", "${parts.getOrNull(2).orEmpty()}: ${parts.getOrNull(3).orEmpty()}", line, parts.getOrNull(4))
        }
    } catch (_: Exception) {
        emptyList()
    }

    // ------------------------------------------------------------------ report

    /** The folder of the report made for sending. */
    private const val REPORTS = "reports"

    /** 3.0: the report's first and last lines, to show before it is sent, and how many lines it has. */
    class Preview(val head: List<String>, val tail: List<String>, val lines: Int)

    /**
     * Everything useful for finding a problem, line by line; the user decides where to send it.
     * 3.0: read as it goes (three days of logs can be several MB, too much to hold at once), off
     * the main thread (it ran when the row was tapped).
     */
    private fun reportLines(extra: String, each: (String) -> Unit) {
        each("Swift ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) problem report")
        each("Time: ${time.format(Date())}")
        each("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.SUPPORTED_ABIS.joinToString()}")
        each("Memory: ${memoryText()}")
        extra.lines().forEach(each)
        problem?.let { each("Last run ended: $it ${problemDetail.orEmpty()}") }
        each("")
        each("--- Engine crashes ---")
        val crashes = engineCrashes(app)
        if (crashes.isEmpty()) each("none")
        crashes.forEach { c -> each("${time.format(Date(c.time))} ${if (c.fatal) "app" else "page/graphics"} ${c.reason}${c.version?.let { " (Swift $it)" }.orEmpty()}") }
        File(app.filesDir, "last_crash.txt").takeIf { it.exists() }?.let {
            each("")
            each("--- App crash ---")
            it.readText().take(6000).lines().forEach(each)
        }
        // The last 3 days' logs (2.7), oldest first.
        L.flushNow()
        val days = L.files()
        if (days.isEmpty()) {
            each("")
            each("--- Log ---")
            L.dump().lines().forEach(each)
        }
        for (f in days) {
            each("")
            each("--- Log of ${f.name.removePrefix("swift-").removeSuffix(".txt")} ---")
            try {
                f.bufferedReader().useLines { lines -> lines.forEach(each) }
            } catch (_: Exception) {
                each("(this day's log couldn't be read)")
            }
        }
    }

    /** Blocking: the start and the end of the report as it is now, to show before sending (3.0). */
    fun preview(extra: String): Preview {
        val head = ArrayList<String>()
        val tail = ArrayDeque<String>()
        var n = 0
        reportLines(extra) { line ->
            n++
            if (head.size < PREVIEW_HEAD) {
                head += line
            } else {
                tail.addLast(line)
                if (tail.size > PREVIEW_TAIL) tail.removeFirst()
            }
        }
        return Preview(head, tail.toList(), n)
    }

    private const val PREVIEW_HEAD = 40
    private const val PREVIEW_TAIL = 120

    /**
     * A line as the report sends it. Addresses are always cut to their site (where, not what was
     * read); 3.0: without [withSites] (the default), sites' names become "a site" too.
     */
    fun clean(line: String, withSites: Boolean): String = if (withSites) LogLines.trimAddress(line) else LogLines.withoutSites(line)

    /** Blocking (3.0): writes the report to send, line by line, and gives its file. */
    fun writeReport(ctx: Context, extra: String, withSites: Boolean): File {
        val dir = File(ctx.filesDir, REPORTS).apply { mkdirs() }
        val file = File(dir, "swift-report.txt")
        file.bufferedWriter().use { out ->
            reportLines(extra) { line ->
                out.write(clean(line, withSites))
                out.write("\n")
            }
        }
        return file
    }

    /** The app's settings and tabs at the start of the report. On the main thread (it reads the tabs). */
    fun reportExtra(activity: Activity): String {
        val prefs = SwiftApp.prefs
        val tabs = TabManager.tabs
        return "Settings: tabs kept in memory ${prefs.maxLiveTabs}, graphics chip ${com.swiftbrowser.engine.GpuInfo.renderer(activity).ifBlank { "unknown" }}, " +
            "ad blocking ${AdBlock.global.label}, Lite mode ${prefs.liteLevel.label}, saving battery ${com.swiftbrowser.engine.Power.saving}, cache ${prefs.cacheLimitMb} MB, full screen ${prefs.fullScreen}, " +
            "keep playing ${prefs.keepPlaying}, text size ${(prefs.textScale * 100).toInt()}%\n" +
            siteLevelsLine() +
            "Tabs: ${tabs.size} open, ${tabs.count { it.session != null }} loaded; current site: " +
            // An incognito tab's site stays private, even in a problem report (2.6).
            (TabManager.current?.let { if (it.incognito) "(incognito)" else UrlUtils.siteName(it.url) } ?: "")
    }

    /**
     * 3.0.8: the sites with their own Lite mode level, so a problem on one site can be matched to it.
     * The saved ones only (never what incognito tabs chose); like every site name in the report, they
     * become "a site" unless the user lets sites in.
     */
    private fun siteLevelsLine(): String {
        val levels = com.swiftbrowser.core.SiteSettings.liteLevelsKept()
        if (levels.isEmpty()) return ""
        return "Sites with their own Lite level: " + levels.entries.sortedBy { it.key }.joinToString(", ") { "${it.key} ${it.value.label}" } + "\n"
    }

    /**
     * The report, for the share sheet. 3.0: first shown in a sheet with what it holds, sites' names
     * left out unless the user lets them in (ReportUi).
     */
    fun shareReport(activity: Activity) = com.swiftbrowser.ui.ReportUi.show(activity)

    /** Opens Android's share sheet with the report's [file] (for WhatsApp, Gmail, ...). */
    fun shareFile(activity: Activity, file: File) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Swift ${BuildConfig.VERSION_NAME} problem report")
            putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(activity, activity.packageName + ".files", file))
            putExtra(Intent.EXTRA_TEXT, "Swift ${BuildConfig.VERSION_NAME} problem report (attached)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            activity.startActivity(Intent.createChooser(intent, "Send problem report"))
        } catch (_: Exception) {
        }
    }
}
