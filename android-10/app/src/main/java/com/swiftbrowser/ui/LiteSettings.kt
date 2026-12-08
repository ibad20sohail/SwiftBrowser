package com.swiftbrowser.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.LiteLevel
import com.swiftbrowser.core.SiteSettings
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.engine.Engine
import com.swiftbrowser.engine.Power
import com.swiftbrowser.tabs.TabManager

/**
 * 3.2.3: Lite mode's level in Settings → Speed, data & battery (it left the ⋮ menu, and its sheet
 * with it): the same ticked chips and words as the sheet had, built like Settings' ad blocking
 * level; the sites with a level of their own (set in a site's Site controls) can be reset there.
 */
internal object LiteSettings {
    /** Whether the engine started with Lite mode Off: crossing Off takes a restart (frosted glass, "less motion"). */
    private var offAtStart: Boolean? = null

    /** The level when Settings showed it (or was last left), to load the page on screen again when Settings is left. */
    private var shownLevel: LiteLevel? = null

    /** 3.2.3: a site was set back to the level for all sites: the page on screen loads again on leaving, as for the level. */
    private var siteChanged = false

    /** The chips Off to Extreme and the line under them that says what the chosen one does. [target]: where its refresh goes. */
    fun chooser(a: Activity, target: MutableList<() -> Unit>, onChanged: () -> Unit): View {
        val prefs = SwiftApp.prefs
        if (offAtStart == null) offAtStart = prefs.liteLevel == LiteLevel.OFF
        if (shownLevel == null) shownLevel = prefs.liteLevel
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(a, 16), 0, Ui.dp(a, 16))
        }
        val summary = Ui.text(a, Ui.Type.BODY_SECONDARY, "").apply { setPadding(Ui.dp(a, Ui.ROW_INSET), Ui.dp(a, 8), Ui.dp(a, Ui.ROW_INSET), 0) }
        val levels = LiteLevel.entries
        val row = Palette.paint(Sheets.chipRow(a, levels.map { it.label }, levels.indexOf(prefs.liteLevel), sideDp = Ui.ROW_INSET) { i ->
            if (levels[i] == prefs.liteLevel) return@chipRow
            val before = prefs.liteLevel
            PageActions.setLiteLevel(levels[i])
            onChanged()
            // As the sheet did: frosted glass and "less motion" are the engine's from its start.
            // 3.2.3: asked once, when a tap crosses Off from where the engine started (not at every tap after).
            val off = levels[i] == LiteLevel.OFF
            if (off != offAtStart && (before == LiteLevel.OFF) == offAtStart) {
                Dialogs.confirm(
                    a, "Restart Swift?",
                    (if (off) "Frosted glass and all motion come back on sites" else "Frosted glass goes from sites") +
                        " after Swift restarts. Your tabs stay open.",
                    "Restart now", cancel = "Later",
                ) { SwiftApp.restart(a) }
            }
        }) as ViewGroup
        val chips = row.getChildAt(0) as com.google.android.material.chip.ChipGroup
        val update = {
            val current = prefs.liteLevel
            chips.getChildAt(levels.indexOf(current))?.let { if (chips.checkedChipId != it.id) chips.check(it.id) }
            Motion.swapText(summary, current.summary + if (Power.saving && !current.atLeast(LiteLevel.MEDIUM)) "\nSaving battery: at least Medium until your phone charges." else "")
        }
        update()
        target += update
        box.addView(row)
        box.addView(summary)
        return box
    }

    /** Settings is left: the page on screen loads again if the level changed meanwhile (the sheet did so as it closed). */
    fun leaving() {
        val shown = shownLevel ?: return
        val now = SwiftApp.prefs.liteLevel
        shownLevel = now
        val sites = siteChanged
        siteChanged = false
        if (shown == now && !sites) return
        val tab = TabManager.current ?: return
        if (UrlUtils.isHttp(tab.url) && tab.session != null) TabManager.reload(tab)
    }

    fun sitesText(): String {
        val n = SiteSettings.liteLevelsKept().size
        return if (n == 0) "None yet. On a site, open ⋮ and tap Site controls." else "$n ${if (n == 1) "site" else "sites"}"
    }

    /** The sites with a Lite level of their own; tapping one sets it back to the level for all sites. */
    fun showSites(a: Activity, onChanged: () -> Unit) {
        val entries = SiteSettings.liteLevelsKept().entries.sortedBy { it.key }
        if (entries.isEmpty()) {
            Messages.show(a, "No sites have their own level yet")
            return
        }
        MaterialAlertDialogBuilder(a)
            .setTitle("Tap a site to reset it")
            .setItems(entries.map { "${it.key} — ${it.value.label}" }.toTypedArray()) { _, which ->
                SiteSettings.setLiteLevel(entries[which].key, null)
                siteChanged = true
                Engine.refreshLite()
                onChanged()
            }
            .setNegativeButton("Close", null)
            .showImmersive()
    }
}
