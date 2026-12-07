package com.swiftbrowser.ui

import android.app.Dialog
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.adblock.AdBlock
import com.swiftbrowser.adblock.AdLevel
import com.swiftbrowser.core.GooglePasswords
import com.swiftbrowser.core.UrlUtils
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AlertPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AuthPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BasePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BeforeUnloadPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ButtonPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ChoicePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ColorPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.DateTimePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.FilePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PopupPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse
import org.mozilla.geckoview.GeckoSession.PromptDelegate.RepostConfirmPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.SharePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.TextPrompt

/**
 * 3.2.1: what a page in the small window over another app (CustomTabActivity) asks. Swift's own
 * dialogs (Prompts) belong to the browser: they show on its screen, wait for their tab to be the
 * open one and go by that tab's site. This window answers the plain ones itself, in the same look
 * and words: a message, a question, a line of text, a list to choose from, a file to send, leaving
 * a page with changes, sending a form again, sharing, and which saved sign-in to fill in. For a
 * date, a colour or a site's own sign-in box it says to open the page in Swift. What Swift offers
 * to keep (a new password, an address) it only offers in a tab.
 */
class CustomTabPrompts(private val a: CustomTabActivity) : PromptDelegate {
    private val handler = Handler(Looper.getMainLooper())

    /** The dialogs on show, to take away with the window. */
    private val open = ArrayList<Dialog>()

    /** The window is closing (or being made again): its dialogs go, and their pages get a "no". */
    fun closeAll() {
        for (d in ArrayList(open)) d.dismiss()
    }

    /** In the app's colours, like Swift's own dialogs. */
    private fun builder(title: String?) =
        MaterialAlertDialogBuilder(a).setBackground(Palette.dialogBackground(a)).apply { if (!title.isNullOrBlank()) setTitle(title) }

    /** Shows the dialog [build] makes for [prompt]; taking it away any other way answers as Cancel. */
    private fun <T : BasePrompt> show(
        prompt: T,
        onClosed: (() -> Unit)? = null,
        build: (GeckoResult<PromptResponse>) -> Dialog?,
    ): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        val dialog = if (a.isFinishing || a.isDestroyed) null else build(result)
        if (dialog == null) {
            result.complete(prompt.dismiss())
            return result
        }
        prompt.setDelegate(object : PromptDelegate.PromptInstanceDelegate {
            override fun onPromptDismiss(prompt: BasePrompt) {
                dialog.dismiss()
            }
        })
        open += dialog
        dialog.setOnDismissListener {
            open -= dialog
            if (!prompt.isComplete) result.complete(prompt.dismiss())
            onClosed?.invoke()
        }
        dialog.showImmersive()
        return result
    }

    // ------------------------------------------------------------------ messages, questions, text

    /**
     * A page's dialogs one after another (DialogLoop, as in a tab): scam pages loop them so the page
     * can't be left. From the third in a short time the dialog offers "Block dialogs from this page";
     * they stay blocked until the page is reloaded, gone back from or left for another site.
     */
    private var runOf: String? = null
    private var inARow = 0
    private var lastClosedAt = -1L
    private var blocked = false

    private fun <T : BasePrompt> pageDialog(
        prompt: T,
        build: (GeckoResult<PromptResponse>, (() -> Unit)?) -> AlertDialog,
    ): GeckoResult<PromptResponse> {
        val run = "${UrlUtils.site(a.pageUrl)} ${a.userNavAt}"
        if (run != runOf) {
            runOf = run
            inARow = 0
            lastClosedAt = -1L
            blocked = false
        }
        if (blocked) {
            // Answered after a moment: a page asking in an endless loop then turns slowly, not the phone.
            val result = GeckoResult<PromptResponse>()
            handler.postDelayed({ result.complete(prompt.dismiss()) }, 500)
            return result
        }
        inARow = DialogLoop.inARow(inARow, lastClosedAt, SystemClock.elapsedRealtime())
        val offer = DialogLoop.offers(inARow)
        return show(prompt, onClosed = { lastClosedAt = SystemClock.elapsedRealtime() }) { result ->
            build(result, if (offer) ({ block() }) else null)
        }
    }

    private fun block() {
        if (blocked) return
        blocked = true
        a.say("This page can't show more dialogs. Reload it to allow them again.", long = true)
    }

    /** "Block dialogs from this page" as the dialog's third button. */
    private fun MaterialAlertDialogBuilder.blockButton(block: (() -> Unit)?, answer: () -> Unit): MaterialAlertDialogBuilder {
        if (block != null) setNeutralButton("Block dialogs from this page") { _, _ ->
            block()
            answer()
        }
        return this
    }

    /** "example.com says": which site's page is asking. */
    private fun says(title: String?): String? {
        if (!title.isNullOrBlank()) return title
        val site = UrlUtils.siteName(a.pageUrl)
        return if (site.isBlank()) null else "$site says"
    }

    override fun onAlertPrompt(session: GeckoSession, prompt: AlertPrompt): GeckoResult<PromptResponse> =
        pageDialog(prompt) { result, block ->
            builder(says(prompt.title))
                .setMessage(prompt.message ?: "")
                .setPositiveButton(android.R.string.ok) { _, _ -> result.complete(prompt.dismiss()) }
                .blockButton(block) { result.complete(prompt.dismiss()) }
                .create()
        }

    override fun onButtonPrompt(session: GeckoSession, prompt: ButtonPrompt): GeckoResult<PromptResponse> =
        pageDialog(prompt) { result, block ->
            builder(says(prompt.title))
                .setMessage(prompt.message ?: "")
                .setPositiveButton(android.R.string.ok) { _, _ -> result.complete(prompt.confirm(ButtonPrompt.Type.POSITIVE)) }
                .setNegativeButton(android.R.string.cancel) { _, _ -> result.complete(prompt.confirm(ButtonPrompt.Type.NEGATIVE)) }
                .blockButton(block) { result.complete(prompt.confirm(ButtonPrompt.Type.NEGATIVE)) }
                .create()
        }

    override fun onTextPrompt(session: GeckoSession, prompt: TextPrompt): GeckoResult<PromptResponse> =
        pageDialog(prompt) { result, block ->
            val input = EditText(a).apply {
                setText(prompt.defaultValue ?: "")
                setSingleLine()
                selectAll()
                Ui.field(this)
            }
            builder(says(prompt.title))
                .setMessage(prompt.message)
                .setView(padded(input))
                .setPositiveButton(android.R.string.ok) { _, _ -> result.complete(prompt.confirm(input.text.toString())) }
                .setNegativeButton(android.R.string.cancel, null)
                .blockButton(block) { result.complete(prompt.dismiss()) }
                .create()
        }

    /** Starts where the dialog's title does. */
    private fun padded(v: View): View {
        val pad = Ui.dp(a, 24)
        return LinearLayout(a).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }

    override fun onBeforeUnloadPrompt(session: GeckoSession, prompt: BeforeUnloadPrompt): GeckoResult<PromptResponse> {
        // A page whose dialogs were blocked can't hold you back from leaving it either.
        if (blocked) return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
        return show(prompt) { result ->
            builder("Leave this page?")
                .setMessage("Changes you made may not be saved.")
                .setPositiveButton("Leave") { _, _ -> result.complete(prompt.confirm(AllowOrDeny.ALLOW)) }
                .setNegativeButton("Stay") { _, _ -> result.complete(prompt.confirm(AllowOrDeny.DENY)) }
                .create()
        }
    }

    override fun onRepostConfirmPrompt(session: GeckoSession, prompt: RepostConfirmPrompt): GeckoResult<PromptResponse> =
        show(prompt) { result ->
            builder("Resend data?")
                .setMessage("Showing this page again sends what you entered in its form again (for example an order or a payment).")
                .setPositiveButton("Resend") { _, _ -> result.complete(prompt.confirm(AllowOrDeny.ALLOW)) }
                .setNegativeButton(android.R.string.cancel) { _, _ -> result.complete(prompt.confirm(AllowOrDeny.DENY)) }
                .create()
        }

    // ------------------------------------------------------------------ lists

    /** A row of a list: a choice, or (without one) the name of a group of them. */
    private class Row(val choice: ChoicePrompt.Choice?, val label: String, val enabled: Boolean, val depth: Int)

    private fun flatten(choices: Array<ChoicePrompt.Choice>, out: MutableList<Row>, depth: Int, headers: Boolean) {
        for (c in choices) {
            if (c.separator) continue
            val children = c.items
            if (children != null) {
                if (headers) out.add(Row(null, c.label, false, depth))
                flatten(children, out, depth + 1, headers)
            } else {
                out.add(Row(c, c.label, !c.disabled, depth))
            }
        }
    }

    override fun onChoicePrompt(session: GeckoSession, prompt: ChoicePrompt): GeckoResult<PromptResponse> =
        show(prompt) { result ->
            if (prompt.type == ChoicePrompt.Type.MULTIPLE) {
                val rows = ArrayList<Row>().also { flatten(prompt.choices, it, 0, headers = false) }
                val checked = BooleanArray(rows.size) { rows[it].choice?.selected == true }
                builder(prompt.title)
                    .setMultiChoiceItems(rows.map { "    ".repeat(it.depth) + it.label }.toTypedArray(), checked) { _, which, isChecked ->
                        checked[which] = isChecked
                    }
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        val selected = rows.filterIndexed { i, _ -> checked[i] }.mapNotNull { it.choice }
                        result.complete(prompt.confirm(selected.toTypedArray()))
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .create()
            } else {
                val rows = ArrayList<Row>().also { flatten(prompt.choices, it, 0, headers = true) }
                val single = prompt.type == ChoicePrompt.Type.SINGLE
                val b = builder(prompt.title)
                // The rows of Swift's own dialogs: a radio for a choice, plain for a menu.
                val layout = if (single) com.google.android.material.R.layout.mtrl_alert_select_dialog_singlechoice else R.layout.dialog_list_item
                val indent = Ui.dp(a, 16)
                val startPadding = intArrayOf(-1, -1)
                val adapter = object : ArrayAdapter<String>(b.context, layout, rows.map { it.label }) {
                    override fun isEnabled(position: Int) = rows[position].enabled
                    override fun areAllItemsEnabled() = false
                    override fun getViewTypeCount() = 2
                    override fun getItemViewType(position: Int) = if (rows[position].choice == null) 1 else 0
                    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                        val row = rows[position]
                        val kind = getItemViewType(position)
                        // A group's name is no choice: a plain row, without a radio.
                        val v = if (kind == 1) {
                            convertView ?: android.view.LayoutInflater.from(context).inflate(R.layout.dialog_list_item, parent, false)
                        } else {
                            super.getView(position, convertView, parent)
                        }
                        (v as? TextView)?.apply {
                            if (kind == 1) text = row.label
                            if (startPadding[kind] < 0) startPadding[kind] = paddingStart
                            Ui.style(this, if (kind == 1) Ui.Type.SECTION else Ui.Type.BODY)
                            minHeight = Ui.dp(a, 48)
                            alpha = if (kind == 1 || row.enabled) 1f else Ui.DISABLED_ALPHA
                            setPaddingRelative(startPadding[kind] + row.depth * indent, paddingTop, paddingEnd, paddingBottom)
                        }
                        return v
                    }
                }
                val pick = { which: Int -> rows[which].choice?.let { result.complete(prompt.confirm(it)) } }
                if (single) {
                    b.setSingleChoiceItems(adapter, rows.indexOfFirst { it.choice?.selected == true }) { d, which ->
                        pick(which)
                        d.dismiss()
                    }
                } else {
                    b.setAdapter(adapter) { _, which -> pick(which) }
                }
                b.create()
            }
        }

    /** Several sign-ins saved for the site: which one to fill in, when Swift keeps the passwords (a strong new one is only offered in a tab). */
    override fun onLoginSelect(
        session: GeckoSession, request: PromptDelegate.AutocompleteRequest<Autocomplete.LoginSelectOption>,
    ): GeckoResult<PromptResponse> {
        // Google Password Manager fills in by itself, through Android (GooglePasswords).
        if (!GooglePasswords.swiftAsks(SwiftApp.prefs.passwordsWithGoogle)) return GeckoResult.fromValue(request.dismiss())
        val options = request.options.filter { it.hint and Autocomplete.SelectOption.Hint.GENERATED == 0 }
        if (options.isEmpty()) return GeckoResult.fromValue(request.dismiss())
        return show(request) { result ->
            builder("Sign in as")
                .setItems(options.map { it.value.username.ifBlank { "(no user name)" } }.toTypedArray()) { _, which ->
                    result.complete(request.confirm(options[which]))
                }
                .setNegativeButton(android.R.string.cancel, null)
                .create()
        }
    }

    // ------------------------------------------------------------------ files, sharing, pop-ups

    override fun onFilePrompt(session: GeckoSession, prompt: FilePrompt): GeckoResult<PromptResponse> {
        val result = GeckoResult<PromptResponse>()
        val mimes = prompt.mimeTypes?.filter { it.contains('/') }?.toTypedArray() ?: emptyArray()
        val multiple = prompt.type == FilePrompt.Type.MULTIPLE
        a.pickFiles(mimes, multiple) { uris ->
            result.complete(
                when {
                    uris.isNullOrEmpty() -> prompt.dismiss()
                    multiple -> prompt.confirm(a, uris.toTypedArray())
                    else -> prompt.confirm(a, uris[0])
                },
            )
        }
        return result
    }

    override fun onSharePrompt(session: GeckoSession, prompt: SharePrompt): GeckoResult<PromptResponse> {
        val text = listOfNotNull(prompt.text, prompt.uri).joinToString("\n")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            prompt.title?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
        }
        return try {
            a.startActivity(Intent.createChooser(intent, "Share"))
            GeckoResult.fromValue(prompt.confirm(SharePrompt.Result.SUCCESS))
        } catch (_: Exception) {
            GeckoResult.fromValue(prompt.confirm(SharePrompt.Result.FAILURE))
        }
    }

    /** The engine's own pop-up blocker caught a pop-up opened without a tap: blocked at every level but Off, as in a tab. */
    override fun onPopupPrompt(session: GeckoSession, prompt: PopupPrompt): GeckoResult<PromptResponse> {
        if (AdBlock.levelFor(a.pageUrl) == AdLevel.OFF) return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
        prompt.targetUri?.takeIf { it.isNotBlank() }?.let { a.popupBlocked(it) }
        return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))
    }

    // ------------------------------------------------------------------ only in a tab

    override fun onAuthPrompt(session: GeckoSession, prompt: AuthPrompt): GeckoResult<PromptResponse> = onlyInSwift(prompt)

    override fun onColorPrompt(session: GeckoSession, prompt: ColorPrompt): GeckoResult<PromptResponse> = onlyInSwift(prompt)

    override fun onDateTimePrompt(session: GeckoSession, prompt: DateTimePrompt): GeckoResult<PromptResponse> = onlyInSwift(prompt)

    /** What only a tab has a dialog for: said, with the way there, and answered as Cancel. */
    private fun onlyInSwift(prompt: BasePrompt): GeckoResult<PromptResponse> {
        a.sayOpenInSwift()
        return GeckoResult.fromValue(prompt.dismiss())
    }
}
