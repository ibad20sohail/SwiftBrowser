package com.swiftbrowser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import android.view.View
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import com.swiftbrowser.R

/**
 * Swift for Android 10: the Floating look (the look picked from three, with logo 2B). Bars, menus,
 * sheets and dialogs float over the page with big round corners and soft violet shadows; Swift's
 * own pages sit on a soft gradient from the accent to coral, with white cards on it.
 *
 * Frosted (see-through and blurred) only where Android can really blur what is behind (sheets and
 * dialogs, Android 12 and later, not in battery saver); elsewhere surfaces stay solid, so text on
 * them stays readable over busy pages. Colours come from the chosen ones (Palette), so another accent
 * or background keeps the look.
 */
object Floating {
    /** The look's second colour (with the accent): coral. */
    const val CORAL = 0xFFFF7A59.toInt()
    private const val CORAL_NIGHT = 0xFFFF9A7E.toInt()

    /** Colours for icons on Swift's own lists and menus (Settings' rows, the menu's buttons), as in the look's pictures. */
    val ICON_COLOURS = intArrayOf(
        0xFF5B4BF5.toInt(), 0xFFFF7A59.toInt(), 0xFF2DB37E.toInt(), 0xFFE5484D.toInt(), 0xFFF5A524.toInt(), 0xFF8E4EC6.toInt(),
        0xFF0091FF.toInt(), 0xFF12A594.toInt(), 0xFF3E63DD.toInt(), 0xFFD6409F.toInt(), 0xFF6E6E8A.toInt(), 0xFFF76B15.toInt(),
    )

    /** The corner of floating bars, sheets and dialogs (dp). */
    const val PANEL_RADIUS = 30

    /** How far floating things keep from the screen's edges (dp). */
    const val EDGE = 10

    fun coral(ctx: Context): Int = if (Palette.isNight(ctx)) CORAL_NIGHT else CORAL

    fun accent(ctx: Context): Int = Palette.color(ctx, Looks.accent.primary)

    /** An icon's colour from [ICON_COLOURS]: the same one for the same [key] every time. */
    fun iconColour(key: Any): Int = ICON_COLOURS[Math.floorMod(key.hashCode(), ICON_COLOURS.size)]

    /** Whether Android blurs what is behind a window now (Android 12 and later, and not saving battery). */
    fun canBlur(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        val wm = ctx.getSystemService(WindowManager::class.java) ?: return false
        if (!wm.isCrossWindowBlurEnabled) return false
        val power = ctx.getSystemService(PowerManager::class.java)
        return power?.isPowerSaveMode != true
    }

    /** A sheet's or dialog's window: what is behind it blurred where Android can, so the frosted panel reads. */
    fun blurBehind(window: Window?, ctx: Context) {
        if (window == null || !canBlur(ctx)) return
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes = window.attributes.apply { blurBehindRadius = Ui.dp(ctx, 28) }
    }

    /** The fill of a floating panel: [base] see-through where it is blurred behind, solid elsewhere. */
    fun panelFill(ctx: Context, base: Int, frosted: Boolean): Int =
        if (frosted) androidx.core.graphics.ColorUtils.setAlphaComponent(base, if (Palette.isNight(ctx)) 0xD8 else 0xE0) else base

    /** A floating panel's background: [radius] dp corners, its fill and a hairline edge of light. */
    fun panel(ctx: Context, base: Int, radius: Int = PANEL_RADIUS, frosted: Boolean = false, edge: Int? = null): GradientDrawable = GradientDrawable().apply {
        cornerRadius = Ui.dpf(ctx, radius.toFloat())
        setColor(panelFill(ctx, base, frosted))
        setStroke(Ui.dp(ctx, 1).coerceAtLeast(1), edge ?: edgeLine(ctx))
    }

    /** The light edge of floating panels. */
    fun edgeLine(ctx: Context): Int = if (Palette.isNight(ctx)) 0x1AFFFFFF else 0xE6FFFFFF.toInt()

    /** A soft shadow under [v] ([dp] high), tinted with the accent, following its rounded background. */
    fun shadow(v: View, dp: Float) {
        v.elevation = Ui.dpf(v.context, dp)
        v.outlineProvider = ViewOutlineProvider.BACKGROUND
        val tint = Tones.mix(accent(v.context), Color.BLACK, 0.55)
        v.outlineSpotShadowColor = tint
        v.outlineAmbientShadowColor = tint
    }

    /** Clips [v] to a rounded outline of [radius] dp (its children too). */
    fun clip(v: View, radius: Int) {
        val r = Ui.dpf(v.context, radius.toFloat())
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, r)
        }
        v.clipToOutline = true
    }

    /** The accent's gradient, toward coral: the menu button, switches that are on, the loading line. */
    fun accentGradient(ctx: Context, orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR): GradientDrawable {
        val a = accent(ctx)
        return GradientDrawable(orientation, intArrayOf(a, Tones.mix(a, coral(ctx), 0.3)))
    }

    /** The soft gradient behind Swift's own pages (Settings, lists, the tabs): accent light, then coral light. */
    fun backdropColours(ctx: Context): IntArray {
        val a = accent(ctx)
        val c = coral(ctx)
        return if (Palette.isNight(ctx)) {
            val base = Palette.color(ctx, R.color.page_bg)
            intArrayOf(Tones.mix(base, a, 0.12), Tones.mix(base, a, 0.07), Tones.mix(base, c, 0.10))
        } else {
            intArrayOf(Tones.mix(Color.WHITE, a, 0.14), Tones.mix(Color.WHITE, a, 0.06), Tones.mix(Color.WHITE, c, 0.14))
        }
    }

    fun backdrop(ctx: Context): Drawable = GradientDrawable(GradientDrawable.Orientation.TL_BR, backdropColours(ctx))
}
