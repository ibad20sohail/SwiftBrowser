package com.swiftbrowser.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.swiftbrowser.download.Downloads
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 3.0.11: a file Swift wrote for the user to take to another browser or app (Export bookmarks,
 * Export passwords): where it went, as a backup's message says it, with Share.
 *
 * Swift for Android 10: a passwords file isn't put in the download folder, where other apps can
 * read it: it stays in Swift's own storage ([savePrivately]) for an hour, to share from there or to
 * give to Google's page that brings passwords in (Prompts offers it there).
 */
object ExportUi {
    /** How long a private export is kept. */
    private const val KEEP_MS = 60 * 60 * 1000L

    private fun dir(ctx: Context) = File(ctx.cacheDir, "exports")

    /** Blocking: [text] as "[name] <date>.[ext]" in Swift's own storage; earlier ones go. */
    fun savePrivately(ctx: Context, name: String, ext: String, text: String): File {
        clean(ctx, 0L)
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
        return File(dir(ctx).apply { mkdirs() }, "$name $day.$ext").apply { writeText(text) }
    }

    /** Private exports older than [maxAgeMs] go (at every start, and before a new one). */
    fun clean(ctx: Context, maxAgeMs: Long = KEEP_MS) {
        val now = System.currentTimeMillis()
        dir(ctx).listFiles()?.forEach { if (now - it.lastModified() >= maxAgeMs) it.delete() }
    }

    /** The passwords file exported in the last hour, if there is one (for Google's page, Prompts). */
    fun recentPasswords(ctx: Context): File? =
        dir(ctx).listFiles()?.filter { it.name.startsWith(PASSWORDS) && System.currentTimeMillis() - it.lastModified() < KEEP_MS }?.maxByOrNull { it.lastModified() }

    const val PASSWORDS = "Swift passwords"

    fun saved(a: Activity, file: File, mime: String) {
        if (a.isFinishing) return
        Messages.show(a, "Saved to ${Downloads.describe(file.parentFile ?: file)} › ${file.name}", "Share", long = true) { share(a, file, mime) }
    }

    /** A private export is ready: Share takes it where it should go. */
    fun ready(a: Activity, file: File, mime: String) {
        if (a.isFinishing) return
        Messages.show(a, "Ready: share it to where it should go. Only Swift has it, for an hour", "Share", long = true) { share(a, file, mime) }
    }

    /** A content address of [file] for another app (or a page's file prompt). */
    fun uri(ctx: Context, file: File): android.net.Uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)

    private fun share(a: Activity, file: File, mime: String) {
        try {
            val uri = uri(a, file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, file.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            a.startActivity(Intent.createChooser(send, "Share"))
        } catch (e: Exception) {
            com.swiftbrowser.core.L.w("An exported file couldn't be shared (${e.javaClass.simpleName})")
            Messages.show(a, "The file couldn't be shared")
        }
    }
}
