package com.swiftbrowser.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.Favicons
import com.swiftbrowser.core.SiteSettings
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.download.Downloads
import com.swiftbrowser.engine.Engine
import com.swiftbrowser.media.Helper
import com.swiftbrowser.tabs.Tab
import com.swiftbrowser.tabs.TabManager
import java.io.File

/** Things the menu does with the current page. */
object PageActions {

    // ------------------------------------------------------------------ reader view

    /** Shows the page as a clean article, or goes back to the page from reader view. */
    fun reader(a: MainActivity, tab: Tab) {
        if (Helper.isReaderUrl(tab.url)) {
            if (tab.canGoBack) TabManager.goBack(tab)
            return
        }
        if (!UrlUtils.isHttp(tab.url) || tab.session == null || !Helper.startReader(tab)) {
            a.snack("Reader view isn't available on this page")
            return
        }
        tab.autoReaderDone.add(tab.url.substringBefore('#'))
        // The second time on a site: offer to always open its articles in reader view (2.3); not
        // from incognito tabs, which leave nothing behind (2.6).
        if (tab.incognito) return
        val site = UrlUtils.site(tab.url) ?: return
        if (SiteSettings.autoReader(site) || site in readerOffered) return
        val times = (readerUses[site] ?: 0) + 1
        readerUses[site] = times
        if (times >= 2) {
            readerOffered += site
            a.snack("Always open articles on $site in reader view?", "Always") {
                SiteSettings.setAutoReader(site, true)
                a.snack("Articles on $site open in reader view. Change it in the site's settings.")
            }
        }
    }

    /** Reader view opened by hand on each site this time, and the sites already offered "Always". */
    private val readerUses = HashMap<String, Int>()
    private val readerOffered = HashSet<String>()

    /**
     * 3.2.1: the menu's "Listen to this page", as Chrome has it: the page's article opens in reader
     * view and is read aloud at once (reader view's own Listen, without the tap); in reader view
     * already, reading starts there.
     */
    fun listen(a: MainActivity, tab: Tab) {
        val reader = Helper.isReaderUrl(tab.url)
        if ((!reader && !UrlUtils.isHttp(tab.url)) || tab.session == null || !Helper.listen(tab)) {
            a.snack("This page can't be read aloud")
            return
        }
        // As when reader view is opened by hand: Back to the page stays on the page.
        if (!reader) tab.autoReaderDone.add(tab.url.substringBefore('#'))
    }

    // ------------------------------------------------------------------ how sites look

    /**
     * 3.0.7: Lite mode's level for all sites (it took over Lite mode's switch and "Show sites as
     * designed"). True when the change crosses Off: frosted glass and "less motion" then change at
     * the engine's next start.
     */
    fun setLiteLevel(level: com.swiftbrowser.core.LiteLevel): Boolean {
        val prefs = SwiftApp.prefs
        val before = prefs.liteLevel
        if (before == level) return false
        prefs.liteLevel = level
        Engine.applyLiteLevel()
        return (before == com.swiftbrowser.core.LiteLevel.OFF) != (level == com.swiftbrowser.core.LiteLevel.OFF)
    }

    // ------------------------------------------------------------------ save for offline

    /**
     * 3.4.0: "Save offline": the page itself, with its pictures, in Swift's list of saved pages (it was
     * a PDF: that is [savePdf]). An incognito tab's page is only ever saved as a PDF: the list would
     * remember it.
     */
    fun savePage(a: MainActivity, tab: Tab) {
        if (tab.incognito) return savePdf(a, tab)
        if (tab.session == null || !UrlUtils.isHttp(tab.url)) {
            a.snack("This page can't be saved")
            return
        }
        // A page the helper isn't in (a PDF on a site) is saved as before.
        val page = com.swiftbrowser.media.Helper.topFrame(tab) ?: return savePdf(a, tab)
        if (com.swiftbrowser.offline.PageSaver.saving(page)) {
            a.snack("This page is being saved")
            return
        }
        a.snack("Saving page…")
        com.swiftbrowser.offline.PageSaver.save(page, tab.profileId, ahead = false, asked = null) { saved, problem ->
            if (a.isFinishing || a.isDestroyed) return@save
            when {
                saved != null -> a.snack(
                    if (saved.missing * 3 > saved.pictures) "Saved for offline reading, but some pictures couldn't be loaded" else "Saved for offline reading",
                    "Open",
                ) { com.swiftbrowser.tabs.TabManager.newTab(com.swiftbrowser.offline.SavedPages.fileUrl(saved.page), incognito = false) }
                problem == com.swiftbrowser.offline.PageSaver.Problem.SPACE -> a.snack("There isn't enough space on your phone to save this page")
                else -> a.snack("Couldn't save this page")
            }
        }
    }

    /** Saves the page as a PDF in Downloads. */
    fun savePdf(a: MainActivity, tab: Tab) {
        val session = tab.session
        if (session == null || !UrlUtils.isHttp(tab.url)) {
            a.snack("This page can't be saved")
            return
        }
        a.withStorage {
            a.snack("Saving page…")
            val name = UrlUtils.sanitizeFileName(tab.title.ifBlank { UrlUtils.host(tab.url) ?: "page" }).take(80) + ".pdf"
            session.saveAsPdf().accept({ stream ->
                if (stream == null) {
                    a.snack("Couldn't save this page")
                    return@accept
                }
                // 3.0: from an incognito tab, an incognito download, opened in an incognito tab.
                Downloads.saveFile(tab.profileId, name, "application/pdf", tab.url, write = { file ->
                    stream.use { input -> file.outputStream().use { input.copyTo(it) } }
                }, incognito = tab.incognito) { item ->
                    when {
                        item == null -> a.snack("Couldn't save this page")
                        tab.incognito -> a.snack("Saved as a PDF in Downloads", "Open") {
                            com.swiftbrowser.tabs.TabManager.newTab(android.net.Uri.fromFile(File(item.filePath)).toString(), incognito = true)
                        }
                        else -> a.snack("Saved as a PDF in Downloads", "Open") { a.openFileInTab(item.filePath) }
                    }
                }
            }, { _ -> a.snack("Couldn't save this page") })
        }
    }

    /** Pages saved as PDF open in Swift itself (the engine has a PDF viewer). */
    fun isSavedPage(d: Downloads.Item): Boolean =
        d.fileName.endsWith(".pdf", ignoreCase = true) && File(d.filePath).exists()

    // ------------------------------------------------------------------ QR code (2.6)

    /** The page's address as a QR code: another phone's camera opens it, or it's shared as a picture. */
    fun showQr(a: MainActivity, tab: Tab) = showQr(a, tab.url, tab.title)

    /** 3.2.4: any address with its page's [title] (the share sheet's QR code, ShareSheet). */
    fun showQr(a: MainActivity, url: String, title: String) {
        if (!UrlUtils.isHttp(url)) {
            a.snack("Open a page to show its QR code")
            return
        }
        val size = Ui.dp(a, 232)
        val code = try {
            com.journeyapps.barcodescanner.BarcodeEncoder().encodeBitmap(
                url, com.google.zxing.BarcodeFormat.QR_CODE, size, size,
                mapOf(com.google.zxing.EncodeHintType.MARGIN to 1, com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8"),
            )
        } catch (e: Exception) {
            a.snack("This address is too long for a QR code")
            return
        }
        val col = android.widget.LinearLayout(a).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(a, 24), Ui.dp(a, 20), Ui.dp(a, 24), Ui.dp(a, 4))
            // Black on white in dark mode too: cameras read it best that way.
            addView(android.widget.ImageView(a).apply {
                setImageBitmap(code)
                background = Ui.shape(a, android.graphics.Color.WHITE, Ui.R_MEDIUM)
                // 3.0: the dialog's recolouring leaves it white (it took your light background's colour).
                setTag(com.swiftbrowser.R.id.palette_keep, true)
                setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12))
                contentDescription = "QR code of $url"
            })
            addView(Ui.text(a, Ui.Type.SUBTITLE, title.ifBlank { UrlUtils.siteName(url) }, lines = 2).apply {
                gravity = android.view.Gravity.CENTER
                setPadding(0, Ui.dp(a, 14), 0, 0)
            })
            addView(Ui.text(a, Ui.Type.CAPTION, UrlUtils.display(url), lines = 2).apply {
                gravity = android.view.Gravity.CENTER
                setPadding(0, Ui.dp(a, 2), 0, 0)
            })
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(a)
            .setView(col)
            .setPositiveButton("Share picture") { _, _ -> shareQr(a, title, url, size) }
            .setNegativeButton("Close", null)
            .showImmersive()
    }

    private fun shareQr(a: MainActivity, title: String, url: String, size: Int) {
        try {
            val code = com.journeyapps.barcodescanner.BarcodeEncoder().encodeBitmap(
                url, com.google.zxing.BarcodeFormat.QR_CODE, size, size, mapOf(com.google.zxing.EncodeHintType.MARGIN to 2),
            )
            val dir = File(a.cacheDir, "docs/share").apply { mkdirs() }
            val file = File(dir, "QR code.png")
            file.outputStream().use { code.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = androidx.core.content.FileProvider.getUriForFile(a, a.packageName + ".files", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, url)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            a.startActivity(Intent.createChooser(send, "Share"))
        } catch (e: Exception) {
            a.snack("The picture couldn't be shared")
        }
    }

    // ------------------------------------------------------------------ home screen shortcut

    fun addToHomeScreen(a: MainActivity, tab: Tab) {
        val url = tab.url
        if (!UrlUtils.isHttp(url)) {
            a.snack("This page can't be added to the home screen")
            return
        }
        val label = tab.title.ifBlank { UrlUtils.host(url)?.removePrefix("www.") ?: "Site" }.take(24)
        Favicons.load(url) { icon ->
            val info = ShortcutInfoCompat.Builder(a, "site-" + url.hashCode())
                .setShortLabel(label)
                .setIcon(IconCompat.createWithBitmap(shortcutIcon(a, icon, label, url)))
                .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url), a, MainActivity::class.java))
                .build()
            val ok = ShortcutManagerCompat.isRequestPinShortcutSupported(a) &&
                ShortcutManagerCompat.requestPinShortcut(a, info, null)
            a.snack(if (ok) "Added to the home screen" else "Your phone's home screen doesn't accept shortcuts")
        }
    }

    /** A round icon: the site's own icon on white, or its first letter on a colour. */
    private fun shortcutIcon(a: MainActivity, favicon: Bitmap?, label: String, url: String): Bitmap {
        val size = (48 * a.resources.displayMetrics.density * 1.5f).toInt().coerceAtLeast(96)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val r = size / 2f
        if (favicon != null) {
            paint.color = 0xFFFFFFFF.toInt()
            c.drawCircle(r, r, r, paint)
            val inner = size * 0.58f
            val left = (size - inner) / 2f
            c.drawBitmap(favicon, Rect(0, 0, favicon.width, favicon.height), RectF(left, left, left + inner, left + inner), paint)
        } else {
            // The same colour as the site's shortcut on the home page.
            paint.color = Ui.siteColor(com.swiftbrowser.core.TopSites.key(UrlUtils.host(url) ?: url))
            c.drawCircle(r, r, r, paint)
            paint.color = 0xFFFFFFFF.toInt()
            paint.textSize = size * 0.46f
            paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            paint.textAlign = Paint.Align.CENTER
            val letter = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "S"
            c.drawText(letter, r, r - (paint.descent() + paint.ascent()) / 2f, paint)
        }
        return bmp
    }
}
