package com.swiftbrowser.ui

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.core.HomeOrder
import com.swiftbrowser.core.SearchEngine
import com.swiftbrowser.core.TopSites
import com.swiftbrowser.media.Unfinished
import com.swiftbrowser.news.News
import com.swiftbrowser.news.Story

/**
 * The home page of new tabs. 3.2.1: laid out as Chrome's new tab page ([HomeMeasures]): the logo,
 * a big round search box, two round buttons (Bookmarks, Incognito), then the page's parts in the
 * order chosen (HomeOrder): the shortcuts in one card (ShortcutsCard), "Continue" (ContinueRow) and
 * the news as Chrome's feed (NewsSection). An incognito tab's page is Chrome's too: its mark, a
 * headline and what incognito does. 3.2.3: a second row of round buttons, the VPN and the ad
 * blocker, each filled while its thing is on.
 */
class HomeView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    interface Listener {
        fun onSearchBoxClicked()
        fun onVoiceSearch()
        fun onTileClicked(url: String)
        fun onTileLongClicked(tile: TopSites.Tile, anchor: View)
        fun onAddTile()
        fun onStoryClicked(story: Story)
        fun onStoryLongClicked(story: Story)
        fun onNewsSettings()
        fun onContinueClicked(item: Unfinished.Item)
        fun onContinueLongClicked(item: Unfinished.Item)

        /** The profile pill under the logo (2.7): change profile. */
        fun onProfileClicked()

        /** 3.0.5: what the address bar should show changed: the page's picture, or whether the page is at its top. */
        fun onHomeBarChanged()

        /** 3.0.8: the search box scrolled out of sight ([away]), or back: the address bar stands in for it. */
        fun onHomeSearchAway(away: Boolean) {}
    }

    var listener: Listener? = null

    private val scroll = ScrollView(context)

    /** Everything on the page, one under another. */
    private val column = LinearLayout(context)

    /** The logo's room, where Chrome has its logo: Swift's round logo and its name beside it. */
    private val logo = LinearLayout(context)
    private val logoPicture = ImageView(context)
    private val logoText: TextView

    /** The logo's picture, where the start screen's logo lands (2.7). */
    val logoMark: View get() = logoPicture

    /** An incognito tab's page: the mark, "You've gone incognito" and what that means. */
    private val incognitoBox = LinearLayout(context)
    private val search = LinearLayout(context)

    /** The search box, which slides into the address bar when tapped (see MainActivity). */
    val searchBox: View get() = search
    private val searchIcon = ImageView(context)
    private val hint: TextView

    /**
     * 3.2.1: the two round buttons under the search box, where Chrome has two of its own: Bookmarks and Incognito.
     * 3.2.3: two rows of two: the VPN and the ad blocker under them.
     */
    private val quick = LinearLayout(context)

    /** 3.2.1: the shortcuts, in Chrome's tiles card. */
    private val tiles: ShortcutsCard
    private var incognito = false

    /** Videos and articles left half-way (2.3). */
    private val continueRow: ContinueRow

    /** The news (made when first shown; not in incognito). */
    private var news: NewsSection? = null
    private val newsOn: Boolean get() = !incognito && SwiftApp.prefs.newsEnabled

    /** A picture read late fading in over what is behind the page now. */
    private var pictureFade: android.animation.ValueAnimator? = null

    /** 3.0.5: the page's picture (3.0.11: or gradient), which runs on behind the see-through bar; null when it has a plain colour. */
    private var picture: android.graphics.drawable.Drawable? = null

    // The address bar's room, which the picture also fills: above the page, or below it with the bar at the bottom.
    private var barAbove = 0
    private var barBelow = 0

    /** The page is at its top: only then does the address bar let the picture through. */
    var atTop = true
        private set

    /**
     * 3.0.8: the search box has scrolled up out of sight; the address bar shows instead. 3.2.1: an
     * incognito tab's page has no search box of its own (as Chrome's): the address bar is always there.
     */
    var searchAway = false
        private set

    private val searchRect = android.graphics.Rect()

    /** 3.0.8: a small button back to the top, once the page is scrolled down a little. */
    private val toTop: ImageView

    /** The address bar stands in this much room above or below the page. */
    fun setBarReach(above: Int, below: Int) {
        barAbove = above
        barBelow = below
        HomeBackground.reach(picture, above, below)
        updateBottomFade()
    }

    /** The part of the picture behind the address bar, drawn as the bar's background; null without a picture. */
    val barPicture: android.graphics.drawable.Drawable? get() = HomeBackground.barPart(picture)

    /** The colour for the address bar's buttons over the picture; null without one. */
    fun barInk(): Int? = HomeBackground.barInk(context, picture)

    /** About the colour along the picture's top edge; null without one. */
    fun pictureTopColour(): Int? = HomeBackground.topColour(context, picture)

    private fun usePicture(behind: android.graphics.drawable.Drawable?) {
        picture = behind?.takeIf { HomeBackground.barPart(it) != null }
        HomeBackground.reach(picture, barAbove, barBelow)
        updateBottomFade()
    }

    /**
     * With the see-through bar at the bottom nothing marks where the page ends, so its last few lines
     * fade out there instead of being cut straight across. Off as soon as the page moves: the bar is
     * solid then, and scrolling pays nothing for this.
     */
    private fun updateBottomFade() {
        val on = picture != null && barBelow > 0 && atTop
        if (scroll.isVerticalFadingEdgeEnabled != on) {
            scroll.isVerticalFadingEdgeEnabled = on
            scroll.invalidate()
        }
    }

    /** Which profile is in use (its colour and name); a tap opens the profiles to change it (2.7). */
    private val profilePill = TextView(context).apply {
        Ui.style(this, Ui.Type.LABEL)
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(40)
        setPadding(dp(14), dp(6), dp(10), dp(6))
        compoundDrawablePadding = dp(8)
        background = Ui.ripple(context, Ui.shape(context, color(R.color.surface_alt), 20), 20)
        setOnClickListener { listener?.onProfileClicked() }
        Ui.pressable(this, Motion.PRESS_BUTTON)
    }

    /**
     * 3.2.3: the second row's two switches: the VPN (on at the fastest location, or off) and the ad
     * blocker (its sheet). Each is filled with the accent's soft colour while its thing is on.
     */
    // 3.2.4: a tap that turns the VPN on or off is felt as a switch is (the ad blocker's opens its sheet, whose chips tick).
    private val vpnSwitch = quickButton(R.drawable.ic_vpn, "VPN off", "VPN, off") { HomeActions.vpn(context)?.let { Haptics.toggle(this, it) } }
    private val adSwitch = quickButton(R.drawable.ic_shield, "Ad blocker on", "Ad blocker, on") { HomeActions.adBlocking(context) }
    private var vpnLook: HomeSwitchRules.Look? = null
    private var adLook: HomeSwitchRules.Look? = null

    /** The VPN or the ad blocking level changed (their listeners may call from elsewhere: the switches follow on the main thread). */
    private val switchesChanged: () -> Unit = { post { updateSwitches() } }

    init {
        scroll.isFillViewport = true
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.isVerticalScrollBarEnabled = false
        scroll.setFadingEdgeLength(dp(BOTTOM_FADE_DP))
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(0, 0, 0, dp(HomeMeasures.BOTTOM_SPACE))

        // The logo, where Chrome has its own: Swift's round logo in the accent and its name.
        logo.orientation = LinearLayout.HORIZONTAL
        logo.gravity = Gravity.CENTER
        logo.minimumWidth = dp(HomeMeasures.LOGO_WIDTH)
        logoPicture.setImageDrawable(Ui.logo(context))
        logoPicture.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        logo.addView(logoPicture, LinearLayout.LayoutParams(dp(HomeMeasures.LOGO_MARK), dp(HomeMeasures.LOGO_MARK)))
        logoText = Ui.text(context, Ui.Type.DISPLAY, context.getString(R.string.app_name), lines = 1).apply {
            // The name in the font's medium and a touch tighter, as it has always stood beside the logo.
            typeface = Ui.medium(Ui.Type.DISPLAY)
            letterSpacing = -0.03f
        }
        logo.addView(logoText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(HomeMeasures.LOGO_GAP)
        })
        column.addView(logo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(HomeMeasures.LOGO_HEIGHT)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(HomeMeasures.TOP_SPACE)
        })
        // Under the logo: the profile in use, and a tap to change it (2.7).
        column.addView(profilePill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(Ui.S)
        })

        buildIncognito()
        column.addView(incognitoBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // The search box: the search engine's icon where Chrome has its plus, the hint, then voice
        // search and the QR scanner. A tap anywhere else on it starts typing in the address bar.
        search.orientation = LinearLayout.HORIZONTAL
        search.gravity = Gravity.CENTER_VERTICAL
        search.setPaddingRelative(dp(HomeMeasures.SEARCH_ICON_START), 0, dp(HomeMeasures.SEARCH_END), 0)
        search.background = Ui.ripple(context, Ui.shape(context, color(R.color.home_search_bg), HomeMeasures.SEARCH_HEIGHT / 2), HomeMeasures.SEARCH_HEIGHT / 2)
        // Chrome's soft shadow under the box in the light look; the dark look has none to see.
        if (!Palette.isNight(context)) search.elevation = Ui.dpf(context, HomeMeasures.SEARCH_LIFT.toFloat())
        searchIcon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        search.addView(searchIcon, LinearLayout.LayoutParams(dp(HomeMeasures.SEARCH_ICON), dp(HomeMeasures.SEARCH_ICON)))
        hint = Ui.text(context, Ui.Type.BODY, null, Ui.textSecondary(context), lines = 1)
        search.addView(hint, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(HomeMeasures.SEARCH_TEXT_GAP)
        })
        search.addView(searchButton(R.drawable.ic_mic, "Search by voice") { listener?.onVoiceSearch() })
        search.addView(searchButton(R.drawable.ic_qr, "Scan a QR code") { HomeActions.scanQr(context) })
        search.setOnClickListener { listener?.onSearchBoxClicked() }
        Ui.pressable(search, Motion.PRESS_CARD, morph = false)
        column.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(HomeMeasures.SEARCH_HEIGHT)).apply {
            marginStart = dp(HomeMeasures.SEARCH_SIDE)
            marginEnd = dp(HomeMeasures.SEARCH_SIDE)
            topMargin = dp(HomeMeasures.SEARCH_ABOVE)
        })

        // The two round buttons, as Chrome's: "AI Mode" and "Incognito". 3.2.2: AI Mode opens Google's AI
        // Mode in this tab, as Chrome's button does (Bookmarks stood here; it is in the ⋮ menu).
        // 3.2.3: in two rows now: the VPN and the ad blocker under them, as far under as they are apart.
        quick.orientation = LinearLayout.VERTICAL
        val pair = { left: View, right: View ->
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                // 3.2.4: as tall as the taller of the two (quickButton: PILL_HEIGHT, more with large text).
                addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
                addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = dp(HomeMeasures.PILL_GAP) })
            }
        }
        quick.addView(pair(
            quickButton(R.drawable.ic_ai_mode, "AI Mode", "AI Mode: ask Google's AI") { listener?.onTileClicked(HomeActions.AI_MODE) },
            quickButton(R.drawable.ic_incognito, "Incognito", "New incognito tab") { HomeActions.incognitoTab() },
        ))
        quick.addView(pair(vpnSwitch, adSwitch), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(HomeMeasures.PILL_GAP)
        })
        // 3.2.5: the VPN's label is chosen by the room it has (labelThatFits): again when that changes.
        vpnSwitch.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft && vpnLook?.short != null) post {
                vpnLook = null
                updateSwitches()
            }
        }
        updateSwitches()
        column.addView(quick, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(HomeMeasures.PILLS_SIDE)
            marginEnd = dp(HomeMeasures.PILLS_SIDE)
            topMargin = dp(HomeMeasures.PILLS_ABOVE)
            // With the room every part keeps above itself, the first part stands where Chrome's tiles card does.
            bottomMargin = dp(HomeMeasures.PARTS_ABOVE - HomeMeasures.PART_GAP)
        })

        // The page's parts, each a card as wide as Chrome's; their order is set as the page shows (applyOrder).
        tiles = ShortcutsCard(context, object : ShortcutsCard.Host {
            override fun onTileClicked(url: String) {
                listener?.onTileClicked(url)
            }

            override fun onTileLongClicked(tile: TopSites.Tile, anchor: View) {
                listener?.onTileLongClicked(tile, anchor)
            }

            override fun onAddTile() {
                listener?.onAddTile()
            }
        })
        column.addView(tiles, cardPlace())
        continueRow = ContinueRow(context, { listener?.onContinueClicked(it) }, { listener?.onContinueLongClicked(it) })
        column.addView(continueRow, cardPlace())

        scroll.addView(column, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(scroll, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            news?.checkVisible()
            val top = y <= dp(AT_TOP_DP)
            if (top != atTop) {
                atTop = top
                updateBottomFade()
                listener?.onHomeBarChanged()
            }
            onScrolled(y)
        }
        toTop = ImageView(context).apply {
            setImageDrawable(Ui.icon(context, R.drawable.ic_up, Ui.accent(context)))
            // The same small circle as a page's pull to refresh.
            setBackgroundResource(R.drawable.bg_ptr)
            Palette.paint(this)
            elevation = dp(4).toFloat()
            scaleType = ImageView.ScaleType.CENTER
            visibility = View.GONE
            contentDescription = "Back to the top"
            setOnClickListener {
                Haptics.tick(this)
                scroll.smoothScrollTo(0, 0)
            }
            Ui.pressable(this, Motion.PRESS_ICON)
        }
        addView(toTop, LayoutParams(dp(40), dp(40), Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = dp(16)
            bottomMargin = dp(20)
        })
        updateProfile()
    }

    /** Where a card stands in the column: Chrome's 16 dp from the sides, 12 dp under what is above it. */
    private fun cardPlace() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        marginStart = dp(HomeMeasures.PART_SIDE)
        marginEnd = dp(HomeMeasures.PART_SIDE)
        topMargin = dp(HomeMeasures.PART_GAP)
    }

    /**
     * 3.2.1: an incognito tab's page as Chrome lays it out: the incognito mark at the left, the
     * headline, then Swift's own words on what incognito does, all in incognito's colours (the same
     * dark grey in the light look).
     */
    private fun buildIncognito() {
        incognitoBox.orientation = LinearLayout.VERTICAL
        incognitoBox.visibility = View.GONE
        incognitoBox.addView(ImageView(context).apply {
            setImageDrawable(Ui.icon(context, R.drawable.ic_incognito, color(R.color.incognito_text)))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(HomeMeasures.INCOGNITO_ICON), dp(HomeMeasures.INCOGNITO_ICON)).apply {
            marginStart = dp(HomeMeasures.INCOGNITO_ICON_SIDE)
            topMargin = dp(HomeMeasures.INCOGNITO_TOP)
        })
        val words = {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(HomeMeasures.INCOGNITO_TEXT_SIDE)
                marginEnd = dp(HomeMeasures.INCOGNITO_TEXT_SIDE)
                topMargin = dp(HomeMeasures.INCOGNITO_GAP)
            }
        }
        incognitoBox.addView(Ui.text(context, Ui.Type.HEADLINE, context.getString(R.string.incognito_title), color(R.color.incognito_text)), words())
        incognitoBox.addView(Ui.text(context, Ui.Type.BODY_SECONDARY, context.getString(R.string.incognito_body), color(R.color.incognito_hint)), words())
    }

    /** One of the search box's two buttons at its end: 48 dp to touch. */
    private fun searchButton(icon: Int, label: String, onClick: () -> Unit): View = ImageView(context).apply {
        setImageDrawable(Ui.icon(context, icon, Ui.text(context)))
        scaleType = ImageView.ScaleType.CENTER
        background = Ui.rippleBorderless(context)
        contentDescription = label
        layoutParams = LinearLayout.LayoutParams(dp(HomeMeasures.SEARCH_BUTTON), dp(HomeMeasures.SEARCH_BUTTON))
        setOnClickListener { onClick() }
        Ui.pressable(this, Motion.PRESS_ICON, morph = false)
    }

    /** One of the two round buttons under the search box: an icon and a word, centred ([says]: what TalkBack reads). */
    private fun quickButton(icon: Int, label: String, says: String, onClick: () -> Unit): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        // 3.2.4: PILL_HEIGHT at least, taller when large text takes two lines (LargeText); the room
        // above and below is within PILL_HEIGHT at the usual size.
        minimumHeight = dp(HomeMeasures.PILL_HEIGHT)
        // 3.2.5: words too long for it stop short of its ends (a little: "Ad blocker on" takes most of a 360 dp phone's pill).
        setPadding(dp(Ui.XS), dp(Ui.XS), dp(Ui.XS), dp(Ui.XS))
        background = Ui.ripple(context, Ui.shape(context, color(R.color.pill_bg), HomeMeasures.PILL_HEIGHT / 2), HomeMeasures.PILL_HEIGHT / 2)
        addView(ImageView(context).apply {
            setImageDrawable(Ui.icon(context, icon, Ui.text(context)))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(HomeMeasures.PILL_ICON), dp(HomeMeasures.PILL_ICON)))
        // 3.2.5: the word, and under it a small second line that only some show (the ad blocker's count).
        // The two take what room the pill has (the icon keeps its own), and are cut short at their end.
        val words = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // As wide as their words, not the column's width: a text as wide as its column keeps
            // that width when its words change, so "VPN · Japan" was cut to the width of "VPN off".
            val ownWidth = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT) }
            addView(Ui.text(context, Ui.Type.LABEL, label, lines = LargeText.lines(context, 1)), ownWidth())
            addView(Ui.text(context, Ui.Type.CAPTION, null, lines = LargeText.lines(context, 1)).apply { visibility = View.GONE }, ownWidth())
        }
        addView(words, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(HomeMeasures.PILL_ICON_GAP)
        })
        contentDescription = says
        setOnClickListener { onClick() }
        Ui.pressable(this, Motion.PRESS_BUTTON)
    }

    /** 3.2.3: the two switches show whether the VPN and the ad blocker are on now. */
    private fun updateSwitches() {
        val vpn = com.swiftbrowser.vpn.Vpn
        // 3.2.5: connected, where to (the location's country).
        val at = if (vpn.state == com.swiftbrowser.vpn.Vpn.State.ON) vpn.current() else null
        val v = HomeSwitchRules.vpnLook(vpn.state, vpn.wanted, vpn.testing, at?.country, at?.countryName)
        if (v != vpnLook) {
            paintSwitch(vpnSwitch, R.drawable.ic_vpn, v, vpnLook == null)
            vpnLook = v
        }
        // 3.2.5: with what it blocked this week, as Settings counts it.
        val blocking = com.swiftbrowser.adblock.AdBlock.global != com.swiftbrowser.adblock.AdLevel.OFF
        val a = HomeSwitchRules.adLook(blocking, if (blocking) com.swiftbrowser.adblock.AdStats.week() else 0)
        if (a != adLook) {
            paintSwitch(adSwitch, R.drawable.ic_shield, a, adLook == null)
            adLook = a
        }
    }

    /** A switch in its state's colours (as a chosen chip while on), its words and what TalkBack says; [first]: no cross-fade. */
    private fun paintSwitch(button: LinearLayout, icon: Int, look: HomeSwitchRules.Look, first: Boolean) {
        val fill = if (look.on) Ui.accentContainer(context) else color(R.color.pill_bg)
        val ink = if (look.on) Ui.onAccentContainer(context) else Ui.text(context)
        button.background = Ui.ripple(context, Ui.shape(context, fill, HomeMeasures.PILL_HEIGHT / 2), HomeMeasures.PILL_HEIGHT / 2)
        (button.getChildAt(0) as ImageView).setImageDrawable(Ui.icon(context, icon, ink))
        val words = button.getChildAt(1) as LinearLayout
        val word = words.getChildAt(0) as TextView
        word.setTextColor(ink)
        val label = labelThatFits(button, word, look)
        if (first) Motion.setText(word, label) else Motion.swapText(word, label)
        // 3.2.5: the small second line (the ad blocker's count this week), when there is one.
        val note = words.getChildAt(1) as TextView
        note.setTextColor(ink)
        note.text = look.note
        note.visibility = if (look.note == null) View.GONE else View.VISIBLE
        button.contentDescription = look.says
    }

    /**
     * 3.2.5: [look]'s label, or its shorter one ("VPN · NL" for "VPN · Netherlands") when the label
     * doesn't fit on the pill's one line. Before the pill has its size, the label: it is asked again then.
     */
    private fun labelThatFits(button: LinearLayout, word: TextView, look: HomeSwitchRules.Look): String {
        val short = look.short ?: return look.label
        if (button.width <= 0 || word.maxLines > 1) return look.label
        val room = button.width - button.paddingLeft - button.paddingRight - dp(HomeMeasures.PILL_ICON) - dp(HomeMeasures.PILL_ICON_GAP)
        return if (word.paint.measureText(look.label) <= room) look.label else short
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        com.swiftbrowser.vpn.Vpn.addListener(switchesChanged)
        com.swiftbrowser.adblock.AdBlock.addListener(switchesChanged)
        updateSwitches()
    }

    /** The profile changed (or was renamed or recoloured). */
    fun updateProfile() {
        val p = com.swiftbrowser.core.Profiles.current()
        profilePill.text = p.name
        // The Google account's photo when the profile is signed in (3.0), otherwise its colour.
        val photo = com.swiftbrowser.core.GoogleAccounts.picture(context, p.id)?.apply { setBounds(0, 0, dp(20), dp(20)) }
        val dot = photo ?: android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(p.color)
            setSize(dp(12), dp(12))
            setBounds(0, 0, dp(12), dp(12))
        }
        val arrow = Ui.icon(context, R.drawable.ic_down, Ui.textSecondary(context))?.apply { setBounds(0, 0, dp(18), dp(18)) }
        profilePill.setCompoundDrawablesRelative(dot, null, arrow, null)
        profilePill.contentDescription = "Profile: ${p.name}. Change profile"
        // 3.0: only when the address bar has no profile button: one way to change profile, not two.
        // 3.2.1: the address bar shows the profile's button on this page now, where Chrome has the account's
        // picture (ToolbarButtons), so the page's own one would be a second.
        profilePill.visibility = View.GONE
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        // Back from Settings, where the address bar's buttons may have changed (3.0).
        if (visibility == View.VISIBLE) {
            updateProfile()
            updateSwitches()
        }
    }

    /** The home page went out of sight: news pictures are let go until it's back (2.3). */
    fun releasePictures() {
        news?.releasePictures()
    }

    /** Takes a card off "Continue". */
    fun removeContinue(item: Unfinished.Item) = continueRow.remove(item)

    /** Shows or hides the news, as set; [refresh] also brings it up to date. */
    private fun updateNews() {
        if (!newsOn) {
            news?.visibility = View.GONE
            return
        }
        val section = news ?: NewsSection(context, object : NewsSection.Listener {
            override fun onStoryClicked(story: Story) {
                listener?.onStoryClicked(story)
            }

            override fun onStoryLongClicked(story: Story) {
                listener?.onStoryLongClicked(story)
            }

            override fun onStoryShare(story: Story) = HomeActions.share(context, story)

            override fun onStoryMenu(story: Story, anchor: View) = HomeActions.storyMenu(anchor, story) { refreshNews(keepPlace = true) }

            override fun onNewsSettings() {
                listener?.onNewsSettings()
            }
        }).also {
            news = it
            // Its heading, its topics and its card keep their own distance from the screen's sides.
            column.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(HomeMeasures.PART_GAP)
            })
            applyOrder()
            it.setInk(ink)
        }
        section.visibility = View.VISIBLE
        section.show(keepList, keepRows)
        post { section.checkVisible() }
    }

    /** 3.2.8: the news stays as it is, for coming back to the story it was left at ([show]). */
    private var keepList = false

    /** 3.2.8: as many stories as were on show come back, so the place in them stays ([refreshNews]). */
    private var keepRows = false

    /** After a site's stories were hidden ([keepPlace], 3.2.8: the place in the list stays), or the news settings changed. */
    fun refreshNews(keepPlace: Boolean = false) {
        News.clearMemory()
        keepRows = keepPlace
        updateNews()
        keepRows = false
    }

    /** 3.0.10: fading away for a site opened from it: taps go nowhere meanwhile. */
    var leaving = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean = if (leaving) true else super.dispatchTouchEvent(ev)

    override fun onDetachedFromWindow() {
        pictureFade?.cancel()
        com.swiftbrowser.vpn.Vpn.removeListener(switchesChanged)
        com.swiftbrowser.adblock.AdBlock.removeListener(switchesChanged)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // On a turned phone the page keeps a phone's width, centred (the cards don't stretch across it).
        if (w != oldw) {
            val side = maxOf(0, (w - dp(HomeMeasures.MAX_WIDTH)) / 2)
            if (column.paddingLeft != side) post { column.setPadding(side, column.paddingTop, side, column.paddingBottom) }
        }
    }

    /** 3.2.8: how far the page is scrolled, to come back to ([restorePlace]). */
    val place: Int get() = scroll.scrollY

    /** 3.2.8: back where [place] was. */
    fun restorePlace(y: Int) {
        scroll.scrollTo(0, y)
        onScrolled(scroll.scrollY)
        post {
            scroll.scrollTo(0, y)
            onScrolled(scroll.scrollY)
        }
    }

    /**
     * Shows the normal or the incognito home page, refreshing the shortcuts. [returning] (3.2.8): Back
     * from a page opened here: the news stays as it was left.
     */
    fun show(incognito: Boolean, returning: Boolean = false) {
        this.incognito = incognito
        pictureFade?.cancel()
        // 3.0.4: a gradient or your own picture behind it, if chosen (never in incognito).
        val behind = HomeBackground.drawable(context, incognito) { late ->
            if (!this.incognito) {
                usePicture(late)
                fadeInPicture(late)
                applyInk(late)
                listener?.onHomeBarChanged()
            }
        }
        usePicture(behind)
        if (behind != null) background = behind else setBackgroundColor(color(if (incognito) R.color.incognito_bg else R.color.home_bg))
        applyInk(behind)
        // 3.2.1: an incognito tab's page is Chrome's: its mark and its words, nothing else (the address bar is its search box).
        val browsing = if (incognito) View.GONE else View.VISIBLE
        logo.visibility = browsing
        updateProfile()
        incognitoBox.visibility = if (incognito) View.VISIBLE else View.GONE
        search.visibility = browsing
        quick.visibility = browsing
        tiles.visibility = browsing
        if (incognito) continueRow.hide() else continueRow.refresh()
        keepList = returning
        updateNews()
        keepList = false
        applyOrder()
        if (!incognito) {
            val engine = SearchEngine.current
            hint.text = engine.hint
            searchIcon.setImageResource(engine.icon)
            searchIcon.imageTintList = if (SearchEngine.isLogo(engine.icon)) null else hint.textColors
            tiles.load()
        }
        // 3.2.5: the switches as things are now (the ad blocker's count this week moves on as pages are seen).
        updateSwitches()
        // Whether the address bar stands in for the search box, for the page as it is now.
        onScrolled(scroll.scrollY)
        listener?.onHomeBarChanged()
    }

    /**
     * [picture], read after the page was shown, fades in over what is behind the page now, without
     * anything being laid out. Only the background is redrawn while it does.
     */
    private fun fadeInPicture(picture: android.graphics.drawable.Drawable) {
        pictureFade?.cancel()
        val old = background
        if (old == null || !isShown || !Motion.enabled(context)) {
            background = picture
            return
        }
        picture.alpha = 0
        val both = android.graphics.drawable.LayerDrawable(arrayOf(old, picture))
        background = both
        pictureFade = android.animation.ValueAnimator.ofInt(0, 255).apply {
            duration = Motion.PAGE_MS
            interpolator = Motion.standard
            addUpdateListener { picture.alpha = it.animatedValue as Int }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    picture.alpha = 255
                    if (background === both) background = picture
                }
            })
            start()
        }
    }

    /**
     * 3.0.2: the parts under the search box in the order chosen (HomeOrder: the shortcuts, Continue
     * and the news by default). Nothing is left out, only placed; moved only when the order changed.
     * 3.2.1: they follow the two round buttons, which always come first with the logo and the search box.
     */
    private fun applyOrder() {
        val parts = HomeOrder.parse(SwiftApp.prefs.homeOrder).mapNotNull<String, View> { part ->
            when (part) {
                HomeOrder.CONTINUE -> continueRow
                HomeOrder.SHORTCUTS -> tiles
                else -> news
            }
        }
        val after = column.indexOfChild(quick) + 1
        if (after <= 0) return
        val shown = (after until column.childCount).map { column.getChildAt(it) }.filter { it in parts }
        if (shown == parts) return
        for (v in parts) column.removeView(v)
        parts.forEachIndexed { i, v -> column.addView(v, after + i) }
    }

    fun scrollToTop() {
        scroll.scrollTo(0, 0)
        onScrolled(0)
    }

    /**
     * 3.0.8: as the page scrolls: once the search box is mostly out of sight, the address bar shows
     * instead (MainActivity), and half a screen down, the button back to the top comes in.
     */
    private fun onScrolled(y: Int) {
        val away = when {
            // 3.2.1: no search box on an incognito tab's page (as Chrome's): the address bar is its search box.
            incognito -> true
            search.isLaidOut && search.visibility == View.VISIBLE -> {
                searchRect.set(0, 0, search.width, search.height)
                column.offsetDescendantRectToMyCoords(search, searchRect)
                searchRect.bottom - y < search.height / 3
            }
            else -> false
        }
        if (away != searchAway) {
            searchAway = away
            listener?.onHomeSearchAway(away)
        }
        val down = y > height / 2 && height > 0
        if (down && toTop.visibility != View.VISIBLE) {
            toTop.visibility = View.VISIBLE
            toTop.alpha = 0f
            toTop.scaleX = 0.6f
            toTop.scaleY = 0.6f
            Motion.anim(toTop, Motion.SHORT).alpha(1f).scaleX(1f).scaleY(1f).start()
        } else if (!down && toTop.visibility == View.VISIBLE && toTop.tag != HIDING) {
            toTop.tag = HIDING
            Motion.anim(toTop, Motion.SHORT).alpha(0f).scaleX(0.6f).scaleY(0.6f).withEndAction {
                toTop.tag = null
                if (scroll.scrollY <= height / 2) toTop.visibility = View.GONE
            }.start()
        }
    }

    /** Reloads the shortcuts after one was added, changed or removed. */
    fun refreshTiles() {
        if (incognito) return
        tiles.refresh()
    }

    /** How the text straight on the page's picture looks now; null without a picture (HomeBackground.Ink). */
    private var ink: HomeBackground.Ink? = null

    /**
     * 3.2.1: only the logo's name and the news' heading stand straight on the page now, and so on its
     * picture; the shortcuts, Continue and the stories are in cards, which keep their fills over it.
     */
    private fun applyInk(behind: android.graphics.drawable.Drawable?) {
        ink = HomeBackground.inkOf(context, behind)
        HomeBackground.paint(logoText, ink, Ui.text(context))
        news?.setInk(ink)
    }

    private fun color(res: Int) = Palette.color(context, res)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        /** How far from the top still counts as the page's top, and how long the fade at the page's end is (dp). */
        const val AT_TOP_DP = 2

        /** 3.0.8: the button back to the top is on its way out. */
        private const val HIDING = "hiding"
        const val BOTTOM_FADE_DP = 40
    }
}

/**
 * 3.2.1: Chrome's new tab page in numbers (dp), measured on Chrome 158 on a 360 dp wide phone: what
 * stands where from the page's top (the address bar's lower edge) down to the first card. Plain
 * numbers, so the places they add up to are checked on the PC (HomeMeasuresTest).
 */
internal object HomeMeasures {
    /** Chrome's logo has 180 by 76 dp of room, 76 dp under the address bar's top: 20 dp under a 56 dp bar. */
    const val TOP_SPACE = 20
    const val LOGO_WIDTH = 180
    const val LOGO_HEIGHT = 76

    /** Swift's round logo in that room, and the gap to its name. */
    const val LOGO_MARK = 48
    const val LOGO_GAP = 12

    /** The search box: under the logo's room, from the screen's sides, its height (it is fully round). */
    const val SEARCH_ABOVE = 24
    const val SEARCH_SIDE = 19
    const val SEARCH_HEIGHT = 72

    /** Inside it: the icon (39 dp from the screen's side), the hint (from 77 dp), two buttons, and the room after them. */
    const val SEARCH_ICON_START = 20
    const val SEARCH_ICON = 26
    const val SEARCH_TEXT_GAP = 12
    const val SEARCH_BUTTON = 48
    const val SEARCH_END = 8

    /** Its shadow in the light look. */
    const val SEARCH_LIFT = 2

    /**
     * The two round buttons: under the search box, from the screen's sides, apart, their height, and an icon with the gap to its word.
     * 3.2.3: the second row (the VPN and the ad blocker) is as far under the first as the two are apart.
     */
    const val PILLS_ABOVE = 12
    const val PILLS_SIDE = 32
    const val PILL_GAP = 8
    const val PILL_HEIGHT = 48
    const val PILL_ICON = 24
    const val PILL_ICON_GAP = 8

    /** The parts under them: the first this far under the buttons, the others under each other, all this far from the screen's sides. */
    const val PARTS_ABOVE = 24
    const val PART_GAP = 12
    const val PART_SIDE = 16

    /** Under the page's last part. */
    const val BOTTOM_SPACE = 24

    /** The widest the page gets on a turned phone or a tablet (its cards 640 dp); it is centred beyond that. */
    const val MAX_WIDTH = 640 + 2 * PART_SIDE

    /**
     * An incognito tab's page (Chrome's can't be photographed; these are its phone layout's): the
     * mark's size, its distance from the page's top and side, the words' side margins and the room
     * between the three.
     */
    const val INCOGNITO_TOP = 32
    const val INCOGNITO_ICON = 72
    const val INCOGNITO_ICON_SIDE = 32
    const val INCOGNITO_TEXT_SIDE = 28
    const val INCOGNITO_GAP = 20
}
