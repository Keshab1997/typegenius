package com.keshabstudios.typegenius

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.inputmethod.EditorInfo
import kotlin.math.min

/**
 * Original lightweight Canvas-drawn geometric icons for TypeGenius AI.
 * Crisp at every Android density, zero bitmap allocations, zero external assets,
 * and zero proprietary Google icons.
 */
class VectorGlyphDrawable(
    private val tintColor: Int,
    private val drawer: (Canvas, RectF, Paint, Paint, Int) -> Unit,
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
    private var alphaValue = 255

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
        strokePaint.strokeWidth = (size * 0.088f).coerceAtLeast(1.4f)
        fillPaint.color = tintColor
        fillPaint.alpha = alphaValue
        drawer(canvas, box, strokePaint, fillPaint, tintColor)
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        strokePaint.colorFilter = colorFilter
        fillPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

object KeyboardIcons {

    private fun s(r: RectF, fx: Float, fy: Float): Pair<Float, Float> =
        (r.left + r.width() * fx) to (r.top + r.height() * fy)

    /** Refined twin 4-point sparkle representing TypeGenius AI Magic. */
    fun aiSparkle(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, _, fill, _ ->
        val big = Path().apply {
            val (cx, cy) = s(r, 0.44f, 0.54f)
            val rad = r.width() * 0.34f
            val inner = rad * 0.28f
            moveTo(cx, cy - rad)
            quadTo(cx + inner, cy - inner, cx + rad, cy)
            quadTo(cx + inner, cy + inner, cx, cy + rad)
            quadTo(cx - inner, cy + inner, cx - rad, cy)
            quadTo(cx - inner, cy - inner, cx, cy - rad)
            close()
        }
        c.drawPath(big, fill)
        val small = Path().apply {
            val (cx, cy) = s(r, 0.78f, 0.24f)
            val rad = r.width() * 0.145f
            val inner = rad * 0.28f
            moveTo(cx, cy - rad)
            quadTo(cx + inner, cy - inner, cx + rad, cy)
            quadTo(cx + inner, cy + inner, cx, cy + rad)
            quadTo(cx - inner, cy + inner, cx - rad, cy)
            quadTo(cx - inner, cy - inner, cx, cy - rad)
            close()
        }
        c.drawPath(small, fill)
    }

    fun emoji(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, fill, _ ->
        val (cx, cy) = s(r, 0.5f, 0.5f)
        val rad = r.width() * 0.39f
        c.drawCircle(cx, cy, rad, stroke)
        val eyeR = r.width() * 0.055f
        c.drawCircle(cx - rad * 0.34f, cy - rad * 0.18f, eyeR, fill)
        c.drawCircle(cx + rad * 0.34f, cy - rad * 0.18f, eyeR, fill)
        val smile = RectF(cx - rad * 0.44f, cy - rad * 0.28f, cx + rad * 0.44f, cy + rad * 0.48f)
        c.drawArc(smile, 20f, 140f, false, stroke)
    }

    fun clipboard(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        val body = RectF(
            r.left + r.width() * 0.22f,
            r.top + r.height() * 0.22f,
            r.left + r.width() * 0.78f,
            r.top + r.height() * 0.87f,
        )
        c.drawRoundRect(body, r.width() * 0.10f, r.width() * 0.10f, stroke)
        val clip = RectF(
            r.left + r.width() * 0.36f,
            r.top + r.height() * 0.13f,
            r.left + r.width() * 0.64f,
            r.top + r.height() * 0.27f,
        )
        c.drawRoundRect(clip, r.width() * 0.06f, r.width() * 0.06f, stroke)
        c.drawLine(
            r.left + r.width() * 0.35f, r.top + r.height() * 0.48f,
            r.left + r.width() * 0.65f, r.top + r.height() * 0.48f, stroke,
        )
        c.drawLine(
            r.left + r.width() * 0.35f, r.top + r.height() * 0.65f,
            r.left + r.width() * 0.56f, r.top + r.height() * 0.65f, stroke,
        )
    }

    fun moreGrid(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, _, fill, _ ->
        val sq = r.width() * 0.24f
        val rad = r.width() * 0.06f
        val offsets = floatArrayOf(0.21f, 0.55f)
        for (ox in offsets) {
            for (oy in offsets) {
                val rect = RectF(
                    r.left + r.width() * ox,
                    r.top + r.height() * oy,
                    r.left + r.width() * ox + sq,
                    r.top + r.height() * oy + sq,
                )
                c.drawRoundRect(rect, rad, rad, fill)
            }
        }
    }

    fun mic(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, fill, _ ->
        val capsule = RectF(
            r.left + r.width() * 0.37f,
            r.top + r.height() * 0.14f,
            r.left + r.width() * 0.63f,
            r.top + r.height() * 0.56f,
        )
        c.drawRoundRect(capsule, capsule.width() / 2f, capsule.width() / 2f, fill)
        val cradle = RectF(
            r.left + r.width() * 0.24f,
            r.top + r.height() * 0.30f,
            r.left + r.width() * 0.76f,
            r.top + r.height() * 0.68f,
        )
        c.drawArc(cradle, 0f, 180f, false, stroke)
        c.drawLine(
            r.left + r.width() * 0.50f, r.top + r.height() * 0.68f,
            r.left + r.width() * 0.50f, r.top + r.height() * 0.85f, stroke,
        )
        c.drawLine(
            r.left + r.width() * 0.36f, r.top + r.height() * 0.85f,
            r.left + r.width() * 0.64f, r.top + r.height() * 0.85f, stroke,
        )
    }

    fun chevronLeft(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        val p = Path().apply {
            moveTo(r.left + r.width() * 0.62f, r.top + r.height() * 0.24f)
            lineTo(r.left + r.width() * 0.34f, r.top + r.height() * 0.50f)
            lineTo(r.left + r.width() * 0.62f, r.top + r.height() * 0.76f)
        }
        c.drawPath(p, stroke)
    }

    fun chevronRight(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        val p = Path().apply {
            moveTo(r.left + r.width() * 0.38f, r.top + r.height() * 0.24f)
            lineTo(r.left + r.width() * 0.66f, r.top + r.height() * 0.50f)
            lineTo(r.left + r.width() * 0.38f, r.top + r.height() * 0.76f)
        }
        c.drawPath(p, stroke)
    }

    fun backArrow(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        c.drawLine(
            r.left + r.width() * 0.78f, r.top + r.height() * 0.50f,
            r.left + r.width() * 0.24f, r.top + r.height() * 0.50f, stroke,
        )
        val p = Path().apply {
            moveTo(r.left + r.width() * 0.45f, r.top + r.height() * 0.27f)
            lineTo(r.left + r.width() * 0.22f, r.top + r.height() * 0.50f)
            lineTo(r.left + r.width() * 0.45f, r.top + r.height() * 0.73f)
        }
        c.drawPath(p, stroke)
    }

    fun shift(color: Int, active: Boolean, capsLock: Boolean): Drawable =
        VectorGlyphDrawable(color) { c, r, stroke, fill, _ ->
            val bottomY = if (capsLock) 0.66f else 0.76f
            val stemBottomY = if (capsLock) 0.70f else 0.80f
            val arrow = Path().apply {
                moveTo(r.left + r.width() * 0.50f, r.top + r.height() * 0.16f)
                lineTo(r.left + r.width() * 0.84f, r.top + r.height() * 0.52f)
                lineTo(r.left + r.width() * 0.65f, r.top + r.height() * 0.52f)
                lineTo(r.left + r.width() * 0.65f, r.top + r.height() * bottomY)
                lineTo(r.left + r.width() * 0.35f, r.top + r.height() * bottomY)
                lineTo(r.left + r.width() * 0.35f, r.top + r.height() * 0.52f)
                lineTo(r.left + r.width() * 0.16f, r.top + r.height() * 0.52f)
                close()
            }
            if (active || capsLock) {
                c.drawPath(arrow, fill)
                c.drawPath(arrow, stroke)
            } else {
                c.drawPath(arrow, stroke)
            }
            if (capsLock) {
                c.drawLine(
                    r.left + r.width() * 0.31f, r.top + r.height() * (stemBottomY + 0.11f),
                    r.left + r.width() * 0.69f, r.top + r.height() * (stemBottomY + 0.11f),
                    stroke,
                )
            }
        }

    fun backspace(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        val tag = Path().apply {
            moveTo(r.left + r.width() * 0.34f, r.top + r.height() * 0.24f)
            lineTo(r.left + r.width() * 0.86f, r.top + r.height() * 0.24f)
            lineTo(r.left + r.width() * 0.86f, r.top + r.height() * 0.76f)
            lineTo(r.left + r.width() * 0.34f, r.top + r.height() * 0.76f)
            lineTo(r.left + r.width() * 0.12f, r.top + r.height() * 0.50f)
            close()
        }
        c.drawPath(tag, stroke)
        c.drawLine(
            r.left + r.width() * 0.47f, r.top + r.height() * 0.39f,
            r.left + r.width() * 0.69f, r.top + r.height() * 0.61f, stroke,
        )
        c.drawLine(
            r.left + r.width() * 0.69f, r.top + r.height() * 0.39f,
            r.left + r.width() * 0.47f, r.top + r.height() * 0.61f, stroke,
        )
    }

    fun globe(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        val (cx, cy) = s(r, 0.5f, 0.5f)
        val rad = r.width() * 0.38f
        c.drawCircle(cx, cy, rad, stroke)
        val meridian = RectF(cx - rad * 0.48f, cy - rad, cx + rad * 0.48f, cy + rad)
        c.drawOval(meridian, stroke)
        c.drawLine(cx - rad * 0.94f, cy - rad * 0.22f, cx + rad * 0.94f, cy - rad * 0.22f, stroke)
        c.drawLine(cx - rad * 0.94f, cy + rad * 0.22f, cx + rad * 0.94f, cy + rad * 0.22f, stroke)
    }

    fun enter(color: Int, imeAction: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        when (imeAction) {
            EditorInfo.IME_ACTION_SEARCH -> {
                val cx = r.left + r.width() * 0.44f
                val cy = r.top + r.height() * 0.44f
                val rad = r.width() * 0.24f
                c.drawCircle(cx, cy, rad, stroke)
                c.drawLine(
                    cx + rad * 0.72f, cy + rad * 0.72f,
                    r.left + r.width() * 0.80f, r.top + r.height() * 0.80f, stroke,
                )
            }
            EditorInfo.IME_ACTION_SEND -> {
                val p = Path().apply {
                    moveTo(r.left + r.width() * 0.16f, r.top + r.height() * 0.22f)
                    lineTo(r.left + r.width() * 0.86f, r.top + r.height() * 0.50f)
                    lineTo(r.left + r.width() * 0.16f, r.top + r.height() * 0.78f)
                    lineTo(r.left + r.width() * 0.30f, r.top + r.height() * 0.50f)
                    close()
                }
                c.drawPath(p, stroke)
            }
            EditorInfo.IME_ACTION_DONE -> {
                val p = Path().apply {
                    moveTo(r.left + r.width() * 0.20f, r.top + r.height() * 0.53f)
                    lineTo(r.left + r.width() * 0.42f, r.top + r.height() * 0.74f)
                    lineTo(r.left + r.width() * 0.82f, r.top + r.height() * 0.28f)
                }
                c.drawPath(p, stroke)
            }
            EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_GO -> {
                c.drawLine(
                    r.left + r.width() * 0.20f, r.top + r.height() * 0.50f,
                    r.left + r.width() * 0.76f, r.top + r.height() * 0.50f, stroke,
                )
                val p = Path().apply {
                    moveTo(r.left + r.width() * 0.55f, r.top + r.height() * 0.28f)
                    lineTo(r.left + r.width() * 0.78f, r.top + r.height() * 0.50f)
                    lineTo(r.left + r.width() * 0.55f, r.top + r.height() * 0.72f)
                }
                c.drawPath(p, stroke)
            }
            else -> {
                val stem = Path().apply {
                    moveTo(r.left + r.width() * 0.78f, r.top + r.height() * 0.25f)
                    lineTo(r.left + r.width() * 0.78f, r.top + r.height() * 0.58f)
                    lineTo(r.left + r.width() * 0.22f, r.top + r.height() * 0.58f)
                }
                c.drawPath(stem, stroke)
                val head = Path().apply {
                    moveTo(r.left + r.width() * 0.40f, r.top + r.height() * 0.39f)
                    lineTo(r.left + r.width() * 0.20f, r.top + r.height() * 0.58f)
                    lineTo(r.left + r.width() * 0.40f, r.top + r.height() * 0.77f)
                }
                c.drawPath(head, stroke)
            }
        }
    }

    fun lock(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        val body = RectF(
            r.left + r.width() * 0.22f,
            r.top + r.height() * 0.46f,
            r.left + r.width() * 0.78f,
            r.top + r.height() * 0.86f,
        )
        c.drawRoundRect(body, r.width() * 0.10f, r.width() * 0.10f, stroke)
        val shackle = RectF(
            r.left + r.width() * 0.32f,
            r.top + r.height() * 0.16f,
            r.left + r.width() * 0.68f,
            r.top + r.height() * 0.58f,
        )
        c.drawArc(shackle, 180f, 180f, false, stroke)
    }

    fun settings(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        val (cx, cy) = s(r, 0.5f, 0.5f)
        val savedWidth = stroke.strokeWidth
        val outerR = r.width() * 0.27f
        val innerR = r.width() * 0.115f
        stroke.strokeWidth = (r.width() * 0.105f).coerceAtLeast(1.8f)
        c.drawCircle(cx, cy, outerR, stroke)
        stroke.strokeWidth = savedWidth
        c.drawCircle(cx, cy, innerR, stroke)
        stroke.strokeWidth = (r.width() * 0.11f).coerceAtLeast(2.0f)
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0)
            val cos = Math.cos(angle).toFloat()
            val sin = Math.sin(angle).toFloat()
            c.drawLine(
                cx + cos * (outerR + r.width() * 0.03f), cy + sin * (outerR + r.width() * 0.03f),
                cx + cos * (r.width() * 0.41f), cy + sin * (r.width() * 0.41f),
                stroke,
            )
        }
        stroke.strokeWidth = savedWidth
    }

    fun trash(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        c.drawLine(
            r.left + r.width() * 0.22f, r.top + r.height() * 0.27f,
            r.left + r.width() * 0.78f, r.top + r.height() * 0.27f, stroke,
        )
        c.drawLine(
            r.left + r.width() * 0.40f, r.top + r.height() * 0.16f,
            r.left + r.width() * 0.60f, r.top + r.height() * 0.16f, stroke,
        )
        val bin = Path().apply {
            moveTo(r.left + r.width() * 0.28f, r.top + r.height() * 0.27f)
            lineTo(r.left + r.width() * 0.33f, r.top + r.height() * 0.84f)
            lineTo(r.left + r.width() * 0.67f, r.top + r.height() * 0.84f)
            lineTo(r.left + r.width() * 0.72f, r.top + r.height() * 0.27f)
        }
        c.drawPath(bin, stroke)
    }

    fun heightAdjust(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        c.drawLine(
            r.left + r.width() * 0.50f, r.top + r.height() * 0.18f,
            r.left + r.width() * 0.50f, r.top + r.height() * 0.82f, stroke,
        )
        val up = Path().apply {
            moveTo(r.left + r.width() * 0.32f, r.top + r.height() * 0.34f)
            lineTo(r.left + r.width() * 0.50f, r.top + r.height() * 0.16f)
            lineTo(r.left + r.width() * 0.68f, r.top + r.height() * 0.34f)
        }
        val down = Path().apply {
            moveTo(r.left + r.width() * 0.32f, r.top + r.height() * 0.66f)
            lineTo(r.left + r.width() * 0.50f, r.top + r.height() * 0.84f)
            lineTo(r.left + r.width() * 0.68f, r.top + r.height() * 0.66f)
        }
        c.drawPath(up, stroke)
        c.drawPath(down, stroke)
    }

    fun numberHash(color: Int): Drawable = VectorGlyphDrawable(color) { c, r, stroke, _, _ ->
        c.drawLine(
            r.left + r.width() * 0.22f, r.top + r.height() * 0.38f,
            r.left + r.width() * 0.80f, r.top + r.height() * 0.38f, stroke,
        )
        c.drawLine(
            r.left + r.width() * 0.20f, r.top + r.height() * 0.62f,
            r.left + r.width() * 0.78f, r.top + r.height() * 0.62f, stroke,
        )
        c.drawLine(
            r.left + r.width() * 0.40f, r.top + r.height() * 0.20f,
            r.left + r.width() * 0.34f, r.top + r.height() * 0.80f, stroke,
        )
        c.drawLine(
            r.left + r.width() * 0.66f, r.top + r.height() * 0.20f,
            r.left + r.width() * 0.60f, r.top + r.height() * 0.80f, stroke,
        )
    }
}
