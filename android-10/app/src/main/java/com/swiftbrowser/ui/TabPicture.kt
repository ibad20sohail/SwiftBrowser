package com.swiftbrowser.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.util.AttributeSet
import android.widget.ImageView

/**
 * 3.2.0: a page's picture in the tab grid, as Chrome's cards have it: the top of the page, as wide
 * as its box (its bottom cut off; a picture too short for that fills the box and has its sides cut
 * off instead), in a shape whose corners can differ: a card's picture has smaller corners at its
 * top than at its bottom, where they follow the card's own. The picture is the shape's own paint, so
 * nothing has to be cut out to round it: cheap on a modest graphics chip, also while the grid scrolls.
 *
 * It is also the picture that moves between a page and its card as the grid opens and closes
 * ([place]): then it fills the whole grid and draws where it is told, frame after frame, with
 * nothing laid out in between.
 *
 * What isn't a picture (a new tab's mark) is drawn as any ImageView draws it, over [fill].
 */
class TabPicture @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ImageView(context, attrs) {
    /** Its corners (px), two numbers each, clockwise from the top left. */
    private val radii = FloatArray(8)
    private val box = RectF()
    private val shape = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val picturePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fit = Matrix()
    private var shader: BitmapShader? = null
    private var shaderOf: Bitmap? = null

    /** It draws where [place] said, not in its own whole box. */
    private var placed = false
    private var zoom = 1f

    /** The colour of its shape under the picture and where the picture doesn't reach; 0 for none. */
    var fill = 0
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    init {
        // For a mark that isn't a picture: in the middle, at its own size.
        scaleType = ScaleType.CENTER_INSIDE
    }

    /** Its corners (px), clockwise from the top left. */
    fun corners(topLeft: Float, topRight: Float, bottomRight: Float, bottomLeft: Float) {
        if (radii[0] == topLeft && radii[2] == topRight && radii[4] == bottomRight && radii[6] == bottomLeft) return
        radii[0] = topLeft
        radii[1] = topLeft
        radii[2] = topRight
        radii[3] = topRight
        radii[4] = bottomRight
        radii[5] = bottomRight
        radii[6] = bottomLeft
        radii[7] = bottomLeft
        outline()
        invalidate()
    }

    /** The corners at its top and at its bottom (px). */
    fun corners(top: Float, bottom: Float) = corners(top, top, bottom, bottom)

    /** The moving picture: drawn at [spot] (in this view's own coordinates) from now on. */
    fun place(spot: PageZoom.Spot) {
        placed = true
        box.set(spot.left, spot.top, spot.right, spot.bottom)
        zoom = spot.zoom
        radii[0] = spot.cornerTop
        radii[1] = spot.cornerTop
        radii[2] = spot.cornerTop
        radii[3] = spot.cornerTop
        radii[4] = spot.cornerBottom
        radii[5] = spot.cornerBottom
        radii[6] = spot.cornerBottom
        radii[7] = spot.cornerBottom
        outline()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (placed) return
        box.set(0f, 0f, w.toFloat(), h.toFloat())
        outline()
    }

    private fun outline() {
        shape.rewind()
        shape.addRoundRect(box, radii, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        if (box.isEmpty) return
        if (fill != 0) {
            fillPaint.color = fill
            canvas.drawPath(shape, fillPaint)
        }
        val picture = (drawable as? BitmapDrawable)?.bitmap
        if (picture == null || picture.isRecycled || picture.width <= 0 || picture.height <= 0) {
            shader = null
            shaderOf = null
            super.onDraw(canvas)
            return
        }
        val paint = shader?.takeIf { shaderOf === picture }
            ?: BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                shader = it
                shaderOf = picture
            }
        val across = box.width() / picture.width
        // In its own box it fills it; on its way between page and card it is as big as it is told.
        val scale = if (placed) across * zoom else maxOf(across, box.height() / picture.height)
        fit.setScale(scale, scale)
        fit.postTranslate(box.left + (box.width() - picture.width * scale) / 2f, box.top)
        paint.setLocalMatrix(fit)
        picturePaint.shader = paint
        // A little dimmer in the dark look (SoftPictures sets it, as on any ImageView).
        picturePaint.alpha = imageAlpha
        val reach = box.top + picture.height * scale
        if (reach < box.bottom) {
            // The picture ends before its box does: its last row isn't smeared down the rest of it.
            val saved = canvas.save()
            canvas.clipRect(box.left, box.top, box.right, reach)
            canvas.drawPath(shape, picturePaint)
            canvas.restoreToCount(saved)
        } else {
            canvas.drawPath(shape, picturePaint)
        }
    }

    // A flat shape: fading it needs no picture of itself first (a slow graphics chip).
    override fun hasOverlappingRendering() = false
}
