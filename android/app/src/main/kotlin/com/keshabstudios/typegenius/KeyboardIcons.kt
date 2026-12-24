package com.keshabstudios.typegenius

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.inputmethod.EditorInfo
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Original lightweight Canvas-drawn geometric icons for TypeGenius AI.
 * Crisp at every Android density, zero bitmap allocations, zero external assets,
 * and zero proprietary Google icons.
 *
 * Every glyph is drawn inside a 24x24 virtual grid mapped onto the smaller
 * side of [Drawable.getBounds], so all icons share one optical size, one
 * stroke weight and the same visual density. [VectorGlyphDrawable] owns a
 * single reusable [Path] and scratch [RectF] and the glyph drawers use only
 * primitive arithmetic, so `draw()` never allocates.
 */
class VectorGlyphDrawable(
    private val tintColor: Int,
    private val drawer: (Canvas, RectF, Paint, Paint, Path) -> Unit,
) : Drawable() {

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = tintColor
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = tintColor
    }
    private val box = RectF()
    private val scratchPath = Path()
    private var alphaValue = 255
    private var colorFilter: ColorFilter? = null

    override fun draw(canvas: Canvas) {
        val b = bounds
        val size = min(b.width(), b.height()).toFloat()
        if (size <= 0f) return
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val half = size / 2f
        box.set(cx - half, cy - half, cx + half, cy + half)
        strokePaint.color = tintColor
        strokePaint.alpha = alphaValue
        strokePaint.strokeWidth = (size * STROKE_RATIO).coerceAtLeast(MIN_STROKE_PX)
        strokePaint.colorFilter = colorFilter
        fillPaint.color = tintColor
        fillPaint.alpha = alphaValue
        fillPaint.colorFilter = colorFilter
        scratchPath.rewind()
        drawer(canvas, box, strokePaint, fillPaint, scratchPath)
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun getAlpha(): Int = alphaValue

    override fun setColorFilter(colorFilter: ColorFilter?) {
        this.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        /** One stroke weight for every glyph: ~1.9dp at a 22dp icon box. */
        const val STROKE_RATIO = 0.086f
        const val MIN_STROKE_PX = 1.2f
    }
}

object KeyboardIcons {

    /** Normalized 24x24 grid coordinate -> absolute x inside the icon box. */
    private fun gx(r: RectF, v: Float): Float = r.left + r.width() * (v / 24f)

    /** Normalized 24x24 grid coordinate -> absolute y inside the icon box. */
    private fun gy(r: RectF, v: Float): Float = r.top + r.height() * (v / 24f)

    private fun rad(r: RectF, v: Float): Float = r.width() * (v / 24f)

    private fun box(r: RectF, l: Float, t: Float, ri: Float, b: Float): RectF =
        RectF(gx(r, l), gy(r, t), gx(r, ri), gy(r, b))

    /** Twin 4-point sparkle representing TypeGenius AI Magic. */
    fun aiSparkle(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, _, fill, p ->
        // Main star.
        var cx = gx(r, 10.4f)
        var cy = gy(r, 13.0f)
        var big = rad(r, 8.2f)
        var inner = big * 0.30f
        p.moveTo(cx, cy - big)
        p.quadTo(cx + inner, cy - inner, cx + big, cy)
        p.quadTo(cx + inner, cy + inner, cx, cy + big)
        p.quadTo(cx - inner, cy + inner, cx - big, cy)
        p.quadTo(cx - inner, cy - inner, cx, cy - big)
        p.close()
        c.drawPath(p, fill)
        // Companion star.
        p.rewind()
        cx = gx(r, 18.6f)
        cy = gy(r, 5.9f)
        big = rad(r, 3.7f)
        inner = big * 0.30f
        p.moveTo(cx, cy - big)
        p.quadTo(cx + inner, cy - inner, cx + big, cy)
        p.quadTo(cx + inner, cy + inner, cx, cy + big)
        p.quadTo(cx - inner, cy + inner, cx - big, cy)
        p.quadTo(cx - inner, cy - inner, cx, cy - big)
        p.close()
        c.drawPath(p, fill)
    }

    fun emoji(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, fill, p ->
        val cx = gx(r, 12f)
        val cy = gy(r, 12f)
        val radius = rad(r, 8.4f)
        c.drawCircle(cx, cy, radius, stroke)
        val eyeR = rad(r, 1.15f)
        c.drawCircle(gx(r, 8.9f), gy(r, 10.0f), eyeR, fill)
        c.drawCircle(gx(r, 15.1f), gy(r, 10.0f), eyeR, fill)
        p.rewind()
        val smile = box(r, 7.4f, 8.6f, 16.6f, 15.8f)
        c.drawArc(smile, 24f, 132f, false, stroke)
    }

    fun clipboard(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        val body = box(r, 4.8f, 4.6f, 19.2f, 21.2f)
        c.drawRoundRect(body, rad(r, 2.2f), rad(r, 2.2f), stroke)
        val clip = box(r, 8.6f, 2.6f, 15.4f, 6.6f)
        c.drawRoundRect(clip, rad(r, 1.4f), rad(r, 1.4f), stroke)
        c.drawLine(gx(r, 8.4f), gy(r, 11.6f), gx(r, 15.6f), gy(r, 11.6f), stroke)
        c.drawLine(gx(r, 8.4f), gy(r, 15.6f), gx(r, 13.4f), gy(r, 15.6f), stroke)
    }

    fun moreGrid(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, _, fill, _ ->
        val sq = rad(r, 5.0f)
        val corner = rad(r, 1.4f)
        val start = 4.4f
        val step = 10.2f
        for (ix in 0..1) {
            for (iy in 0..1) {
                val left = gx(r, start + ix * step)
                val top = gy(r, start + iy * step)
                val rect = RectF(left, top, left + sq, top + sq)
                c.drawRoundRect(rect, corner, corner, fill)
            }
        }
    }

    fun mic(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, fill, _ ->
        val capsule = box(r, 8.9f, 3.2f, 15.1f, 13.4f)
        val capR = capsule.width() / 2f
        c.drawRoundRect(capsule, capR, capR, fill)
        val cradle = box(r, 5.4f, 6.6f, 18.6f, 16.6f)
        c.drawArc(cradle, 0f, 180f, false, stroke)
        c.drawLine(gx(r, 12f), gy(r, 16.6f), gx(r, 12f), gy(r, 20.4f), stroke)
        c.drawLine(gx(r, 8.2f), gy(r, 20.4f), gx(r, 15.8f), gy(r, 20.4f), stroke)
    }

    fun chevronLeft(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, p ->
        p.moveTo(gx(r, 14.6f), gy(r, 5.4f))
        p.lineTo(gx(r, 9.4f), gy(r, 12f))
        p.lineTo(gx(r, 14.6f), gy(r, 18.6f))
        c.drawPath(p, stroke)
    }

    fun chevronRight(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, p ->
        p.moveTo(gx(r, 9.4f), gy(r, 5.4f))
        p.lineTo(gx(r, 14.6f), gy(r, 12f))
        p.lineTo(gx(r, 9.4f), gy(r, 18.6f))
        c.drawPath(p, stroke)
    }

    fun backArrow(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, p ->
        c.drawLine(gx(r, 19.2f), gy(r, 12f), gx(r, 5.0f), gy(r, 12f), stroke)
        p.moveTo(gx(r, 10.4f), gy(r, 6.2f))
        p.lineTo(gx(r, 4.6f), gy(r, 12f))
        p.lineTo(gx(r, 10.4f), gy(r, 17.8f))
        c.drawPath(p, stroke)
    }

    fun shift(color: Int, active: Boolean, capsLock: Boolean): Drawable =
        VectorGlyphDrawable(color) { c, r, stroke, fill, p ->
            val headTop = 3.4f
            val headBottom = 12.0f
            val stemBottom = if (capsLock) 16.2f else 20.4f
            p.moveTo(gx(r, 12f), gy(r, headTop))
            p.lineTo(gx(r, 20.2f), gy(r, headBottom))
            p.lineTo(gx(r, 15.0f), gy(r, headBottom))
            p.lineTo(gx(r, 15.0f), gy(r, stemBottom))
            p.lineTo(gx(r, 9.0f), gy(r, stemBottom))
            p.lineTo(gx(r, 9.0f), gy(r, headBottom))
            p.lineTo(gx(r, 3.8f), gy(r, headBottom))
            p.close()
            if (active || capsLock) {
                c.drawPath(p, fill)
                c.drawPath(p, stroke)
            } else {
                c.drawPath(p, stroke)
            }
            if (capsLock) {
                c.drawLine(gx(r, 8.2f), gy(r, 20.2f), gx(r, 15.8f), gy(r, 20.2f), stroke)
            }
        }

    fun backspace(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, p ->
        p.moveTo(gx(r, 8.0f), gy(r, 5.4f))
        p.lineTo(gx(r, 20.4f), gy(r, 5.4f))
        p.lineTo(gx(r, 20.4f), gy(r, 18.6f))
        p.lineTo(gx(r, 8.0f), gy(r, 18.6f))
        p.lineTo(gx(r, 2.8f), gy(r, 12f))
        p.close()
        c.drawPath(p, stroke)
        c.drawLine(gx(r, 11.2f), gy(r, 9.2f), gx(r, 16.6f), gy(r, 14.8f), stroke)
        c.drawLine(gx(r, 16.6f), gy(r, 9.2f), gx(r, 11.2f), gy(r, 14.8f), stroke)
    }

    fun globe(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        val cx = gx(r, 12f)
        val cy = gy(r, 12f)
        val radius = rad(r, 8.2f)
        c.drawCircle(cx, cy, radius, stroke)
        val meridian = RectF(cx - radius * 0.46f, cy - radius, cx + radius * 0.46f, cy + radius)
        c.drawOval(meridian, stroke)
        val band = radius * 0.30f
        val halfChord = radius * 0.90f
        c.drawLine(cx - halfChord, cy - band, cx + halfChord, cy - band, stroke)
        c.drawLine(cx - halfChord, cy + band, cx + halfChord, cy + band, stroke)
    }

    fun enter(color: Int, imeAction: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, p ->
        when (imeAction) {
            EditorInfo.IME_ACTION_SEARCH -> {
                val cx = gx(r, 10.6f)
                val cy = gy(r, 10.6f)
                val radius = rad(r, 5.6f)
                c.drawCircle(cx, cy, radius, stroke)
                c.drawLine(
                    cx + radius * 0.74f, cy + radius * 0.74f,
                    gx(r, 19.6f), gy(r, 19.6f),
                    stroke,
                )
            }
            EditorInfo.IME_ACTION_SEND -> {
                p.moveTo(gx(r, 3.4f), gy(r, 4.4f))
                p.lineTo(gx(r, 20.8f), gy(r, 12f))
                p.lineTo(gx(r, 3.4f), gy(r, 19.6f))
                p.lineTo(gx(r, 6.6f), gy(r, 12f))
                p.close()
                c.drawPath(p, stroke)
            }
            EditorInfo.IME_ACTION_DONE -> {
                p.moveTo(gx(r, 4.8f), gy(r, 12.6f))
                p.lineTo(gx(r, 9.6f), gy(r, 17.4f))
                p.lineTo(gx(r, 19.4f), gy(r, 6.4f))
                c.drawPath(p, stroke)
            }
            EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_GO -> {
                c.drawLine(gx(r, 4.2f), gy(r, 12f), gx(r, 18.4f), gy(r, 12f), stroke)
                p.moveTo(gx(r, 13.0f), gy(r, 6.4f))
                p.lineTo(gx(r, 18.8f), gy(r, 12f))
                p.lineTo(gx(r, 13.0f), gy(r, 17.6f))
                c.drawPath(p, stroke)
            }
            else -> {
                // Return arrow: shaft in, then a hooked arrow head to the left.
                p.moveTo(gx(r, 19.2f), gy(r, 5.6f))
                p.lineTo(gx(r, 19.2f), gy(r, 13.2f))
                p.lineTo(gx(r, 5.0f), gy(r, 13.2f))
                c.drawPath(p, stroke)
                p.rewind()
                p.moveTo(gx(r, 10.2f), gy(r, 8.0f))
                p.lineTo(gx(r, 4.6f), gy(r, 13.2f))
                p.lineTo(gx(r, 10.2f), gy(r, 18.4f))
                c.drawPath(p, stroke)
            }
        }
    }

    fun lock(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        val body = box(r, 4.6f, 10.8f, 19.4f, 21.0f)
        c.drawRoundRect(body, rad(r, 2.2f), rad(r, 2.2f), stroke)
        val shackle = box(r, 8.0f, 3.2f, 16.0f, 12.4f)
        c.drawArc(shackle, 180f, 180f, false, stroke)
        c.drawLine(gx(r, 12f), gy(r, 14.8f), gx(r, 12f), gy(r, 17.4f), stroke)
    }

    fun settings(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        val cx = gx(r, 12f)
        val cy = gy(r, 12f)
        val saved = stroke.strokeWidth
        val outerR = rad(r, 5.6f)
        stroke.strokeWidth = (r.width() * 0.098f).coerceAtLeast(1.6f)
        c.drawCircle(cx, cy, outerR, stroke)
        stroke.strokeWidth = saved
        c.drawCircle(cx, cy, rad(r, 2.5f), stroke)
        stroke.strokeWidth = (r.width() * 0.104f).coerceAtLeast(1.7f)
        val inner = outerR + rad(r, 1.1f)
        val outer = rad(r, 9.6f)
        for (i in 0 until 8) {
            val angle = Math.PI / 4.0 * i
            val cs = cos(angle).toFloat()
            val sn = sin(angle).toFloat()
            c.drawLine(cx + cs * inner, cy + sn * inner, cx + cs * outer, cy + sn * outer, stroke)
        }
        stroke.strokeWidth = saved
    }

    fun trash(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, p ->
        c.drawLine(gx(r, 3.8f), gy(r, 6.4f), gx(r, 20.2f), gy(r, 6.4f), stroke)
        c.drawLine(gx(r, 8.8f), gy(r, 3.2f), gx(r, 15.2f), gy(r, 3.2f), stroke)
        p.moveTo(gx(r, 5.6f), gy(r, 6.4f))
        p.lineTo(gx(r, 6.6f), gy(r, 20.6f))
        p.lineTo(gx(r, 17.4f), gy(r, 20.6f))
        p.lineTo(gx(r, 18.4f), gy(r, 6.4f))
        c.drawPath(p, stroke)
        c.drawLine(gx(r, 10.2f), gy(r, 10.2f), gx(r, 10.2f), gy(r, 16.8f), stroke)
        c.drawLine(gx(r, 13.8f), gy(r, 10.2f), gx(r, 13.8f), gy(r, 16.8f), stroke)
    }

    fun heightAdjust(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, p ->
        c.drawLine(gx(r, 12f), gy(r, 3.6f), gx(r, 12f), gy(r, 20.4f), stroke)
        p.moveTo(gx(r, 7.4f), gy(r, 8.2f))
        p.lineTo(gx(r, 12f), gy(r, 3.2f))
        p.lineTo(gx(r, 16.6f), gy(r, 8.2f))
        c.drawPath(p, stroke)
        p.rewind()
        p.moveTo(gx(r, 7.4f), gy(r, 15.8f))
        p.lineTo(gx(r, 12f), gy(r, 20.8f))
        p.lineTo(gx(r, 16.6f), gy(r, 15.8f))
        c.drawPath(p, stroke)
    }

    fun numberHash(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        c.drawLine(gx(r, 4.4f), gy(r, 9.2f), gx(r, 19.6f), gy(r, 9.2f), stroke)
        c.drawLine(gx(r, 3.6f), gy(r, 14.8f), gx(r, 18.8f), gy(r, 14.8f), stroke)
        c.drawLine(gx(r, 10.0f), gy(r, 3.6f), gx(r, 8.2f), gy(r, 20.4f), stroke)
        c.drawLine(gx(r, 15.8f), gy(r, 3.6f), gx(r, 14.0f), gy(r, 20.4f), stroke)
    }
}
