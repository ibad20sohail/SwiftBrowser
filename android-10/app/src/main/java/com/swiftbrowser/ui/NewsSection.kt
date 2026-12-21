package com.swiftbrowser.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.text.SpannableString
import android.text.Spanned
import android.text.format.DateUtils
import android.text.style.ForegroundColorSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnPreDraw
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.swiftbrowser.R
import com.swiftbrowser.core.Favicons
import com.swiftbrowser.engine.DataSaver
import com.swiftbrowser.news.News
import com.swiftbrowser.news.NewsOffline
import com.swiftbrowser.news.Story

/**
 * The news on the home page (2.0). 3.2.1: as Chrome's feed: a heading line (News, refresh and the
 * news settings), Swift's own topic chips, then the stories as one rounded card, one under another:
 * a story's headline with a small picture beside it, or with its picture across the card
 * ([FeedShape] says which), and a line with its site, when it was written, a share button and a ⋮
 * menu. Grey shapes stand in while the first stories load; more stories appear while scrolling
 * down, and pictures load only as their stories come near the screen.
 */
@SuppressLint("ViewConstructor")
class NewsSection(context: Context, private val listener: Listener) : LinearLayout(context) {

    interface Listener {
        fun onStoryClicked(story: Story)
        fun onStoryLongClicked(story: Story)

        /** 3.2.1: a story's own share button. */
        fun onStoryShare(story: Story)

        /** 3.2.1: a story's ⋮ button ([anchor]): its menu. */
        fun onStoryMenu(story: Story, anchor: View)
        fun onNewsSettings()
    }

    private companion object {
        /**
         * Rows made when the stories show, then how many more each time the end comes near (3.0: 15
         * and 15; the home page measures everything in it again whenever rows are added).
         */
        const val FIRST = 5

        /** 3.3.0: stories on show this old are replaced by fresh ones at once, unless they are being read. */
        const val OLD_MS = 6 * 3_600_000L

        /** 3.2.8: how many stories are made again at once at most, after a site's were hidden. */
        const val MOST_KEPT = 60
        const val PAGE = 10

        /** A picture across the card is decoded to this many dp high, and 16:9 wide (sharp, still light). */
        const val CARD_PICTURE_DP = 180

        /**
         * 3.2.1: a headline's size (sp), in the regular weight, as Chrome's feed has it. The type
         * scale (Ui.Type) has no 20: this is the one text of that size.
         */
        const val HEADLINE_SP = 20f

        // 3.2.1: Chrome's sizes (dp), measured on Chrome 158.
        /** The stories' card, the heading and the chips keep this far from the screen's sides. */
        const val SIDE = 16

        /** The heading line and its two buttons. */
        const val HEAD = 48

        /** A filter chip, and its corners. */
        const val CHIP = 32
        const val CHIP_CORNER = 8

        /** Inside a story: its side padding, the room above its headline and under its last line. */
        const val STORY_SIDE = 16
        const val STORY_TOP = 20
        const val STORY_BOTTOM = 20

        /** The small picture beside a headline, and the room between the two. */
        const val THUMB = 72
        const val THUMB_GAP = 16

        /** Under a picture across the card, before its headline. */
        const val PICTURE_BELOW = 16

        /**
         * The line under the headline: this far under it; the site's icon (in Chrome 33 dp from the
         * screen's side, its name from 60 dp), the room after it, and the two buttons with their icons.
         */
        const val SOURCE_ABOVE = 16
        const val SOURCE_START = 17
        const val SOURCE_ICON = 18
        const val SOURCE_GAP = 9
        const val BUTTON_WIDTH = 44
        const val BUTTON_HEIGHT = 36
        const val BUTTON_ICON = 18

        /** Sites whose icon was asked for in this run (a site without one isn't asked again). */
        val askedIcons = HashSet<String>()

        /** 3.2.3: pictures that didn't come in this run: their stories are built text only from then on. */
        val noPictures = HashSet<String>()
    }

    /** 3.0: kept in the settings, so it stays when the screen is made again (dark mode, colours). */
    private var topic = com.swiftbrowser.SwiftApp.prefs.newsTopic
    private var stories: List<Story> = emptyList()
    private var shown = 0
    private val chips = ChipGroup(context)
    private val body = LinearLayout(context).apply { orientation = VERTICAL }
    private val skeleton = NewsSkeleton(context, STORY_TOP + THUMB + SOURCE_ABOVE + BUTTON_HEIGHT + STORY_BOTTOM)

    // A word when there is nothing to show, in a card of its own like the stories'.
    private val message = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = Ui.shape(context, Ui.color(context, R.color.home_card_bg), Ui.R_LARGE)
        setPadding(Ui.dp(context, 24), Ui.dp(context, 24), Ui.dp(context, 24), Ui.dp(context, 24))
        visibility = View.GONE
    }
    private val refreshButton: ImageButton
    private val settingsButton: ImageButton
    private val heading: TextView
    private val offline: TextView
    private var refreshing = false
    private val cardPictureSize = Ui.dp(context, CARD_PICTURE_DP)
    private val cardPictureWidth = cardPictureSize * 16 / 9
    private val thumbSize = Ui.dp(context, THUMB)

    /** The home page's own picture is behind the news (see [setInk]). */
    private var onPicture = false

    private val iconListener: (String) -> Unit = { key ->
        for (i in 0 until body.childCount) {
            val row = body.getChildAt(i) as? StoryView ?: continue
            if (Favicons.key(row.story.sourceUrl ?: row.story.url) == key) bindIcon(row)
        }
    }

    init {
        orientation = VERTICAL
        // The heading: News, then refresh and the news settings.
        val head = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // The buttons' icons end where the cards do: 12 dp of each 48 dp button is its own air.
            setPaddingRelative(Ui.dp(context, SIDE), 0, Ui.dp(context, SIDE - (HEAD - Ui.ICON_IN_BOX) / 2), 0)
        }
        heading = Ui.text(context, Ui.Type.HEADING, "News", lines = 1)
        head.addView(heading, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // 3.2.5: "Offline" after the heading while the stories shown are the ones kept from before.
        // Hidden, it keeps its room, which pushes the two buttons to the end of the line.
        offline = Ui.text(context, Ui.Type.CAPTION, "Offline", lines = 1).apply { visibility = View.INVISIBLE }
        head.addView(offline, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(context, Ui.XS) })
        refreshButton = iconButton(R.drawable.ic_refresh, "Refresh news") { refresh(force = true) }
        head.addView(refreshButton)
        settingsButton = iconButton(R.drawable.ic_tune, "News settings") { listener.onNewsSettings() }
        head.addView(settingsButton)
        addView(head, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, HEAD)))

        chips.isSingleLine = true
        chips.isSingleSelection = true
        chips.isSelectionRequired = true
        chips.chipSpacingHorizontal = Ui.dp(context, 8)
        // 3.0.5: the row's side padding is the chips' own, so the fade below reaches the row's real end
        // (padding on the row left a sliver of the next chip showing past the fade).
        chips.setPadding(Ui.dp(context, SIDE), 0, Ui.dp(context, SIDE), 0)
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(chips)
            // 3.0.4: topics fade out at the edge where more of them wait (they used to be cut off hard).
            Ui.fadeEdges(this)
        }, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = Ui.dp(context, Ui.XS)
        })
        val inCard = { LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = Ui.dp(context, SIDE)
            marginEnd = Ui.dp(context, SIDE)
        } }
        addView(skeleton, inCard())
        addView(message, inCard())
        addView(body, inCard())
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        Favicons.addListener(iconListener)
    }

    override fun onDetachedFromWindow() {
        Favicons.removeListener(iconListener)
        super.onDetachedFromWindow()
    }

    /**
     * The home page's picture is behind the news: its heading and two buttons read on it
     * (HomeBackground.Ink), and the topics that aren't chosen are filled like the cards, so their
     * words read on any picture. The stories are in their card either way.
     */
    fun setInk(ink: HomeBackground.Ink?) {
        HomeBackground.paint(heading, ink, Ui.text(context))
        HomeBackground.paint(offline, ink, Ui.textSecondary(context))
        val tint = ink?.color ?: Ui.textSecondary(context)
        refreshButton.drawable?.setTint(tint)
        settingsButton.drawable?.setTint(tint)
        if (onPicture != (ink != null)) {
            onPicture = ink != null
            if (chips.childCount > 0) buildChips()
        }
    }

    private fun iconButton(icon: Int, label: String, onClick: () -> Unit) = ImageButton(context).apply {
        setImageDrawable(Ui.icon(context, icon, Ui.textSecondary(context)))
        background = Ui.rippleBorderless(context)
        contentDescription = label
        layoutParams = LayoutParams(Ui.dp(context, HEAD), Ui.dp(context, HEAD))
        setOnClickListener { onClick() }
        Ui.pressable(this, Motion.PRESS_ICON)
    }

    private var chipsFor = ""

    private fun buildChips() {
        val topics = News.shownTopics()
        if (topics.none { it.key == topic }) topic = "top"
        val signature = News.country() + topics.joinToString { it.key } + onPicture
        if (signature == chipsFor) return
        chipsFor = signature
        chips.removeAllViews()
        // 3.2.1: Material 3's filter chips (Chrome's feed has no topics; these are Swift's own): an
        // outline and grey words, and the chosen one filled with the accent's soft colour and ticked.
        val on = Ui.accentContainer(context)
        val off = if (onPicture) Ui.color(context, R.color.home_card_bg) else Color.TRANSPARENT
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val bg = ColorStateList(states, intArrayOf(on, off))
        val fg = ColorStateList(states, intArrayOf(Ui.onAccentContainer(context), Ui.textSecondary(context)))
        val line = ColorStateList(states, intArrayOf(Color.TRANSPARENT, Ui.color(context, R.color.outline)))
        // A fill that fades in from nothing (and out to it) keeps its own colour on the way.
        val faded = if (Color.alpha(off) == 0) Tones.withAlpha(on, 0) else off
        for (t in topics) {
            chips.addView(Chip(context).apply {
                id = View.generateViewId()
                text = if (t.key == "nation") News.countryName() else t.label
                isCheckable = true
                isCheckedIconVisible = true
                checkedIcon = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_check)
                checkedIconTint = fg
                chipBackgroundColor = bg
                setTextColor(fg)
                chipStrokeColor = line
                chipStrokeWidth = Ui.dpf(context, 1f)
                chipMinHeight = Ui.dpf(context, CHIP.toFloat())
                shapeAppearanceModel = shapeAppearanceModel.withCornerSize(Ui.dpf(context, CHIP_CORNER.toFloat()))
                isChecked = t.key == topic
                // The chosen chip's colour fades in and the one left fades out, as in sheets.
                setOnCheckedChangeListener { chip, checked ->
                    ValueAnimator.ofArgb(if (checked) faded else on, if (checked) on else faded).apply {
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
                setOnClickListener {
                    if (!isChecked) isChecked = true
                    if (topic != t.key) {
                        // The tick widens the chosen chip: the row makes room smoothly.
                        android.transition.TransitionManager.beginDelayedTransition(chips, android.transition.ChangeBounds().apply {
                            duration = Motion.SHORT
                            interpolator = Motion.standard
                        })
                        topic = t.key
                        com.swiftbrowser.SwiftApp.prefs.newsTopic = t.key
                        load(switched = true)
                    }
                }
            })
        }
    }

    /**
     * The home page was opened: the kept stories at once, fresh ones when they are over an hour old.
     * 3.2.8: [keepList]: Back from a story: the list stays as it is, if there is one. [keepRows]: as
     * many rows as now are made again (a site's stories were hidden), so the place in it stays.
     */
    fun show(keepList: Boolean = false, keepRows: Boolean = false) {
        buildChips()
        this.keepList = keepList
        rowsToKeep = if (keepRows) shown.coerceAtMost(MOST_KEPT) else 0
        // Not when the news settings changed meanwhile (they clear News' memory).
        if (keepList && stories.isNotEmpty() && body.childCount > 0 && News.cached(topic) != null) return
        this.keepList = false
        load()
    }

    /** 3.2.8: the list is being read: its first stories have scrolled out of sight. */
    private fun reading(): Boolean = stories.isNotEmpty() && (keepList || (isShown && body.getLocalVisibleRect(readingRect) && readingRect.top > 0))

    private val readingRect = android.graphics.Rect()

    /** 3.2.8: see [show]: fresh stories wait for the next time the home page opens. */
    private var keepList = false
    private var rowsToKeep = 0


    /** [switched]: another topic was chosen, so its stories come in with a short fade (2.3). */
    private fun load(switched: Boolean = false) {
        if (switched) {
            keepList = false
            rowsToKeep = 0
        }
        // 3.2.5: another topic's stories: whether they are offline is told by their own refresh.
        if (switched) setOffline(false)
        val kept = News.cached(topic)
        if (kept != null) {
            showKept(kept, switched)
            return
        }
        // 3.0: the stories kept on the phone are read on the news thread; grey shapes meanwhile
        // (the stories already shown stay, unless another topic was chosen).
        if (switched || stories.isEmpty()) showSkeleton()
        val asked = topic
        News.loadKept(context, asked) { list ->
            if (asked != topic) return@loadKept
            if (list != null) {
                showKept(list, switched)
            } else {
                showSkeleton()
                refresh(force = false)
            }
        }
    }

    private fun showKept(kept: List<Story>, switched: Boolean) {
        // Opening the home page again doesn't rebuild the same rows.
        if (kept != stories || body.childCount == 0) setStories(kept, animate = switched)
        if (News.stale(topic)) refresh(force = false)
    }

    private fun showSkeleton() {
        stories = emptyList()
        body.removeAllViews()
        lastScan = Int.MIN_VALUE
        message.visibility = View.GONE
        skeleton.visibility = View.VISIBLE
    }

    /** Fetches the topic's stories again ([force]: also when they are fresh: the refresh button). */
    fun refresh(force: Boolean, done: (() -> Unit)? = null) {
        if (!force && !News.stale(topic) && stories.isNotEmpty()) {
            done?.invoke()
            return
        }
        if (refreshing) {
            done?.invoke()
            return
        }
        refreshing = true
        refreshButton.animate().rotationBy(360f).setDuration(700).setInterpolator(Motion.standard).start()
        val asked = topic
        // 3.3.0: how old the stories on show were (very old ones, kept from days ago, are replaced at once).
        val oldAge = News.age(asked) ?: Long.MAX_VALUE
        News.refresh(context, asked) { list ->
            refreshing = false
            done?.invoke()
            if (!isAttachedToWindow) return@refresh
            if (asked != topic) {
                // 3.2.8: another topic was chosen meanwhile: its turn (it stayed on grey shapes, or old stories).
                refresh(force = false)
                return@refresh
            }
            // 3.2.5: no connection, and stories kept from before on show: they stay, with "Offline" in the heading.
            val after = NewsOffline.after(list?.size, stories.size)
            setOffline(after == NewsOffline.After.KEPT_OFFLINE)
            when (after) {
                // 3.2.8: not under the finger of who is reading them, unless asked for: they show the next time.
                // 3.3.0: nor over stories already on show (a new tab's news changed under the eye, a flash):
                // they are there the next time the home page opens, made before it shows.
                NewsOffline.After.STORIES -> if (force || stories.isEmpty() || body.childCount == 0 || !isShown || (oldAge > OLD_MS && !reading())) {
                    setStories(list.orEmpty(), animate = stories.isEmpty())
                }
                NewsOffline.After.NONE_THERE -> showMessage(R.drawable.ic_info, "No stories here yet", "Try another topic, or check the address of your news sites.")
                NewsOffline.After.NOTHING_KEPT -> showMessage(R.drawable.ic_offline, "Couldn't load the news", "Check your connection, then tap refresh.")
                NewsOffline.After.KEPT_OFFLINE -> if (force) (context as? Activity)?.let { Messages.show(it, "Couldn't load the news. Check your connection.") }
            }
        }
    }

    /** 3.2.5: "Offline" in the heading, or not. */
    private fun setOffline(on: Boolean) {
        val wanted = if (on) View.VISIBLE else View.INVISIBLE
        if (offline.visibility == wanted) return
        if (on) Motion.fadeIn(offline, fromDy = 0) else offline.visibility = wanted
    }

    private fun showMessage(icon: Int, title: String, hint: String) {
        skeleton.visibility = View.GONE
        body.removeAllViews()
        lastScan = Int.MIN_VALUE
        message.removeAllViews()
        message.addView(Ui.emptyState(context, icon, title, hint).apply { setPadding(0, 0, 0, 0) })
        Motion.fadeIn(message, fromDy = 8)
    }

    private fun setStories(list: List<Story>, animate: Boolean) {
        stories = list
        ready.clear()
        readyFrom = -1
        lastScan = Int.MIN_VALUE
        skeleton.visibility = View.GONE
        message.visibility = View.GONE
        body.removeAllViews()
        lastScan = Int.MIN_VALUE
        shown = 0
        showMore()
        while (shown < minOf(rowsToKeep, stories.size)) showMore()
        rowsToKeep = 0
        keepList = false
        if (animate) Motion.stagger(body, step = 30, max = 2)
        post { checkVisible() }
    }

    private fun showMore() {
        val end = (shown + if (shown == 0) FIRST else PAGE).coerceAtMost(stories.size)
        val prebuilt = if (readyFrom == shown) ready.toList() else emptyList()
        ready.clear()
        readyFrom = -1
        for (i in shown until end) body.addView(prebuilt.getOrNull(i - shown) ?: card(i))
        shown = end
        shapeStories()
        prepareMore()
    }

    /**
     * 3.2.1: each story on show takes its share of the one card's shape: the first has the card's
     * top corners, the last its bottom ones once no more are to come (FeedShape.corners).
     */
    private fun shapeStories() {
        val count = body.childCount
        val more = shown < stories.size
        val gap = Ui.dp(context, FeedShape.GAP)
        for (i in 0 until count) {
            val row = body.getChildAt(i) as? StoryView ?: continue
            row.shape(FeedShape.corners(i, count, more))
            val lp = row.layoutParams as LayoutParams
            val above = if (i == 0) 0 else gap
            if (lp.topMargin != above) {
                lp.topMargin = above
                row.layoutParams = lp
            }
        }
    }

    /**
     * The next rows, built ahead one at a time while the phone has nothing else to do (2.6), so
     * reaching the end of the news doesn't stop the scroll to build them all at once.
     */
    private val ready = ArrayList<View>()
    private var readyFrom = -1

    private fun prepareMore() {
        if (shown >= stories.size) return
        readyFrom = shown
        ready.clear()
        val list = stories
        android.os.Looper.myQueue().addIdleHandler {
            val next = readyFrom + ready.size
            if (stories !== list || readyFrom != shown || !isAttachedToWindow || next >= (shown + PAGE).coerceAtMost(stories.size)) {
                return@addIdleHandler false
            }
            ready += card(next)
            true
        }
    }

    /** Where the last look at the rows was made from: small scrolls don't look again (2.6). */
    private var lastScan = Int.MIN_VALUE

    private val visible = android.graphics.Rect()

    /** Loads pictures and more rows for what can be seen now (the home page scrolled or changed). */
    fun checkVisible() {
        if (visibility == View.VISIBLE && getLocalVisibleRect(visible)) onScrolled(visible.bottom, visible.top)
    }

    /** The home page went out of sight: its pictures are let go (recent ones stay in PreviewLoader's small cache). */
    fun releasePictures() {
        for (i in 0 until body.childCount) (body.getChildAt(i) as? StoryView)?.let { release(it) }
        lastScan = Int.MIN_VALUE
    }

    private fun release(row: StoryView) {
        val picture = row.picture ?: return
        val image = row.story.image ?: return
        if (row.waiting != null) return
        picture.setImageDrawable(null)
        PictureLoading.stop(picture)
        row.waiting = image
    }

    /**
     * The home page scrolled: [visibleBottom] is how far down this section can be seen (px from
     * its top). Pictures load for rows coming into view, and more rows are added near the end.
     */
    fun onScrolled(visibleBottom: Int, visibleTop: Int = 0) {
        if (shown < stories.size && visibleBottom > body.top + body.height - Ui.dp(context, 600)) {
            showMore()
            lastScan = Int.MIN_VALUE
        }
        // Every scroll frame comes here: the rows are looked at again only after 48 dp of scrolling.
        if (lastScan != Int.MIN_VALUE && kotlin.math.abs(visibleBottom - lastScan) < Ui.dp(context, 48)) return
        lastScan = visibleBottom
        val limit = visibleBottom + Ui.dp(context, 300)
        // Pictures far out of sight (2.3) are let go, so a long scroll down the news doesn't keep them all.
        val far = Ui.dp(context, 1600)
        for (i in 0 until body.childCount) {
            val row = body.getChildAt(i) as? StoryView ?: continue
            val top = body.top + row.top
            if (top + row.height < visibleTop - far || top > visibleBottom + far) {
                release(row)
                continue
            }
            if (top > limit) continue
            val pending = row.waiting ?: continue
            val picture = row.picture ?: continue
            row.waiting = null
            // 3.0.11: the grey box pulses softly while its picture loads (PictureLoading), and stops when
            // none comes; a picture for a row let go meanwhile (scrolled far away) isn't put in.
            // 3.2.5: kept as shown, for the news without a connection (NewsOffline).
            val saver = DataSaver.active
            val coming = PreviewLoader.load(context as Activity, pending, row.pictureHeight, row.pictureWidth, keepIn = News.picturesDir(context), onNone = {
                PictureLoading.stop(picture)
                // 3.2.3: none came: the story shows as text only, without a grey block where its picture was.
                // 3.2.5: for the rest of the run only when it failed, not when Data saver kept it off the network.
                if (NewsOffline.countsAsFailed(saver)) noPictures += pending
                if (row.picture === picture) dropPicture(row)
            }) { bmp ->
                PictureLoading.stop(picture)
                if (row.waiting != null) return@load
                picture.setImageBitmap(bmp)
                picture.alpha = 0f
                picture.animate().alpha(1f).setDuration(Motion.NORMAL).start()
            }
            if (coming) PictureLoading.start(picture)
        }
    }

    private val spot = IntArray(2)

    /**
     * 3.2.3: [row]'s picture didn't come: its picture area goes. On screen it folds away (the grey box
     * pulsed meanwhile, so nothing jumps while it loads); out of sight it goes at once, and when it
     * was above what is on screen, the page scrolls by as much, so what is read doesn't move.
     */
    private fun dropPicture(row: StoryView) {
        var p = parent
        while (p != null && p !is android.widget.ScrollView) p = p.parent
        val scroller = p as? android.widget.ScrollView
        val above = scroller != null && row.isLaidOut && run {
            row.getLocationInWindow(spot)
            val top = spot[1]
            scroller.getLocationInWindow(spot)
            top < spot[1]
        }
        if (!above && row.isShown && Motion.enabled(context)) {
            row.foldPicture()
            return
        }
        val before = row.height
        row.removePicture()
        if (above && scroller != null) row.doOnPreDraw { scroller.scrollBy(0, row.height - before) }
    }

    /** The story at [index] as its part of the card; its picture across it or small beside the headline, as FeedShape says. */
    private fun card(index: Int): StoryView {
        val s = stories[index]
        // No pictures on mobile data with Data saver on (3.2.5: except ones kept on the phone, as they
        // would be shown here). 3.2.3: nor ones that didn't come before (text only).
        val image = s.image
        val pictures = NewsOffline.showPicture(image != null, image != null && image in noPictures, DataSaver.active) {
            val large = FeedShape.large(index, true)
            val h = if (large) cardPictureSize else thumbSize
            val w = if (large) cardPictureWidth else thumbSize
            image != null && java.io.File(News.picturesDir(context), NewsOffline.pictureName(image, w, h)).isFile
        }
        return StoryView(context, s, pictures, FeedShape.large(index, pictures)).also { bindIcon(it) }
    }

    /**
     * 3.2.1: one story, as Chrome's feed shows it. [large]: its picture across the card, the
     * headline under it; otherwise the headline with a small picture at its end ([pictures]), or
     * alone. Under them one line: the site's round icon and name, when it was written, and at the
     * end a share button and a ⋮ button.
     */
    private inner class StoryView(ctx: Context, val story: Story, pictures: Boolean, large: Boolean) : LinearLayout(ctx) {
        /** The story's picture; null when it has none (or none are shown). */
        var picture: ImageView? = null
            private set

        /** The size its picture is decoded to (px). */
        val pictureHeight = if (large) cardPictureSize else thumbSize
        val pictureWidth = if (large) cardPictureWidth else thumbSize

        /** The picture's address while the picture isn't in its place: not asked for yet, or let go far out of sight. */
        var waiting: String? = null

        /** The site's icon (a globe until it comes). */
        val siteIcon: ImageView = FixedImage(ctx)
        private val corners = StoryShape(Ui.dpf(ctx, Ui.R_LARGE.toFloat()))

        /** 3.2.1: Chrome's headline: 20 sp in the regular weight, three lines at most. */
        private val headline = Ui.text(ctx, Ui.Type.SUBTITLE, story.title, lines = 3).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, HEADLINE_SP)
        }

        init {
            orientation = VERTICAL
            setBackgroundColor(Ui.color(ctx, R.color.home_card_bg))
            // Only the touch ripple: the stories are pieces of one card, which would come apart if one shrank.
            foreground = Ui.ripple(ctx, null, 0)
            // Its picture, its ripple and itself keep inside its share of the card's rounded corners.
            outlineProvider = corners
            clipToOutline = true
            setPadding(0, 0, 0, Ui.dp(ctx, STORY_BOTTOM))
            contentDescription = "${story.title}. ${story.source}"
            setOnClickListener { listener.onStoryClicked(story) }
            setOnLongClickListener {
                Haptics.hold(this)
                listener.onStoryLongClicked(story)
                true
            }
            val side = Ui.dp(ctx, STORY_SIDE)
            val image = story.image.takeIf { pictures }
            // 3.0.11: a little lighter than the card in the dark look, so the picture's loading pulse shows
            // (the skeleton grey is nearly the dark card's own colour).
            val grey = Ui.color(ctx, R.color.skeleton)
            val box = if (Palette.isNight(ctx)) androidx.core.graphics.ColorUtils.blendARGB(grey, Ui.text(ctx), 0.14f) else grey
            when {
                image != null && large -> {
                    val wide = WidePicture(ctx).apply { setBackgroundColor(box) }
                    picture = wide
                    addView(wide, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    addView(headline, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        setMargins(side, Ui.dp(ctx, PICTURE_BELOW), side, 0)
                    })
                }
                image != null -> {
                    val small = FixedImage(ctx).apply {
                        background = Ui.shape(ctx, box, Ui.R_SMALL)
                        clipToOutline = true
                    }
                    picture = small
                    addView(LinearLayout(ctx).apply {
                        orientation = HORIZONTAL
                        isBaselineAligned = false
                        setPadding(side, Ui.dp(ctx, STORY_TOP), side, 0)
                        addView(headline, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                        addView(small, LayoutParams(thumbSize, thumbSize).apply { marginStart = Ui.dp(ctx, THUMB_GAP) })
                    })
                }
                else -> addView(headline, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(side, Ui.dp(ctx, STORY_TOP), side, 0)
                })
            }
            picture?.let {
                it.scaleType = ImageView.ScaleType.CENTER_CROP
                it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                // 3.0.5: a little dimmer in the dark look.
                SoftPictures.apply(it)
                val kept = image?.let { url -> PreviewLoader.cached(url, pictureHeight, pictureWidth) }
                if (kept != null) it.setImageBitmap(kept) else waiting = image
            }
            // 3.2.4: BUTTON_HEIGHT at least (its buttons), taller with large text.
            addView(sourceLine(ctx), LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(ctx, SOURCE_ABOVE)
            })
        }

        /** Which of the card's corners are this story's (RowCorners): asked again and again costs nothing while they stay. */
        fun shape(kind: Int) {
            if (corners.kind == kind) return
            corners.kind = kind
            invalidateOutline()
        }

        /**
         * 3.2.3: its picture area goes, at once: the story shows as one without a picture (the
         * headline as far under the story's top as such a story's).
         */
        fun removePicture() {
            val p = picture ?: return
            picture = null
            waiting = null
            p.animate().cancel()
            (p.parent as? ViewGroup)?.removeView(p)
            if (p is WidePicture) {
                val lp = headline.layoutParams as MarginLayoutParams
                lp.topMargin = Ui.dp(context, STORY_TOP)
                headline.layoutParams = lp
            }
        }

        /**
         * 3.2.3: its picture area folds away while on screen: a picture across the card closes its
         * height (the headline settling to its place without one); a small one beside the headline fades.
         */
        fun foldPicture() {
            val p = picture ?: return
            if (p !is WidePicture) {
                Motion.anim(p, Motion.SHORT, Motion.exit).alpha(0f).withEndAction { if (picture === p) removePicture() }.start()
                return
            }
            val lp = headline.layoutParams as MarginLayoutParams
            val from = lp.topMargin
            val to = Ui.dp(context, STORY_TOP)
            ValueAnimator.ofFloat(1f, 0f).apply {
                duration = Motion.EXPAND
                interpolator = Motion.standard
                addUpdateListener {
                    val f = it.animatedValue as Float
                    p.shown = f
                    p.alpha = f
                    lp.topMargin = (to + (from - to) * f).toInt()
                    headline.layoutParams = lp
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (picture === p) removePicture()
                    }
                })
                start()
            }
        }

        private fun sourceLine(ctx: Context): View = LinearLayout(ctx).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(Ui.dp(ctx, SOURCE_START), 0, 0, 0)
            siteIcon.setImageDrawable(Ui.icon(ctx, R.drawable.ic_globe, Ui.textSecondary(ctx)))
            siteIcon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            // Round, as Chrome shows a site's icon here.
            siteIcon.outlineProvider = ROUND
            siteIcon.clipToOutline = true
            // 3.0.5: the site's icon when it comes, a little dimmer in the dark look.
            SoftPictures.apply(siteIcon)
            addView(siteIcon, LayoutParams(Ui.dp(ctx, SOURCE_ICON), Ui.dp(ctx, SOURCE_ICON)))
            addView(Ui.text(ctx, Ui.Type.LABEL, source(ctx), lines = 1), LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(ctx, SOURCE_GAP)
            })
            addView(button(ctx, R.drawable.ic_share, "Share") { listener.onStoryShare(story) })
            addView(button(ctx, R.drawable.ic_more, "More options") { listener.onStoryMenu(story, it) })
        }

        /** "The Guardian · 1 hr ago": the site's name as it stands, when the story was written in grey after it. */
        private fun source(ctx: Context): CharSequence {
            if (story.time <= 0) return story.source
            val ago = DateUtils.getRelativeTimeSpanString(story.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
            val from = story.source.length
            return SpannableString("${story.source} · $ago").apply {
                setSpan(ForegroundColorSpan(Ui.textSecondary(ctx)), from, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(TypefaceSpan(Ui.typeface(Ui.Type.BODY_SECONDARY)), from, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }

        /** One of the line's two buttons: 44 by 36 dp to touch, as Chrome's, around an 18 dp icon. */
        private fun button(ctx: Context, icon: Int, label: String, onClick: (View) -> Unit): View = ImageView(ctx).apply {
            setImageDrawable(Ui.icon(ctx, icon, Ui.textSecondary(ctx)))
            val x = Ui.dp(ctx, (BUTTON_WIDTH - BUTTON_ICON) / 2)
            val y = Ui.dp(ctx, (BUTTON_HEIGHT - BUTTON_ICON) / 2)
            setPadding(x, y, x, y)
            background = Ui.rippleBorderless(ctx)
            contentDescription = label
            layoutParams = LayoutParams(Ui.dp(ctx, BUTTON_WIDTH), Ui.dp(ctx, BUTTON_HEIGHT))
            setOnClickListener { onClick(it) }
            Ui.pressable(this, Motion.PRESS_ICON, morph = false)
        }
    }

    /**
     * 3.2.1: a story's share of the card's rounded shape, by where it stands ([kind], RowCorners).
     * A rounded box taller than the story by the corner leaves only its top corners (or only its
     * bottom ones) in sight, which every Android version can cut a view to.
     */
    private class StoryShape(private val radius: Float) : ViewOutlineProvider() {
        var kind = RowCorners.SINGLE

        override fun getOutline(view: View, outline: Outline) {
            val past = kotlin.math.ceil(radius).toInt()
            when (kind) {
                RowCorners.SINGLE -> outline.setRoundRect(0, 0, view.width, view.height, radius)
                RowCorners.FIRST -> outline.setRoundRect(0, 0, view.width, view.height + past, radius)
                RowCorners.LAST -> outline.setRoundRect(0, -past, view.width, view.height, radius)
                else -> outline.setRect(0, 0, view.width, view.height)
            }
        }
    }

    /**
     * A picture or icon whose size never depends on what it shows (3.0): a picture arriving only
     * redraws it. Before, each one (an icon, then a picture, in every row) had the whole home page,
     * hundreds of views with the news, measured again.
     */
    private open class FixedImage(ctx: Context) : ImageView(ctx) {
        private var settingImage = false

        override fun setImageDrawable(drawable: android.graphics.drawable.Drawable?) {
            settingImage = true
            try {
                super.setImageDrawable(drawable)
            } finally {
                settingImage = false
            }
        }

        override fun requestLayout() {
            if (!settingImage) super.requestLayout()
        }
    }

    /** A picture as wide as its card and 16:9 high. */
    private class WidePicture(ctx: Context) : FixedImage(ctx) {
        /** 3.2.3: how much of its height shows (1 whole), while it folds away after no picture came. */
        var shown = 1f
            set(v) {
                field = v
                requestLayout()
            }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            setMeasuredDimension(w, (w * 9 / 16 * shown).toInt())
        }
    }

    private fun bindIcon(row: StoryView) {
        val s = row.story
        val site = s.sourceUrl ?: s.url
        Favicons.load(site) { bmp ->
            if (bmp != null) {
                row.siteIcon.imageTintList = null
                row.siteIcon.setImageBitmap(bmp)
            } else if (s.sourceUrl != null && !DataSaver.active && askedIcons.add(Favicons.key(s.sourceUrl) ?: return@load)) {
                // Fetched once and kept (Favicons), like the icons of visited sites.
                Favicons.onPageIcon(s.sourceUrl, null)
            }
        }
    }
}

/** 3.2.1: a round outline, to cut a small picture (a site's icon) to a circle. */
private val ROUND = object : ViewOutlineProvider() {
    override fun getOutline(view: View, outline: Outline) = outline.setOval(0, 0, view.width, view.height)
}

/**
 * 3.2.1: how the stories of the news stand together, as in Chrome's feed. Plain rules, so they are
 * tested on the PC (FeedShapeTest).
 */
internal object FeedShape {
    /**
     * The room between two stories (dp): none. Chrome's feed is one card: its first story has the
     * card's top corners and the next follows straight under it, with no page showing between (in
     * Chrome 158 a story's last line runs on into the next story's picture). With a gap here every
     * story is a rounded card of its own.
     */
    const val GAP = 0

    /** Of the stories with a picture, the second has it across the card, and every third after it; the others have a small one. */
    const val LARGE_FIRST = 1
    const val LARGE_EVERY = 3

    /**
     * Which of the card's corners the story at [index] of [count] on show has (RowCorners): the
     * first the top ones, the last the bottom ones, unless [more] stories are still to come under
     * it; one alone, or each when they stand [gap] dp apart, all four.
     */
    fun corners(index: Int, count: Int, more: Boolean = false, gap: Int = GAP): Int =
        if (gap > 0) RowCorners.SINGLE else RowCorners.of(index == 0, index == count - 1 && !more)

    /** Whether the story at [index] shows its picture across the card (never without a picture). */
    fun large(index: Int, hasPicture: Boolean): Boolean = hasPicture && index % LARGE_EVERY == LARGE_FIRST
}

/**
 * 3.2.1: grey shapes where the news is about to appear, in the stories' own card: a story with its
 * small picture beside the headline ([smallDp] high), then one with its picture across the card, so
 * the page keeps its shape when the stories arrive. The shapes pulse softly; the card behind them
 * stays still.
 */
@SuppressLint("ViewConstructor")
private class NewsSkeleton(context: Context, private val smallDp: Int) : FrameLayout(context) {
    private val shapes = Shapes(context)
    private var pulse: ObjectAnimator? = null

    init {
        background = Ui.shape(context, Ui.color(context, R.color.home_card_bg), Ui.R_LARGE)
        clipToOutline = true
        addView(shapes, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private inner class Shapes(ctx: Context) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.color(ctx, R.color.skeleton) }
        private val rect = RectF()
        private val d = resources.displayMetrics.density

        // A flat shape's fading needs no picture of itself first (a slow graphics chip).
        override fun hasOverlappingRendering() = false

        private fun pictureHeight(width: Int) = width * 9f / 16f

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            setMeasuredDimension(w, ((smallDp + UNDER_PICTURE_DP) * d + pictureHeight(w)).toInt())
        }

        private fun bar(canvas: Canvas, left: Float, top: Float, right: Float, height: Float) {
            val r = Ui.R_XSMALL * d
            rect.set(left, top, right, top + height)
            canvas.drawRoundRect(rect, r, r, paint)
        }

        /** The line under a headline, its top at [top]: the site's round icon and its name. */
        private fun source(canvas: Canvas, top: Float) {
            val side = SIDE_DP * d
            canvas.drawCircle(side + 10 * d, top + 18 * d, 9 * d, paint)
            bar(canvas, side + 28 * d, top + 12 * d, side + 128 * d, 12 * d)
        }

        override fun onDraw(canvas: Canvas) {
            val side = SIDE_DP * d
            val w = width.toFloat()
            // A story with a small picture: three lines of headline, the picture at their end.
            val thumb = 72 * d
            val textEnd = w - side - thumb - side
            var y = 20 * d
            for (line in 0 until 3) bar(canvas, side, y + 5 * d + line * 25 * d, if (line == 2) side + (textEnd - side) * 0.6f else textEnd, 14 * d)
            val small = Ui.R_SMALL * d
            rect.set(w - side - thumb, y, w - side, y + thumb)
            canvas.drawRoundRect(rect, small, small, paint)
            source(canvas, y + thumb + 16 * d)
            // One with its picture across the card, and two lines of headline under it.
            y = smallDp * d
            val picture = pictureHeight(width)
            rect.set(0f, y, w, y + picture)
            canvas.drawRect(rect, paint)
            y += picture + 16 * d
            bar(canvas, side, y + 5 * d, w - side, 14 * d)
            bar(canvas, side, y + 30 * d, side + (w - 2 * side) * 0.7f, 14 * d)
            source(canvas, y + 50 * d + 16 * d)
        }
    }

    private companion object {
        const val SIDE_DP = 16

        /** Under the second story's picture: the room above its headline, two lines, the line with its site, the room under it (dp). */
        const val UNDER_PICTURE_DP = 16 + 50 + 16 + 36 + 20
    }

    /** Pulses only while it can be seen (2.6): hidden, or with Swift in the background, it costs nothing. */
    private fun syncPulse() {
        val on = isAttachedToWindow && isShown && windowVisibility == VISIBLE && Motion.enabled(context)
        if (on && pulse == null) {
            pulse = ObjectAnimator.ofFloat(shapes, View.ALPHA, 1f, 0.45f).apply {
                duration = 800
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                start()
            }
        } else if (!on && pulse != null) {
            pulse?.cancel()
            pulse = null
            shapes.alpha = 1f
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncPulse()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncPulse()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncPulse()
    }

    override fun onDetachedFromWindow() {
        pulse?.cancel()
        pulse = null
        super.onDetachedFromWindow()
    }
}
