package com.swiftbrowser.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.format.DateUtils
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.adblock.AdBlock
import com.swiftbrowser.adblock.AdLevel
import com.swiftbrowser.core.ClosedTabRow
import com.swiftbrowser.core.Favicons
import com.swiftbrowser.core.GoogleAccounts
import com.swiftbrowser.core.ProfileRow
import com.swiftbrowser.core.SiteSettings
import com.swiftbrowser.core.Profiles
import com.swiftbrowser.core.UrlUtils
import com.swiftbrowser.download.Downloads
import com.swiftbrowser.download.Hls
import com.swiftbrowser.engine.Engine
import com.swiftbrowser.media.Helper
import com.swiftbrowser.media.SleepTimer
import com.swiftbrowser.media.MediaItem
import com.swiftbrowser.tabs.Tab
import com.swiftbrowser.tabs.TabGroup
import com.swiftbrowser.tabs.TabManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** The bottom sheets opened from the toolbar and the menu. */
object Sheets {

    private fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun Context.color(res: Int) = Palette.color(this, res)

    /**
     * Every sheet: a handle to drag it by, then [content] (scrolling when long). It opens fully and
     * its first rows come in one after another. [footer]: what stays in sight at its end however
     * long the content is (its main button).
     */
    fun sheet(ctx: Context, content: View, expand: Boolean = true, footer: View? = null, scrolls: Boolean = true): BottomSheetDialog {
        Palette.paint(content)
        footer?.let { Palette.paint(it) }
        val dialog = BottomSheetDialog(ctx)
        // 2.9: a NestedScrollView, which tells the sheet it is scrolled (a plain ScrollView let the
        // sheet take the drag and close mid-list). 3.0.11: not around content of a fixed height that
        // scrolls by itself ([scrolls] false: a link's page in its preview).
        val scroll = if (!scrolls || content is RecyclerView || content is androidx.core.widget.NestedScrollView) content else SheetScroll(ctx).apply {
            isVerticalScrollBarEnabled = false
            // 3.0.11: a long sheet stretches softly at its ends (Stretch; it had no glow before). A pull
            // down from its top still moves the sheet itself, which takes that drag first.
            overScrollMode = if (Stretch.add(this)) View.OVER_SCROLL_IF_CONTENT_SCROLLS else View.OVER_SCROLL_NEVER
            addView(content)
        }
        // A swipe that starts while the list is scrolled down only scrolls it, all the way back to the
        // top; only one that starts at the top (or on the handle) pulls the sheet down.
        val holdSheet = HoldSheet(dialog)
        when (scroll) {
            is SheetScroll -> scroll.hold = holdSheet
            is RecyclerView -> scroll.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
                override fun onInterceptTouchEvent(rv: RecyclerView, e: android.view.MotionEvent): Boolean {
                    holdSheet.onTouch(rv, e)
                    return false
                }
            })
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(View(ctx).apply {
                background = Ui.shape(ctx, ctx.color(R.color.outline), 2)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(ctx.dp(36), ctx.dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = ctx.dp(10)
                bottomMargin = ctx.dp(4)
            })
            // With a footer the list gives way first when there isn't room for both.
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, if (footer != null) 0 else ViewGroup.LayoutParams.WRAP_CONTENT, if (footer != null) 1f else 0f))
            if (footer != null) addView(footer)
        }
        dialog.setContentView(box)
        if (expand) {
            dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            dialog.behavior.skipCollapsed = true
        }
        (content as? ViewGroup)?.takeIf { scrolls && it !is RecyclerView && it.childCount >= 2 }?.let { group ->
            dialog.setOnShowListener { Motion.stagger(group) }
        }
        return dialog
    }

    /** Keeps the sheet still for a swipe that begins with its list scrolled down (2.9). */
    private class HoldSheet(private val dialog: BottomSheetDialog) {
        private var held = false

        fun onTouch(list: View, e: android.view.MotionEvent) {
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> if (dialog.behavior.isDraggable && list.canScrollVertically(-1)) {
                    dialog.behavior.isDraggable = false
                    held = true
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> if (held) {
                    held = false
                    dialog.behavior.isDraggable = true
                }
            }
        }
    }

    /** The sheet's scrolling box: it sees every touch first, also those on its rows. */
    private class SheetScroll(ctx: Context) : androidx.core.widget.NestedScrollView(ctx) {
        var hold: HoldSheet? = null

        override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
            hold?.onTouch(this, ev)
            return super.dispatchTouchEvent(ev)
        }
    }

    fun column(ctx: Context) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, ctx.dp(4), 0, ctx.dp(16))
    }

    /** [lines]: at most this many lines for the title (a file's name); 0 for all of it. */
    fun header(ctx: Context, text: String, sub: String? = null, lines: Int = 0): View = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ctx.dp(24), ctx.dp(10), ctx.dp(24), ctx.dp(12))
        addView(Ui.text(ctx, Ui.Type.TITLE, text, lines = lines))
        if (!sub.isNullOrBlank()) {
            addView(Ui.text(ctx, Ui.Type.BODY_SECONDARY, sub).apply { setPadding(0, ctx.dp(4), 0, 0) })
        }
    }

    fun label(ctx: Context, text: String, top: Int = 12): TextView = Ui.text(ctx, Ui.Type.SECTION, text).apply {
        setPadding(ctx.dp(24), ctx.dp(top + 4), ctx.dp(24), ctx.dp(6))
    }

    fun note(ctx: Context, text: String): TextView = Ui.text(ctx, Ui.Type.BODY_SECONDARY, text).apply {
        setPadding(ctx.dp(24), ctx.dp(4), ctx.dp(24), ctx.dp(8))
    }

    /** A plain row: an icon and what it does. */
    fun row(ctx: Context, icon: Int, text: String, danger: Boolean = false, onClick: () -> Unit): TextView = TextView(ctx).apply {
        this.text = text
        Ui.style(this, Ui.Type.BODY, if (danger) Ui.danger(ctx) else null)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        minHeight = ctx.dp(Ui.ROW_ONE_LINE)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(ctx.dp(24), ctx.dp(10), ctx.dp(24), ctx.dp(10))
        compoundDrawablePadding = ctx.dp(20)
        setCompoundDrawablesRelativeWithIntrinsicBounds(Ui.icon(ctx, icon, if (danger) Ui.danger(ctx) else ctx.color(R.color.text_secondary)), null, null, null)
        background = Ui.ripple(ctx, null, 0)
        setOnClickListener { onClick() }
    }

    /**
     * The one full-width button of a sheet: 48 dp tall, 24 dp from the sides, where its text starts.
     * [danger]: red, for what can't be undone; [outlined]: the lesser of two.
     */
    fun wideButton(ctx: Context, text: String, danger: Boolean = false, outlined: Boolean = false, onClick: () -> Unit): MaterialButton =
        (if (outlined) MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle) else MaterialButton(ctx)).apply {
            this.text = text
            insetTop = 0
            insetBottom = 0
            minHeight = ctx.dp(48)
            if (danger) {
                backgroundTintList = ColorStateList.valueOf(Ui.danger(ctx))
                // White on the light look's strong red; on the dark look's paler red, its dark partner (4.8:1).
                setTextColor(if (Palette.isNight(ctx)) ctx.color(R.color.danger_container) else android.graphics.Color.WHITE)
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(48)).apply {
                marginStart = ctx.dp(24)
                marginEnd = ctx.dp(24)
                topMargin = ctx.dp(8)
                bottomMargin = ctx.dp(8)
            }
            setOnClickListener { onClick() }
        }

    /** [sideDp] (3.0.5): how far in from the side the chips begin (sheets 24, full-width screens Ui.MARGIN). */
    fun chips(ctx: Context, labels: List<String>, selected: Int, sideDp: Int = 24, onSelect: (Int) -> Unit): ChipGroup =
        ChipGroup(ctx).apply {
            isSingleSelection = true
            isSelectionRequired = true
            chipSpacingHorizontal = ctx.dp(8)
            // 3.2.3: lines that wrap are 8 dp apart too: each chip's own touch room (48 dp around its
            // 40 dp) gives that gap, so none is added (Material's 8 more made it 16).
            chipSpacingVertical = 0
            setPadding(ctx.dp(sideDp), 0, ctx.dp(sideDp), 0)
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            val bg = ColorStateList(states, intArrayOf(Ui.accentContainer(ctx), ctx.color(R.color.surface_alt)))
            val fg = ColorStateList(states, intArrayOf(Ui.onAccentContainer(ctx), ctx.color(R.color.text_primary)))
            labels.forEachIndexed { i, text ->
                addView(Chip(ctx).apply {
                    id = View.generateViewId()
                    this.text = text
                    isCheckable = true
                    isCheckedIconVisible = true
                    // 2.8: a plain tick (the default one showed as an empty circle in some colours).
                    checkedIcon = androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.ic_check)
                    checkedIconTint = fg
                    chipBackgroundColor = bg
                    setTextColor(fg)
                    chipStrokeWidth = 0f
                    chipMinHeight = ctx.dp(40).toFloat()
                    isChecked = i == selected
                    // 3.0.3: the chosen chip's colour fades in (and the one left fades out), and a
                    // press springs, instead of switching at once.
                    val on = Ui.accentContainer(ctx)
                    val off = ctx.color(R.color.surface_alt)
                    setOnCheckedChangeListener { chip, checked ->
                        android.animation.ValueAnimator.ofArgb(if (checked) off else on, if (checked) on else off).apply {
                            duration = Motion.SHORT
                            interpolator = Motion.standard
                            addUpdateListener { (chip as Chip).chipBackgroundColor = ColorStateList.valueOf(it.animatedValue as Int) }
                            addListener(object : android.animation.AnimatorListenerAdapter() {
                                override fun onAnimationEnd(animation: android.animation.Animator) {
                                    (chip as Chip).chipBackgroundColor = bg
                                }
                            })
                        }.start()
                    }
                    Ui.pressable(this, Motion.PRESS_BUTTON)
                    setOnClickListener { if (isChecked) onSelect(i) }
                })
            }
        }

    /**
     * [chips] for one choice, in a box whose first child is their ChipGroup (callers reach it there).
     * 3.2.3: they wrap onto as many lines as they need, so every choice is in sight (one row that
     * scrolled sideways hid the last ones at the screen's edge, such as Extreme).
     */
    fun chipRow(ctx: Context, labels: List<String>, selected: Int, sideDp: Int = 24, onSelect: (Int) -> Unit): View =
        android.widget.FrameLayout(ctx).apply {
            addView(
                chips(ctx, labels, selected, sideDp, onSelect),
                android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }

    /** Text sizes a site can have of its own (as in Settings → Text size). */
    private val TEXT_SCALES = floatArrayOf(0.8f, 0.9f, 1f, 1.1f, 1.25f, 1.5f)

    /** "Same as all sites" and the sizes; a pick shows on the site's open page straight away (2.3). */
    private fun textSizeChips(ctx: Context, site: String, tab: Tab?, onChanged: (() -> Unit)?): View {
        val incognito = tab?.incognito == true
        val own = SiteSettings.textScale(site, incognito)
        val all = SwiftApp.prefs.textScale
        val labels = listOf("Same as all sites (${(all * 100).roundToInt()}%)") + TEXT_SCALES.map { "${(it * 100).roundToInt()}%" }
        val selected = if (own == null) 0 else TEXT_SCALES.indexOfFirst { abs(it - own) < 0.01f } + 1
        return chips(ctx, labels, selected) { i ->
            SiteSettings.setTextScale(site, if (i == 0) null else TEXT_SCALES[i - 1], incognito)
            val current = TabManager.current
            if (current != null && UrlUtils.site(current.url) == site) Engine.showTextScaleFor(site, current.incognito, force = true)
            onChanged?.invoke()
        }
    }

    /** Text size for the site on screen, from the ≡ menu (2.3). */
    fun textSize(ctx: Context, tab: Tab) {
        val site = UrlUtils.site(tab.url)
        if (tab.showsHome || site == null || !UrlUtils.isHttp(tab.url)) {
            if (ctx is Activity) Messages.show(ctx, "Open a site to change its text size")
            return
        }
        val col = column(ctx)
        col.addView(header(ctx, "Text size", "On $site, for all its pages. Other sites keep theirs."))
        col.addView(textSizeChips(ctx, site, tab, null))
        col.addView(note(ctx, "Pinch to zoom in on a page for a moment."))
        sheet(ctx, col).showImmersive()
    }

    // ------------------------------------------------------------------ action lists

    /** One thing a sheet offers. Main actions ([primary]) are the big round buttons at the top. */
    class Action(val icon: Int, val label: String, val primary: Boolean = false, val danger: Boolean = false, val run: () -> Unit)

    /** A row of big round buttons with a short name under each (up to four fit a phone's width). */
    /**
     * 3.0.3: fewer than four buttons keep a quarter of the width each, centred, unless a quarter is too
     * narrow for their names (the player's side panel): then they share the whole width, so a name
     * such as "Play in background" doesn't break inside a word.
     */
    private class ButtonRow(ctx: Context) : LinearLayout(ctx) {
        val spacers = ArrayList<View>()
        var spacerWeight = 0f

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val narrow = MeasureSpec.getSize(widthMeasureSpec) / 4 < context.dp(80)
            for (s in spacers) (s.layoutParams as LayoutParams).weight = if (narrow) 0f else spacerWeight
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    private fun buttonRow(ctx: Context, actions: List<Action>, onPick: (Action) -> Unit): LinearLayout = ButtonRow(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(8))
        for (action in actions) {
            val tint = if (action.danger) Ui.danger(ctx) else Ui.onAccentContainer(ctx)
            val fill = if (action.danger) ctx.color(R.color.danger_container) else Ui.accentContainer(ctx)
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, ctx.dp(6), 0, ctx.dp(6))
                background = Ui.ripple(ctx, null, Ui.R_MEDIUM)
                contentDescription = action.label
                isClickable = true
                isFocusable = true
                Ui.pressable(this, Motion.PRESS_BUTTON)
                addView(ImageView(ctx).apply {
                    setImageDrawable(Ui.icon(ctx, action.icon, tint))
                    background = Ui.shape(ctx, fill, Ui.R_MEDIUM)
                    scaleType = ImageView.ScaleType.CENTER
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(ctx.dp(48), ctx.dp(44)))
                addView(Ui.text(ctx, Ui.Type.CAPTION, action.label, ctx.color(R.color.text_primary), lines = 2).apply {
                    gravity = Gravity.CENTER
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    setPadding(ctx.dp(2), ctx.dp(8), ctx.dp(2), 0)
                })
                setOnClickListener { onPick(action) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        // Fewer than four keep their size, centred (see ButtonRow).
        if (actions.size < 4) {
            val side = (4 - actions.size) * 0.5f
            spacerWeight = side
            val before = View(ctx)
            val after = View(ctx)
            addView(before, 0, LinearLayout.LayoutParams(0, 1, side))
            addView(after, LinearLayout.LayoutParams(0, 1, side))
            spacers += before
            spacers += after
        }
    }

    /**
     * Things to do with a link, a picture, a shortcut or the address, as a sheet that slides up:
     * what it is about at the top (a small picture or the site's icon, a title and the site's name;
     * tapping it shows the whole address), then the main actions as big buttons and the others as
     * rows. [preview] is a picture's address, shown small when it can be loaded quickly. [look]: what
     * the sheet is made with, if not [from] (the picture viewer's are dark in both looks).
     */
    fun actions(
        from: android.app.Activity,
        title: String?,
        subtitle: String?,
        actions: List<Action>,
        icon: android.graphics.Bitmap? = null,
        fullAddress: String? = null,
        preview: String? = null,
        iconRes: Int? = null,
        look: Context = from,
    ) {
        val a = look
        val col = column(a)
        lateinit var dialog: BottomSheetDialog
        if (!title.isNullOrBlank() || !subtitle.isNullOrBlank()) {
            val head = LinearLayout(a).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(a.dp(24), a.dp(8), a.dp(24), a.dp(14))
            }
            val picture = ImageView(a).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = Ui.shape(a, a.color(R.color.surface_alt), Ui.R_SMALL)
                clipToOutline = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                if (icon != null) {
                    setImageBitmap(icon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    val p = a.dp(8)
                    setPadding(p, p, p, p)
                } else {
                    setImageDrawable(Ui.icon(a, iconRes ?: if (preview != null) R.drawable.ic_image else R.drawable.ic_globe, a.color(R.color.text_secondary)))
                    scaleType = ImageView.ScaleType.CENTER
                }
            }
            val size = a.dp(if (preview != null) 56 else Ui.ICON_BOX)
            head.addView(picture, LinearLayout.LayoutParams(size, size).apply { marginEnd = a.dp(14) })
            if (preview != null) PreviewLoader.load(from, preview, a.dp(112)) { bmp ->
                picture.setPadding(0, 0, 0, 0)
                picture.scaleType = ImageView.ScaleType.CENTER_CROP
                picture.setImageBitmap(bmp)
                picture.alpha = 0f
                Motion.anim(picture, Motion.NORMAL).alpha(1f).start()
            }
            val texts = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            if (!title.isNullOrBlank()) texts.addView(Ui.text(a, Ui.Type.SUBTITLE, title, lines = 2))
            if (!subtitle.isNullOrBlank()) {
                val sub = Ui.text(a, Ui.Type.CAPTION, subtitle, lines = 1).apply { setPadding(0, a.dp(3), 0, 0) }
                texts.addView(sub)
                // Tapping the header shows the whole address (and tapping again, just the site).
                if (fullAddress != null && fullAddress != subtitle) {
                    var full = false
                    head.background = Ui.ripple(a, null, 0)
                    head.setOnClickListener {
                        full = !full
                        // The sheet grows with it, at the pace of a section opening, with nothing laid out on the way.
                        (dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.parent as? ViewGroup)?.let { root ->
                            android.transition.TransitionManager.beginDelayedTransition(root, android.transition.ChangeBounds().setDuration(Motion.SMALL).setInterpolator(Motion.standard))
                        }
                        sub.text = if (full) fullAddress else subtitle
                        sub.maxLines = if (full) 6 else 1
                    }
                    head.contentDescription = "${title ?: ""}, $subtitle. Tap to show the whole address"
                }
            }
            head.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            // 3.0.5: no line under the head: space alone tells it from the buttons and rows below.
            col.addView(head)
        }
        val pick: (Action) -> Unit = { action ->
            dialog.dismiss()
            action.run()
        }
        val main = actions.filter { it.primary }
        val rest = actions.filter { !it.primary }
        main.chunked(4).forEach { col.addView(buttonRow(a, it, pick)) }
        if (main.isNotEmpty() && rest.isNotEmpty()) col.addView(Ui.divider(a, 24).apply {
            (layoutParams as LinearLayout.LayoutParams).apply {
                marginEnd = a.dp(24)
                topMargin = a.dp(4)
                bottomMargin = a.dp(4)
            }
        })
        for (action in rest) col.addView(row(a, action.icon, action.label, action.danger) { pick(action) })
        dialog = sheet(a, col)
        dialog.showImmersive()
    }


    // ------------------------------------------------------------------ dark mode

    /** The dark mode switch (menu, Settings tile): light or dark from now on, whatever the mode was. */
    fun setDarkMode(on: Boolean) {
        val mode = SwiftApp.prefs.themeMode
        if (SwiftApp.prefs.darkMode == on && mode != Looks.NIGHT && mode != Looks.SYSTEM) return
        // Switching by hand ends "Dark at night" (2.6): said, not done silently. 3.2.1: and following the phone.
        if (mode == Looks.NIGHT) {
            SwiftApp.messageAfterThemeChange = "Dark at night is off now. Turn it on again in Settings → Look & screen → Theme."
        } else if (mode == Looks.SYSTEM) {
            SwiftApp.messageAfterThemeChange = "Swift no longer follows your phone's dark theme. Turn that on again in Settings → Look & screen → Theme."
        }
        Looks.setMode(if (on) Looks.DARK else Looks.LIGHT)
    }

    // ------------------------------------------------------------------ Lite mode (3.0.7)

    /** What a site's own Lite level means, under its choice. */
    private fun liteSiteNote(level: com.swiftbrowser.core.LiteLevel?): String = when (level) {
        null -> "Uses the level chosen for all sites (${SwiftApp.prefs.liteLevel.label})."
        // Frosted glass and "less motion" are the engine's, for all sites: Off here can't bring them back.
        com.swiftbrowser.core.LiteLevel.OFF -> "Off on this site: its animations, shadows and effects as designed."
        else -> "${level.label} on this site. ${level.summary}"
    }

    /**
     * 3.0.7: Lite mode's levels, like Ad blocking's: one for all sites and one for the site on screen
     * ("Same as all sites" first). The page loads again with its new level when the sheet closes;
     * crossing Off offers a restart (frosted glass and "less motion" are the engine's from its start).
     */
    fun lite(a: MainActivity) {
        val tab = TabManager.current ?: return
        val site = UrlUtils.site(tab.url)
        val prefs = SwiftApp.prefs
        val col = column(a)
        val startAll = prefs.liteLevel
        val startSite = SiteSettings.liteLevel(site)
        col.addView(header(a, "Lite mode", "Lighter sites scroll and play more smoothly. Each level adds to the one before."))

        val levels = com.swiftbrowser.core.LiteLevel.entries
        col.addView(label(a, "All sites"))
        val globalDesc = note(a, startAll.summary)
        // 3.2.2: the same ticked chips as "This site" under it (it was a pill-shaped bar: two looks
        // for one kind of choice, a few centimetres apart).
        col.addView(chipRow(a, levels.map { it.label }, levels.indexOf(startAll)) { i ->
            PageActions.setLiteLevel(levels[i])
            Motion.swapText(globalDesc, levels[i].summary)
        })
        col.addView(globalDesc)
        if (com.swiftbrowser.engine.Power.saving) col.addView(note(a, "Saving battery: at least Medium until your phone charges."))

        if (site != null && UrlUtils.isHttp(tab.url)) {
            col.addView(label(a, "This site: $site", top = 16))
            val options = listOf("Same as all sites") + levels.map { it.label }
            val siteDesc = note(a, liteSiteNote(startSite))
            col.addView(chipRow(a, options, if (startSite == null) 0 else levels.indexOf(startSite) + 1) { i ->
                val level = if (i == 0) null else levels[i - 1]
                SiteSettings.setLiteLevel(site, level, tab.incognito)
                com.swiftbrowser.engine.Engine.refreshLite()
                Motion.swapText(siteDesc, liteSiteNote(level))
            })
            col.addView(siteDesc)
            if (tab.incognito) col.addView(note(a, INCOGNITO_LEVEL_NOTE))
        }
        col.addView(note(a, "The page loads again with its new level when you close this."))
        val dialog = sheet(a, col)
        dialog.setOnDismissListener {
            val now = prefs.liteLevel
            if (now != startAll || SiteSettings.liteLevel(site) != startSite) PageActions.reloadCurrent(a)
            if ((startAll == com.swiftbrowser.core.LiteLevel.OFF) != (now == com.swiftbrowser.core.LiteLevel.OFF)) {
                Dialogs.confirm(
                    a, "Restart Swift?",
                    (if (now == com.swiftbrowser.core.LiteLevel.OFF) "Frosted glass and all motion come back on sites" else "Frosted glass goes from sites") +
                        " after Swift restarts. Your tabs stay open.",
                    "Restart now", cancel = "Later",
                ) { SwiftApp.restart(a) }
            }
        }
        dialog.showImmersive()
    }

    // ------------------------------------------------------------------ ad blocking

    /**
     * What a site's own level does (3.0.1: said as it is). The filter lists follow the level for all
     * sites (with blocking off, the Balanced ones for the sites turned on); a site's own level
     * changes how its pop-ups, redirects and links to apps are handled, Off turns blocking off there
     * and Extreme also blocks its third-party scripts and frames.
     */
    private fun siteLevelNote(level: AdLevel?): String {
        val all = AdBlock.global
        val lists = if (all == AdLevel.OFF) "ads and trackers are blocked with the Balanced lists."
        else "ads and trackers are blocked with the ${all.label} lists, as on all sites."
        return when (level) {
            null -> "Uses the level chosen for all sites (${all.label})."
            AdLevel.OFF -> "No blocking on this site: pages load exactly as the site sends them."
            AdLevel.BALANCED, AdLevel.HIGH -> "On this site, pop-ups, redirects and links to apps are handled as at ${level.label}; $lists"
            AdLevel.EXTREME -> "On this site, third-party scripts and frames are blocked too, and pop-ups and redirects are handled as at Extreme; $lists"
        }
    }

    /** 3.0.1: under a site's level chosen from an incognito tab. */
    private const val INCOGNITO_LEVEL_NOTE =
        "In incognito, this site's level lasts until you close your incognito tabs, and counts for its normal tabs too until then."

    fun shield(a: MainActivity) {
        val tab = TabManager.current ?: return
        val site = UrlUtils.site(tab.url)
        val col = column(a)
        lateinit var dialog: BottomSheetDialog

        val blocked = tab.badge?.takeIf { it.isNotBlank() && it != "0" }
        val week = com.swiftbrowser.adblock.AdStats.week()
        val sub = when {
            AdBlock.extension == null || !AdBlock.ready -> "uBlock Origin is getting ready…"
            // 3.0: uBlock Origin's "!" is no count: it says the page got past it.
            blocked == "!" && AdBlock.levelFor(tab.url) != AdLevel.OFF ->
                "This page loaded before the ad blocker was ready. Reload it to block its ads."
            blocked != null && blocked != "!" ->
                "$blocked blocked on this page" + if (week > 0) " · ${java.text.NumberFormat.getIntegerInstance().format(week)} this week" else ""
            week == 1 -> "1 ad or tracker blocked this week"
            week > 0 -> "${java.text.NumberFormat.getIntegerInstance().format(week)} ads and trackers blocked this week"
            else -> "uBlock Origin ${AdBlock.uboVersion}"
        }
        col.addView(header(a, "Ad blocking", sub))

        val levels = AdLevel.entries
        col.addView(label(a, "All sites"))
        val globalDesc = note(a, AdBlock.global.summary)
        // 3.2.2: the same ticked chips as "This site" under it (it was a pill-shaped bar: two looks
        // for one kind of choice). A tap on the one already chosen sends nothing to uBlock Origin again.
        col.addView(chipRow(a, levels.map { it.label }, levels.indexOf(AdBlock.global)) { i ->
            if (levels[i] == AdBlock.global) return@chipRow
            AdBlock.setGlobal(levels[i])
            Motion.swapText(globalDesc, levels[i].summary)
        })
        col.addView(globalDesc)

        if (site != null && UrlUtils.isHttp(tab.url)) {
            col.addView(label(a, "This site: $site", top = 16))
            val override = AdBlock.overrideFor(site)
            val options = listOf("Same as all sites") + levels.map { it.label }
            val siteDesc = note(a, siteLevelNote(override))
            col.addView(chipRow(a, options, if (override == null) 0 else levels.indexOf(override) + 1) { i ->
                val level = if (i == 0) null else levels[i - 1]
                AdBlock.setOverride(site, level, tab.incognito)
                Motion.swapText(siteDesc, siteLevelNote(level))
            })
            col.addView(siteDesc)
            col.addView(note(a, "Changes apply when the page reloads."))
            // 3.0.1: from incognito, kept only until incognito ends (one uBO serves every tab).
            if (tab.incognito) col.addView(note(a, INCOGNITO_LEVEL_NOTE))
        }

        fun doing(icon: Int, text: String, onClick: () -> Unit) {
            col.addView(row(a, icon, text) {
                dialog.dismiss()
                onClick()
            })
        }
        if (!tab.isBlank) doing(R.drawable.ic_refresh, "Reload page") { TabManager.reload(tab) }
        tab.uboAction?.let { action -> doing(R.drawable.ic_shield, "uBlock Origin's own panel") { action.click() } }
        AdBlock.extension?.metaData?.optionsPageUrl?.let { url -> doing(R.drawable.ic_tune, "Advanced ad blocking") { TabManager.newTab(url, incognito = false) } }
        doing(R.drawable.ic_update, "Update the block lists now") {
            AdBlock.updateFilterLists()
            a.snack("Updating the block lists…")
        }
        dialog = sheet(a, col)
        dialog.showImmersive()
    }

    // ------------------------------------------------------------------ profiles

    fun profiles(a: MainActivity) {
        val col = column(a)
        lateinit var dialog: BottomSheetDialog
        col.addView(header(a, "Profiles", "Each profile has its own Google login, cookies, history, bookmarks and tabs."))
        val list = RecyclerView(a).apply {
            layoutManager = LinearLayoutManager(a)
            isNestedScrollingEnabled = false
        }
        val adapter = RowAdapter<ProfileRow>(
            bind = { h, p ->
                val current = p.id == Profiles.currentId
                val count = TabManager.profileTabs(p.id).size
                val tabs = (if (current) "Current · " else "") + "$count ${if (count == 1) "tab" else "tabs"}"
                h.set(R.drawable.ic_person, p.name, tabs)
                h.icon.imageTintList = ColorStateList.valueOf(p.color)
                // The Google account signed in to it (3.0): its photo, and its name and address above the tabs.
                GoogleAccounts.get(p.id)?.let { account ->
                    h.setSubtitleLines(if (account.name.isBlank()) account.email else "${account.name} · ${account.email}", tabs)
                    GoogleAccounts.picture(a, p.id)?.let { h.setPicture(it) }
                }
                // In the accent chosen (2.6), your own included.
                if (current) h.itemView.background = Ui.shape(a, Ui.accentContainer(a), Ui.R_SMALL)
                h.setAction(R.drawable.ic_edit, "Manage") {
                    dialog.dismiss()
                    manageProfile(a, p)
                }
            },
            onClick = { p ->
                dialog.dismiss()
                if (p.id != Profiles.currentId) {
                    TabManager.switchProfile(p.id)
                    a.snack("Switched to ${p.name}")
                }
            },
            onLongClick = { p ->
                dialog.dismiss()
                manageProfile(a, p)
            },
        )
        adapter.items = Profiles.all()
        list.adapter = adapter
        col.addView(list)
        // An account's photo can arrive while the list is open (3.0).
        val accountsChanged: () -> Unit = { adapter.notifyDataSetChanged() }
        GoogleAccounts.addListener(accountsChanged)
        col.addView(row(a, R.drawable.ic_add, "Add profile") {
            dialog.dismiss()
            askText(a, "New profile", "Name (for example your email or \"Movies\")", "") { name ->
                val p = Profiles.add(name)
                TabManager.switchProfile(p.id)
                a.snack("Created ${p.name}. Sign in to Google from the profile menu if you like.")
            }
        })
        // Signed in already (3.0): the Google account's own page instead of signing in again.
        val signedIn = GoogleAccounts.get(Profiles.currentId) != null
        col.addView(row(a, R.drawable.ic_person, if (signedIn) "Manage Google account" else "Sign in to Google in ${Profiles.current().name}") {
            dialog.dismiss()
            TabManager.newTab(if (signedIn) "https://myaccount.google.com/" else "https://accounts.google.com/", incognito = false)
        })
        dialog = sheet(a, col)
        dialog.setOnDismissListener { GoogleAccounts.removeListener(accountsChanged) }
        dialog.showImmersive()
    }

    private fun manageProfile(a: MainActivity, p: ProfileRow) {
        val list = ArrayList<Action>()
        list += Action(R.drawable.ic_edit, "Rename") {
            askText(a, "Rename profile", "Name", p.name) { name ->
                Profiles.rename(p.id, name)
                a.onTabsChanged()
            }
        }
        list += Action(R.drawable.ic_cookie, "Sign out of all sites", danger = true) {
            Dialogs.confirm(a, "Sign out of all sites?", "Cookies and everything sites stored in ${p.name} are deleted.", "Sign out", danger = true) {
                Engine.storage.clearDataForSessionContext(Profiles.contextId(p.id))
                // Out of Google too, so the profile stops showing its account (3.0).
                GoogleAccounts.forget(p.id)
                a.snack("Signed out of all sites in ${p.name}")
            }
        }
        if (Profiles.all().size > 1) {
            list += Action(R.drawable.ic_delete, "Delete profile", danger = true) {
                Dialogs.confirm(a, "Delete ${p.name}?", "Its tabs, history, bookmarks, cookies and logins are removed. This can't be undone.", "Delete", danger = true) {
                    TabManager.deleteProfile(p.id)
                    a.snack("${p.name} deleted")
                }
            }
        }
        // The Google account's address when one is signed in (3.0).
        actions(a, p.name, GoogleAccounts.get(p.id)?.email ?: "Profile", list, iconRes = R.drawable.ic_person)
    }

    /**
     * Asks for one line of text. Addresses (the hint says so, or the text is one) are typed without
     * capitals or corrections (2.6: "dawn.com" stayed "Dawn.com"); [words] false: a short word, as typed.
     */
    fun askText(ctx: Context, title: String, hint: String, initial: String, allowEmpty: Boolean = false, words: Boolean = true, onOk: (String) -> Unit) {
        val address = hint.contains("address", ignoreCase = true) || initial.startsWith("http") || "%s" in hint
        val input = EditText(ctx).apply {
            setText(initial)
            this.hint = hint
            setSingleLine()
            inputType = when {
                address -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                !words -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            }
            selectAll()
        }
        val box = LinearLayout(ctx).apply {
            // Starts where the title does.
            setPadding(ctx.dp(24), ctx.dp(8), ctx.dp(24), 0)
            Ui.field(input)
            addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty() || allowEmpty) onOk(text)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .showImmersive()
        input.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        input.setOnEditorActionListener { _, _, _ ->
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
            true
        }
    }

    // ------------------------------------------------------------------ videos

    fun videos(a: MainActivity, tab: Tab) {
        val col = column(a)
        lateinit var dialog: BottomSheetDialog
        col.addView(header(a, "Videos on this page", "Tap one to download it. Start playing the video first if it isn't listed."))
        val list = RecyclerView(a).apply {
            layoutManager = LinearLayoutManager(a)
            isNestedScrollingEnabled = false
        }
        val adapter = RowAdapter<MediaItem>(
            bind = { h, m ->
                val name = m.url.substringBefore('?').substringAfterLast('/').ifBlank { UrlUtils.host(m.url) ?: "video" }
                val host = UrlUtils.host(m.frameUrl.ifBlank { m.url }) ?: ""
                val stream = m.kind != MediaItem.Kind.FILE
                val info = if (stream) {
                    (if (m.kind == MediaItem.Kind.DASH) "DASH stream · " else "Stream · ") + (streamInfo[m.url]?.summary ?: "checking…")
                } else {
                    "File" + if (m.size > 0) " · ${UrlUtils.formatBytes(m.size)}" else ""
                }
                h.set(R.drawable.ic_movie, if (stream) "Video stream ($name)" else name, "$info · $host")
            },
            onClick = { m ->
                dialog.dismiss()
                downloadMedia(a, tab, m)
            },
            onLongClick = { m -> a.copy(m.url) },
        )
        fun visibleItems(): List<MediaItem> {
            // Hide the quality variants of a stream whose master playlist is listed too.
            val variants = streamInfo.values.flatMap { it.variantUrls }.toSet()
            return tab.media.reversed().filter { it.kind != MediaItem.Kind.HLS || it.url !in variants }
        }
        adapter.items = visibleItems()
        list.adapter = adapter
        val unchecked = tab.media.filter { it.kind != MediaItem.Kind.FILE && !streamInfo.containsKey(it.url) }
        if (unchecked.isNotEmpty()) {
            a.lifecycleScope.launch {
                for (m in unchecked) {
                    streamInfo[m.url] = withContext(Dispatchers.IO) { inspectStream(m, tab.incognito) }
                    adapter.items = visibleItems()
                }
            }
        }
        col.addView(list)
        col.addView(row(a, R.drawable.ic_speed, "Playback speed (${a.formatSpeed(tab.speed)})") {
            dialog.dismiss()
            speed(a, tab)
        })
        dialog = sheet(a, col)
        dialog.showImmersive()
    }

    /** What a detected HLS playlist contains; cached per URL while the app runs. */
    private class StreamInfo(val summary: String, val variantUrls: List<String>)

    private val streamInfo = object : LinkedHashMap<String, StreamInfo>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, StreamInfo>?) = size > 60
    }

    /** Blocking; reads the playlist to describe it (3.0: an incognito tab's through its private session). */
    private fun inspectStream(m: MediaItem, private: Boolean): StreamInfo = try {
        val text = Downloads.fetchText(m.url, m.headers, private)
        when {
            // 3.0.2: a DASH stream: what would be saved (or why it can't be).
            m.kind == MediaItem.Kind.DASH || com.swiftbrowser.download.Dash.isManifest(text) -> try {
                StreamInfo(com.swiftbrowser.download.Dash.forDownload(text, m.url).summary, emptyList())
            } catch (e: com.swiftbrowser.download.DownloadRules.Failure) {
                StreamInfo(
                    when (e.message) {
                        com.swiftbrowser.download.DownloadRules.LIVE -> "live (can't be saved)"
                        com.swiftbrowser.download.DownloadRules.PROTECTED -> "DRM-protected"
                        else -> "plays, can't be saved"
                    },
                    emptyList(),
                )
            }
            !Hls.isPlaylist(text) -> StreamInfo("unknown format", emptyList())
            Hls.isMaster(text) -> {
                val variants = Hls.parseMaster(text, m.url)
                val best = variants.maxOfOrNull { it.height } ?: 0
                val count = if (variants.size == 1) "1 quality" else "${variants.size} qualities"
                StreamInfo(if (best > 0) "$count, up to ${best}p" else count, variants.map { it.url })
            }
            else -> {
                val media = Hls.parseMedia(text, m.url)
                val summary = when {
                    !media.endList -> "live (can't be saved)"
                    media.unsupportedKey -> "DRM-protected"
                    else -> Hls.formatDuration(media.duration)
                }
                StreamInfo(summary, emptyList())
            }
        }
    } catch (e: Exception) {
        StreamInfo("couldn't read", emptyList())
    }

    private fun downloadMedia(a: MainActivity, tab: Tab, m: MediaItem) {
        val headers = HashMap(m.headers)
        if (!headers.containsKey("referer")) {
            (m.frameUrl.ifBlank { tab.url }).takeIf { UrlUtils.isHttp(it) }?.let { headers["referer"] = it }
        }
        // 3.0.1: the browser name the page saw (a desktop tab's is the desktop one).
        if (headers.keys.none { it.equals("user-agent", true) }) headers["user-agent"] = com.swiftbrowser.engine.UserAgent.forTab(tab.desktop)
        fun start() {
            if (m.kind == MediaItem.Kind.HLS) {
                downloadHls(a, tab, m.url, headers)
            } else if (m.kind == MediaItem.Kind.DASH) {
                // 3.0.2: the best video up to 1080p with its sound, as one MP4.
                a.withStorage {
                    val base = tab.title.ifBlank { UrlUtils.host(tab.url) ?: "video" }
                    Downloads.startHls(tab.profileId, m.url, base, headers, tab.url, tab.incognito, dash = true)
                    a.snack("Downloading $base", "View") { a.openDownloads() }
                }
            } else {
                a.withStorage {
                    val base = tab.title.ifBlank { UrlUtils.host(tab.url) ?: "video" }
                    val ext = UrlUtils.fileName(m.url, null, m.mime).substringAfterLast('.', "mp4").take(5)
                    val name = UrlUtils.sanitizeFileName("$base.$ext")
                    Downloads.startUrl(tab.profileId, m.url, name, m.mime.ifBlank { null }, headers, tab.url, tab.incognito)
                    a.snack("Downloading $name", "View") { a.openDownloads() }
                }
            }
        }
        // 3.0.1: the same video asked for again: the one still going, or the finished file, first.
        if (!a.sameDownload(tab, m.url) { start() }) start()
    }

    /** Reads an HLS playlist; if it offers several qualities, lets the user choose one. */
    fun downloadHls(a: MainActivity, tab: Tab, url: String, headers: Map<String, String>) {
        a.snack("Checking the video…")
        a.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = Downloads.fetchText(url, headers, tab.incognito)
                    require(Hls.isPlaylist(text)) { "Not a video playlist" }
                    if (Hls.isMaster(text)) {
                        Hls.parseMaster(text, url) to null
                    } else {
                        emptyList<Hls.Variant>() to Hls.parseMedia(text, url)
                    }
                }
            }
            result.onFailure { a.snack("Couldn't read this video. Try again in a moment.") }
            result.onSuccess { (variants, media) ->
                when {
                    media != null && !media.endList -> a.snack("This is a live stream, it can't be downloaded")
                    media != null && media.unsupportedKey -> a.snack("This video is copy-protected and can't be saved")
                    media != null -> a.startHlsDownload(tab, url, headers, null)
                    variants.isEmpty() -> a.snack("No video found here")
                    variants.size == 1 -> a.startHlsDownload(tab, variants[0].url, headers, shortQuality(variants[0]), variants[0].audio)
                    else -> chooseQuality(a, tab, variants, headers)
                }
            }
        }
    }

    private fun shortQuality(v: Hls.Variant): String? = if (v.height > 0) "${v.height}p" else null

    /**
     * The stream's qualities, each with about how big the file will be: the video's length comes
     * from the smallest quality's playlist (one small request), the size from each one's bit rate.
     */
    private fun chooseQuality(a: MainActivity, tab: Tab, variants: List<Hls.Variant>, headers: Map<String, String>) {
        a.lifecycleScope.launch {
            val seconds = withContext(Dispatchers.IO) {
                runCatching {
                    val smallest = variants.minByOrNull { if (it.bandwidth > 0) it.bandwidth else Long.MAX_VALUE } ?: variants.last()
                    Hls.parseMedia(Downloads.fetchText(smallest.url, headers, tab.incognito), smallest.url).duration
                }.getOrDefault(0.0)
            }
            val labels = variants.map { v ->
                val quality = shortQuality(v) ?: v.label
                val size = if (seconds > 0 && v.bandwidth > 0) " · about ${UrlUtils.formatBytes((v.bandwidth * seconds / 8).toLong())}" else ""
                // 3.0: its sound is a stream of its own, saved with it.
                quality + size + if (v.audio != null) " · sound comes separately" else ""
            }
            val minutes = if (seconds > 0) " (${(seconds / 60).toInt().coerceAtLeast(1)} min)" else ""
            MaterialAlertDialogBuilder(a)
                .setTitle("Choose quality$minutes")
                .setItems(labels.toTypedArray()) { _, which ->
                    val v = variants[which]
                    a.startHlsDownload(tab, v.url, headers, shortQuality(v), v.audio)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .showImmersive()
        }
    }

    // ------------------------------------------------------------------ sleep timer

    /** Stop playing after some minutes, or at the end of what is playing. */
    fun sleepTimer(ctx: Context, onChanged: (() -> Unit)? = null) {
        val choices = SleepTimer.CHOICES.toList() + SleepTimer.END
        val labels = choices.map { if (it == SleepTimer.END) "At the end of this video or song" else "In $it minutes" }.toMutableList()
        val running = SleepTimer.label()
        if (running != null) labels += "Turn off ($running)"
        MaterialAlertDialogBuilder(ctx)
            .setTitle("Sleep timer")
            .setItems(labels.toTypedArray()) { _, which ->
                if (which >= choices.size) {
                    SleepTimer.cancel(ctx)
                    (ctx as? MainActivity)?.snack("Sleep timer off")
                } else {
                    SleepTimer.set(ctx, choices[which])
                    (ctx as? MainActivity)?.snack(
                        if (choices[which] == SleepTimer.END) "Playback stops at the end of this video" else "Playback stops in ${choices[which]} minutes",
                    )
                }
                onChanged?.invoke()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .showImmersive()
    }

    // ------------------------------------------------------------------ reader view

    /** Reader view's font, line spacing and (3.0.4) page colour; open reader pages follow at once. */
    fun readerStyle(ctx: Context, onChanged: (() -> Unit)? = null) {
        val prefs = SwiftApp.prefs
        val col = column(ctx)
        col.addView(header(ctx, "Reader view text", "How articles look in reader view"))
        col.addView(label(ctx, "Font"))
        col.addView(chips(ctx, listOf("Serif", "Sans-serif"), if (prefs.readerFont == "sans") 1 else 0) { i ->
            prefs.readerFont = if (i == 1) "sans" else "serif"
            Helper.sendReaderStyle()
            onChanged?.invoke()
        })
        col.addView(label(ctx, "Line spacing", top = 16))
        col.addView(chips(ctx, listOf("Tight", "Normal", "Loose"), prefs.readerSpacing.coerceIn(0, 2)) { i ->
            prefs.readerSpacing = i
            Helper.sendReaderStyle()
            onChanged?.invoke()
        })
        // 3.0.4: the page's colour: as Swift is (Auto), or always light, sepia (warm paper) or dark.
        col.addView(label(ctx, "Page colour", top = 16))
        val themes = com.swiftbrowser.core.Prefs.READER_THEMES
        col.addView(chips(ctx, listOf("Auto", "Light", "Sepia", "Dark"), themes.indexOf(prefs.readerTheme).coerceAtLeast(0)) { i ->
            prefs.readerTheme = themes[i]
            Helper.sendReaderStyle()
            onChanged?.invoke()
        })
        col.addView(note(ctx, "Text size is set with the A− and A+ buttons in reader view."))
        sheet(ctx, col).showImmersive()
    }

    // ------------------------------------------------------------------ speed

    private val SPEEDS = doubleArrayOf(0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5, 3.0)

    fun speed(a: MainActivity, tab: Tab) {
        val labels = SPEEDS.map { a.formatSpeed(it) }.toTypedArray()
        val checked = SPEEDS.indexOfFirst { it == tab.speed }.coerceAtLeast(2)
        MaterialAlertDialogBuilder(a)
            .setTitle("Playback speed")
            .setSingleChoiceItems(labels, checked) { d, which ->
                Helper.setSpeed(tab, SPEEDS[which])
                d.dismiss()
                if (tab.helperPorts.isEmpty()) a.snack("Speed ${labels[which]} will apply when the video plays")
            }
            .setNegativeButton(android.R.string.cancel, null)
            .showImmersive()
    }

    // ------------------------------------------------------------------ tab groups

    /** "Add to group": one of the groups next to the tab, or a new one. */
    fun chooseGroup(a: MainActivity, tab: Tab) {
        val groups = TabManager.groupsFor(tab.incognito, tab.profileId).filter { it.id != tab.groupId }
        val grouped = tab.groupId != null
        if (groups.isEmpty() && !grouped) {
            newGroup(a, tab)
            return
        }
        val labels = groups.map { g ->
            SpannableString("\u25CF  " + TabManager.groupTitle(g)).apply {
                setSpan(ForegroundColorSpan(a.color(TabGroup.colorRes(g.color))), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } + SpannableString("+  New group") +
            (if (grouped) listOf(SpannableString("\u2212  Remove from group")) else emptyList())
        MaterialAlertDialogBuilder(a)
            .setTitle(if (grouped) "Move to group" else "Add to group")
            .setItems(labels.toTypedArray<CharSequence>()) { _, which ->
                when {
                    which < groups.size -> {
                        TabManager.addToGroup(tab, groups[which])
                        a.snack("Added to ${TabManager.groupTitle(groups[which])}")
                    }
                    which == groups.size -> newGroup(a, tab)
                    else -> TabManager.removeFromGroup(tab)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .showImmersive()
    }

    private fun newGroup(a: MainActivity, tab: Tab) {
        askText(a, "New group", "Name (you can leave it empty)", "", allowEmpty = true) { name ->
            val g = TabManager.newGroupWith(tab)
            if (name.isNotBlank()) TabManager.renameGroup(g, name)
            a.snack("Tab added to ${TabManager.groupTitle(g)}. Drag other tabs onto it in the tab grid.")
        }
    }

    fun renameGroup(a: MainActivity, group: TabGroup) {
        askText(a, "Group name", "For example \"Movies\"", group.name, allowEmpty = true) { name ->
            TabManager.renameGroup(group, name)
        }
    }

    /** The ⋮ of an open group: its name and colour, a new tab in it, ungroup, close. */
    fun groupOptions(a: MainActivity, group: TabGroup, onNewTab: () -> Unit) {
        val col = column(a)
        lateinit var dialog: BottomSheetDialog
        val n = TabManager.tabsIn(group).size
        col.addView(header(a, group.name.ifBlank { "Tab group" }, if (n == 1) "1 tab" else "$n tabs"))
        col.addView(row(a, R.drawable.ic_edit, "Rename group") {
            dialog.dismiss()
            renameGroup(a, group)
        })
        col.addView(label(a, "Colour", top = 8))
        col.addView(colorPicker(a, group.color) { TabManager.setGroupColor(group, it) })
        col.addView(row(a, R.drawable.ic_add, "New tab in this group") {
            dialog.dismiss()
            onNewTab()
        })
        col.addView(row(a, R.drawable.ic_layers, "Ungroup (the tabs stay open)") {
            dialog.dismiss()
            TabManager.ungroup(group)
        })
        col.addView(row(a, R.drawable.ic_close, "Close group", danger = true) {
            dialog.dismiss()
            TabManager.closeGroup(group)
        })
        dialog = sheet(a, col)
        dialog.showImmersive()
    }

    /**
     * The group colours to pick from. 3.0: each 34 dp dot in a finger-sized place (48 dp), so they
     * come in two rows of four (eight such places don't fit a phone's width).
     */
    private fun colorPicker(a: MainActivity, selected: Int, onPick: (Int) -> Unit): View = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        // The dots line up with the sheet's text (24 dp in), as the 7 dp round each dot is empty.
        setPadding(a.dp(17), 0, a.dp(12), a.dp(6))
        val dots = ArrayList<View>()
        fun dot(index: Int, chosen: Boolean) = android.graphics.drawable.InsetDrawable(GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(a.color(TabGroup.colorRes(index)))
            if (chosen) setStroke(a.dp(3), a.color(R.color.text_primary))
        }, a.dp(7))
        for (row in TabGroup.COLORS.indices.chunked(4)) {
            addView(LinearLayout(a).apply {
                orientation = LinearLayout.HORIZONTAL
                for (i in row) {
                    val v = View(a).apply {
                        contentDescription = TabGroup.COLOR_NAMES[i]
                        background = dot(i, i == selected)
                        setOnClickListener {
                            dots.forEachIndexed { j, d -> d.background = dot(j, j == i) }
                            Motion.bump(this, 1.1f)
                            onPick(i)
                        }
                    }
                    dots += v
                    addView(v, LinearLayout.LayoutParams(a.dp(48), a.dp(48)))
                }
            })
        }
    }

    // ------------------------------------------------------------------ recently closed tabs

    fun recentlyClosed(a: MainActivity) {
        val pid = Profiles.currentId
        a.lifecycleScope.launch {
            val rows = withContext(Dispatchers.IO) { TabManager.recentlyClosed(pid) }
            if (rows.isEmpty()) {
                a.snack("No recently closed tabs yet. Tabs you close wait here, so you can open them again.", long = true)
                return@launch
            }
            val col = column(a)
            lateinit var dialog: BottomSheetDialog
            col.addView(header(a, "Recently closed tabs", "Tap one to open it again, with its back history."))
            val list = RecyclerView(a).apply {
                layoutManager = LinearLayoutManager(a)
                isNestedScrollingEnabled = false
            }
            val now = System.currentTimeMillis()
            val adapter = RowAdapter<ClosedTabRow>(
                bind = { h, r ->
                    val host = UrlUtils.host(r.url)?.removePrefix("www.").orEmpty()
                    val ago = if (now - r.closedAt < DateUtils.MINUTE_IN_MILLIS) "Just now"
                    else DateUtils.getRelativeTimeSpanString(r.closedAt, now, DateUtils.MINUTE_IN_MILLIS)
                    h.set(R.drawable.ic_globe, r.title.ifBlank { UrlUtils.display(r.url) }, if (host.isEmpty()) ago else "$host · $ago")
                    h.icon.imageTintList = ColorStateList.valueOf(a.color(R.color.text_secondary))
                    h.setFavicon(r.url)
                },
                onClick = { r ->
                    dialog.dismiss()
                    // 3.0: the list came without the histories; this tab's is read now, off the main thread.
                    a.lifecycleScope.launch {
                        // A history too big for Android 7 to read back (saved by 2.9) reopens without it.
                        val state = withContext(Dispatchers.IO) { runCatching { SwiftApp.db.closedTabState(r.id) }.getOrNull() }
                        TabManager.reopen(r.copy(state = state))
                    }
                },
            )
            adapter.items = rows
            list.adapter = adapter
            col.addView(list)
            col.addView(row(a, R.drawable.ic_delete, "Clear this list", danger = true) {
                // 3.0.12: no question first: cleared at once, with an Undo for as long as its message shows.
                dialog.dismiss()
                val at = TabManager.hideRecentlyClosed(pid)
                a.undoSnack("Recently closed tabs cleared", undo = { TabManager.unhideRecentlyClosed(pid) }) {
                    TabManager.clearRecentlyClosed(pid, upTo = at)
                }
            })
            dialog = sheet(a, col)
            dialog.showImmersive()
        }
    }

    // ------------------------------------------------------------------ site settings

    /** A row with an icon, a title, a line of explanation and a switch; the whole row toggles it. */
    private fun switchRow(ctx: Context, icon: Int, title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val sw = SlimSwitch(ctx).apply { setChecked(checked, animate = false) }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ctx.dp(Ui.ROW_TWO_LINES)
            // The switch's 34 dp sit 6 dp inside its place: 24 dp from the edge, as the text is on the left.
            setPadding(ctx.dp(24), ctx.dp(8), ctx.dp(18), ctx.dp(8))
            setBackgroundResource(RowHolder.selectableBackground(ctx))
            addView(android.widget.ImageView(ctx).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(ctx.color(R.color.text_secondary))
            }, LinearLayout.LayoutParams(ctx.dp(24), ctx.dp(24)))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(ctx.dp(20), 0, ctx.dp(8), 0)
                addView(TextView(ctx).apply {
                    text = title
                    Ui.size(this, Ui.Type.BODY)
                    setTextColor(ctx.color(R.color.text_primary))
                })
                addView(TextView(ctx).apply {
                    text = sub
                    Ui.size(this, Ui.Type.CAPTION)
                    setTextColor(ctx.color(R.color.text_secondary))
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(sw, LinearLayout.LayoutParams(ctx.dp(46), ctx.dp(32)))
            accessibilityDelegate = SwitchRowAccessibility(sw)
            contentDescription = title
            setOnClickListener {
                val on = !sw.isChecked
                sw.setChecked(on, animate = true)
                Haptics.tick(sw)
                onChange(on)
            }
        }
    }

    /**
     * One site's settings: its desktop version, sound that starts by itself, location, ad blocking,
     * and its cookies and data. Opened from ⋮ (the settings button next to the page's name) and
     * from Settings → Privacy & storage → Site settings.
     */
    fun siteSettings(ctx: Context, site: String, tab: Tab? = null, onChanged: (() -> Unit)? = null) {
        val col = column(ctx)
        lateinit var dialog: BottomSheetDialog
        val onThisSite = tab != null && UrlUtils.site(tab.url) == site
        // 3.0.1: from an incognito tab, the choices last only until incognito ends (SiteSettings).
        val incognito = tab?.incognito == true
        if (incognito) {
            col.addView(header(ctx, site, "Settings for this site in incognito tabs, forgotten when you close them."))
            col.addView(note(ctx, "Lite mode, Dark page and ad blocking also change for this site's normal tabs until then."))
        } else {
            col.addView(header(ctx, site, "Settings for this site, kept for all its pages and tabs."))
        }
        col.addView(switchRow(ctx, R.drawable.ic_desktop, "Desktop site", "Always open the computer version", SiteSettings.desktop(site, incognito)) { on ->
            SiteSettings.setDesktop(site, on, incognito)
            if (onThisSite && tab != null) TabManager.setDesktop(tab, on)
            onChanged?.invoke()
        })
        col.addView(switchRow(ctx, R.drawable.ic_volume, "Sound can start by itself", "Videos may play with sound before you tap play", SiteSettings.autoplay(site, incognito)) { on ->
            SiteSettings.setAutoplay(site, on, incognito)
            onChanged?.invoke()
        })
        col.addView(switchRow(ctx, R.drawable.ic_reader, "Open articles in reader view", "Pages with an article open as a clean read by themselves", SiteSettings.autoReader(site, incognito)) { on ->
            SiteSettings.setAutoReader(site, on, incognito)
            onChanged?.invoke()
        })
        // 3.0.11: with Dark pages on every site (Settings), this switch keeps the site light when turned off.
        col.addView(switchRow(ctx, R.drawable.ic_dark, "Dark page", if (SwiftApp.prefs.darkPagesAll) "Swift turns this site dark, as it does every site now; turned off, the site keeps its own colours." else "Swift turns the site dark, for sites without a dark mode. Pictures stay as they are.", SiteSettings.darkPage(site, incognito)) { on ->
            SiteSettings.setDarkPage(site, on, incognito)
            // A moment for the page style to be in place.
            if (onThisSite && tab != null) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ TabManager.reload(tab) }, 400)
            onChanged?.invoke()
        })
        col.addView(label(ctx, "Text size", top = 12))
        col.addView(textSizeChips(ctx, site, tab, onChanged))
        col.addView(label(ctx, "Location", top = 16))
        val places = SiteSettings.Location.entries
        col.addView(chips(ctx, places.map { it.label }, places.indexOf(SiteSettings.location(site, incognito))) { i ->
            SiteSettings.setLocation(site, places[i], incognito)
            onChanged?.invoke()
        })
        // 3.2.1: whether the site may send notifications. Not from an incognito tab: those are always refused.
        if (!incognito) {
            col.addView(label(ctx, "Notifications", top = 16))
            val notify = SiteSettings.Notifications.entries
            col.addView(chips(ctx, notify.map { it.label }, notify.indexOf(SiteSettings.notifications(site))) { i ->
                SiteSettings.setNotifications(site, notify[i])
                // Allowed here: Android's own permission for Swift's notifications, if it's missing.
                if (notify[i] == SiteSettings.Notifications.ALLOW) (ctx as? android.app.Activity)?.let { com.swiftbrowser.engine.SiteNotifications.askAndroid(it) }
                onChanged?.invoke()
            })
            col.addView(note(ctx, "The site can notify you while it is open in a tab and Swift is running. A closed Swift gets nothing."))
        }
        col.addView(label(ctx, "Ad blocking", top = 16))
        val levels = AdLevel.entries
        val override = AdBlock.overrideFor(site)
        val levelNote = note(ctx, siteLevelNote(override))
        col.addView(chipRow(ctx, listOf("Same as all sites") + levels.map { it.label }, if (override == null) 0 else levels.indexOf(override) + 1) { i ->
            val level = if (i == 0) null else levels[i - 1]
            AdBlock.setOverride(site, level, incognito)
            Motion.swapText(levelNote, siteLevelNote(level))
            onChanged?.invoke()
        })
        col.addView(levelNote)
        // 3.0.7: Lite mode's level for this site (it was a switch).
        col.addView(label(ctx, "Lite mode", top = 16))
        val lites = com.swiftbrowser.core.LiteLevel.entries
        val liteNow = SiteSettings.liteLevel(site)
        val liteNote = note(ctx, liteSiteNote(liteNow))
        col.addView(chipRow(ctx, listOf("Same as all sites") + lites.map { it.label }, if (liteNow == null) 0 else lites.indexOf(liteNow) + 1) { i ->
            val level = if (i == 0) null else lites[i - 1]
            SiteSettings.setLiteLevel(site, level, incognito)
            Engine.refreshLite()
            Motion.swapText(liteNote, liteSiteNote(level))
            onChanged?.invoke()
        })
        col.addView(liteNote)
        if (onThisSite) col.addView(note(ctx, "Changes apply when the page reloads."))

        col.addView(row(ctx, R.drawable.ic_delete, "Clear cookies and data of this site", danger = true) {
            // 3.0.1: said as it is: the engine clears a site for every profile at once. 3.0.10: the
            // sheet stays behind the question, so Cancel brings you back to it.
            Dialogs.confirm(ctx, "Clear $site's data?", "Its cookies and stored data are deleted in every profile and in incognito, so you're signed out of it everywhere. Passwords Swift saved for it stay.", "Clear", danger = true) {
                dialog.dismiss()
                Engine.storage.clearDataFromBaseDomain(site, org.mozilla.geckoview.StorageController.ClearFlags.ALL)
                // In every profile: signed out of Google in all of them (3.0).
                if (GoogleAccounts.isGoogleHost(site)) GoogleAccounts.forgetAll()
                if (onThisSite && tab != null) TabManager.reload(tab)
            }
        })
        if (SiteSettings.hasSettings(site, incognito)) {
            col.addView(row(ctx, R.drawable.ic_reset, "Reset this site's settings") {
                dialog.dismiss()
                val wasDesktop = SiteSettings.desktop(site, incognito)
                val saved = SiteSettings.save(site, incognito)
                SiteSettings.reset(site, incognito)
                if (onThisSite && tab != null && wasDesktop) TabManager.setDesktop(tab, false)
                onChanged?.invoke()
                (ctx as? android.app.Activity)?.let { a ->
                    Messages.show(a, "$site's settings reset", "Undo") {
                        SiteSettings.restore(saved, incognito)
                        if (onThisSite && tab != null && wasDesktop) TabManager.setDesktop(tab, true)
                        onChanged?.invoke()
                    }
                }
            })
        }
        dialog = sheet(ctx, col)
        dialog.showImmersive()
    }
}
