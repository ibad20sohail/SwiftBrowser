package com.swiftbrowser.ui

import android.app.Activity
import android.net.Uri
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.ChromeImport
import com.swiftbrowser.core.L
import com.swiftbrowser.core.Profiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 3.0.11: "Bring in from Chrome" (Settings → Storage & data → Backup, the Bookmarks screen's Import,
 * and a Takeout .zip downloaded in Swift): Chrome's bookmarks and history from Google Takeout
 * (ChromeImport). 3.2.5: not its passwords: Google Password Manager has Chrome's already and fills
 * them in Swift through Android's autofill.
 */
object ChromeImportUi {
    /** Takeout with only Chrome chosen. */
    const val TAKEOUT_URL = "https://takeout.google.com/settings/takeout/custom/chrome"

    /** The steps, from Settings: [open] a page in a tab, [chooseZip] the file. */
    fun sheet(a: Activity, open: (String) -> Unit, chooseZip: () -> Unit) {
        val col = Sheets.column(a)
        lateinit var dialog: BottomSheetDialog
        col.addView(Sheets.header(a, "Bring in from Chrome", "Chrome's own sync is closed to other browsers, so its data comes in through files Google makes for you."))
        col.addView(Sheets.label(a, "Bookmarks and history"))
        col.addView(Sheets.note(a, "Google Takeout makes a .zip of your Chrome data (Chrome is already chosen; keep the .zip type). It can take a few minutes, and Google emails you when it's ready. Download it in Swift and tap Bring into Swift, or choose it here."))
        col.addView(Sheets.row(a, R.drawable.ic_open_new, "Open Google Takeout") {
            dialog.dismiss()
            open(TAKEOUT_URL)
        })
        col.addView(Sheets.row(a, R.drawable.ic_folder, "Choose the .zip") {
            dialog.dismiss()
            chooseZip()
        })
        col.addView(Sheets.label(a, "Passwords"))
        col.addView(Sheets.note(a, "Swift fills in passwords from Google Password Manager, so Chrome's go there, not into Swift. Chrome signed in to your Google account has them there already; otherwise export them in Chrome and bring the file in on Google's page (Import passwords)."))
        col.addView(Sheets.row(a, R.drawable.ic_open_new, "Open Google Password Manager") {
            dialog.dismiss()
            open(com.swiftbrowser.core.GooglePasswords.IMPORT_PAGE)
        })
        dialog = Sheets.sheet(a, col)
        dialog.showImmersive()
    }

    /** A Takeout .zip into the profile in use; the result says how much came, with Undo. */
    fun takeout(a: AppCompatActivity, uri: Uri, then: (() -> Unit)? = null) {
        val pid = Profiles.currentId
        val wait = Messages.sticky(a, "Bringing in Chrome's bookmarks and history…")
        a.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val t = ChromeImport.readTakeout(a, uri) ?: return@withContext null
                    if (!t.chrome) return@withContext t to null
                    t to ChromeImport.add(SwiftApp.db, pid, t)
                } catch (e: Exception) {
                    L.w("Chrome import: couldn't read the .zip", e)
                    null
                }
            }
            wait?.dismiss()
            if (a.isFinishing) return@launch
            val (t, added) = result ?: run {
                Messages.show(a, "Couldn't read that file. Choose the .zip Google Takeout made.", long = true)
                return@launch
            }
            if (added == null) {
                Messages.show(a, "This .zip has no Chrome data. In Google Takeout, choose Chrome.", long = true)
                return@launch
            }
            L.d("Chrome import: ${added.bookmarks.size} of ${t.marks.size} bookmarks and ${added.pages.size} of ${t.pages.size} pages added")
            val text = addedText(added)
            if (added.bookmarks.isEmpty() && added.pages.isEmpty()) {
                Messages.show(a, text, long = true, onDismiss = then)
            } else {
                Messages.show(a, text, "Undo", long = true, onDismiss = then) {
                    a.lifecycleScope.launch {
                        withContext(Dispatchers.IO) { ChromeImport.undo(SwiftApp.db, pid, added) }
                        Messages.show(a, "Taken out again")
                    }
                }
            }
        }
    }

    /** "Added 312 bookmarks and 4,120 history pages" (and what was already there). */
    fun addedText(added: ChromeImport.Added): String {
        val parts = listOfNotNull(
            added.bookmarks.size.takeIf { it > 0 }?.let { n -> if (n == 1) "1 bookmark" else "${"%,d".format(n)} bookmarks" },
            added.pages.size.takeIf { it > 0 }?.let { n -> if (n == 1) "1 history page" else "${"%,d".format(n)} history pages" },
        )
        val already = if (added.merged > 0) " (${"%,d".format(added.merged)} pages were already here)" else ""
        return if (parts.isEmpty()) "Nothing new: it was all in Swift already" else "Added ${parts.joinToString(" and ")}$already"
    }
}
