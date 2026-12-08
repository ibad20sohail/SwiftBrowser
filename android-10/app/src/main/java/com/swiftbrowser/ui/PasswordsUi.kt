package com.swiftbrowser.ui

import android.app.Activity
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.L
import com.swiftbrowser.core.Passwords
import com.swiftbrowser.core.PasswordsCsv

/**
 * 3.2.5: the passwords an older Swift saved, on their way to Google Password Manager (Settings →
 * Privacy & security → Move my passwords to Google). Swift no longer saves, fills or lists its own;
 * these are never deleted without the user's yes: first they are moved ([toGoogle]), then Settings
 * offers to delete them here ([deleteAll]).
 */
object PasswordsUi {
    private val io = com.swiftbrowser.core.Background.single("passwords")

    private fun later(a: Activity, work: () -> Unit) = a.window.decorView.post(work)

    /**
     * 3.0.11: this profile's passwords as a file in Google Password Manager's columns (PasswordsCsv),
     * after the screen lock ([check]) and a question that says plainly the file isn't locked. In
     * Swift's own storage for an hour (ExportUi), not the download folder other apps can read; Google's
     * page ([open]) is offered it (Prompts). [changed] runs once the file is made (Settings then offers
     * to delete them from Swift).
     */
    fun toGoogle(a: Activity, check: (() -> Unit) -> Unit, open: () -> Unit, changed: () -> Unit) {
        check {
            Dialogs.confirm(
                a, "Move your passwords to Google?",
                "Swift makes a file of them that only Swift keeps, for an hour, and Google's page brings it in. " +
                    "The file isn't locked: anyone who gets it can read all your passwords.",
                "Continue", danger = true,
            ) {
                val profile = com.swiftbrowser.core.Profiles.currentId
                io.execute {
                    var unreadable = 0
                    val file = try {
                        val (logins, bad) = Passwords.read(profile)
                        unreadable = bad
                        if (logins.isEmpty()) null
                        else ExportUi.savePrivately(a, ExportUi.PASSWORDS, "csv", PasswordsCsv.write(logins.map { PasswordsCsv.Row(it.origin, it.username, it.password) }))
                    } catch (e: Exception) {
                        L.w("Passwords couldn't be exported (${e.javaClass.simpleName})")
                        null
                    }
                    later(a) {
                        if (a.isFinishing) return@later
                        when {
                            file != null -> {
                                SwiftApp.prefs.passwordsMoved = SwiftApp.prefs.passwordsMoved + profile.toString()
                                changed()
                                Messages.show(a, "Ready. On Google's page choose Import passwords, then Select file: Swift offers the file.", "Open Google", long = true) { open() }
                            }
                            // 3.0: locked with a key Android's secure storage lost: they can't be moved, only deleted.
                            unreadable > 0 -> unreadableDialog(a, profile, unreadable, changed)
                            else -> Messages.show(a, "Swift couldn't export your passwords just now. Try again in a moment.", long = true)
                        }
                    }
                }
            }
        }
    }

    /** 3.2.5: after a move, every password saved in Swift for this profile goes (Google keeps them now). */
    fun deleteAll(a: Activity, changed: () -> Unit) {
        val profile = com.swiftbrowser.core.Profiles.currentId
        Dialogs.confirm(
            a, "Delete Swift's saved passwords?",
            "Check first that they are in Google Password Manager. The passwords saved in Swift are deleted from this phone, and this can't be undone.",
            "Delete", danger = true,
        ) { delete(a, profile, changed) }
    }

    private fun delete(a: Activity, profile: Long, changed: () -> Unit) {
        io.execute {
            try {
                Passwords.deleteAll(profile)
            } catch (e: Exception) {
                L.w("Swift's saved passwords couldn't be deleted (${e.javaClass.simpleName})")
            }
            later(a) {
                SwiftApp.prefs.passwordsMoved = SwiftApp.prefs.passwordsMoved - profile.toString()
                changed()
                Messages.show(a, "Swift's saved passwords are deleted")
            }
        }
    }

    /**
     * 3.0: sign-ins locked with a key Android's secure storage lost (it can happen after an update
     * of Android or a change of screen lock): they can't be opened again, only deleted.
     */
    private fun unreadableDialog(a: Activity, profile: Long, n: Int, changed: () -> Unit) {
        val d = com.google.android.material.dialog.MaterialAlertDialogBuilder(a)
            .setTitle(if (n == 1) "This password can't be read any more" else "These passwords can't be read any more")
            .setMessage("Android's secure storage lost the key they were locked with, so Swift can't open or move them. Delete them from Swift.")
            .setPositiveButton(if (n == 1) "Delete it" else "Delete them") { _, _ -> delete(a, profile, changed) }
            .setNegativeButton("Not now", null)
            .showImmersive()
        Dialogs.markDanger(d)
    }
}
