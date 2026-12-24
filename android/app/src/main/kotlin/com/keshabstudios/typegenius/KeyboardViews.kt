package com.keshabstudios.typegenius

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Callback interface separating lightweight key rendering from IME input logic.
 */
interface KeyListener {
    fun onKeyPressFeedback(view: View)
    fun onKeyTap(spec: KeySpec)
    fun onEdgeKeyTap(spec: KeySpec, neighborChar: Char?) {
        onKeyTap(spec)
    }
    fun onAlternateSelected(text: String)
    fun onBackspaceRepeatStart()
    fun onBackspaceRepeatStop()
    fun onCursorMove(steps: Int) {}
    fun onSwipeDeleteStart() {}
    fun onSwipeDeleteStep() {}
    fun onSwipeDeleteEnd() {}
    fun isKeyPreviewEnabled(): Boolean = true

    /**
     * Whether keycaps should cross-fade their pressed state. The IME turns this
     * off when the system animator duration scale is 0 (accessibility "remove
     * animations"), in which case keys flip state instantly instead.
     */
    fun shouldAnimatePress(): Boolean = true
    fun isGlideAllowedAt(xPx: Float, yPx: Float): Boolean = false
    fun onGlidePath(points: List<Pair<Float, Float>>) {}
}

/**
 * Custom lightweight Android [View] representing one keyboard keycap.
 * Avoids android.widget.Button default padding, minWidth, minHeight, caps
 * transforms, and Material elevation overhead.
 */
@SuppressLint("ViewConstructor")
class KeyCapView(
    context: Context,
    val spec: KeySpec,
    private val metrics: KeyboardMetrics,
    private val palette: KeyboardPalette,
    private val shiftActive: Boolean,
    private val capsLock: Boolean,
    private val imeAction: Int,
    private val listener: KeyListener,
) : View(context) {

    private val density = metrics.density
    private val isActiveKey = spec.style == KeyStyle.SHIFT && (shiftActive || capsLock)
    private val shadowHeightPx: Int = resolveShadowHeight()
    private val cornerBoostPx: Float = if (spec.style == KeyStyle.ENTER) 1.5f * density else 0f
    private val cornerPx: Float = metrics.cornerRadiusPx.toFloat() + cornerBoostPx

    /** Token-driven colour of the glyph drawn on this keycap. */
    private val fgColor: Int

    /** True for icon-only special keys (backspace / emoji / globe). */
    private val isIconOnlyKey: Boolean

    /** Token-driven colour of the optional key-cap border (0 = none). */
    private val keyBorderColor: Int

    private val borderWidthPx: Int
    private val iconInsetPx: Float
    private val restBg: Drawable
    private var activeBg: Drawable
    private val iconDrawable: Drawable?

    // Reused every frame so onDraw() allocates nothing.
    private val keyRect = RectF()
    private val facePath = Path()
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    /** 0 = resting, 1 = fully pressed. Animated; only invalidates the view. */
    private var pressProgress = 0f

    private val pressAnimator = android.animation.ValueAnimator()
    private val animatePress: Boolean
    private val accessibilityPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private var keyPressed = false
    private var longPressTriggered = false
    private var altPopup: PopupWindow? = null
    private var previewPopup: PopupWindow? = null
    private var previewView: KeyPreviewBubbleView? = null
    private val dismissPreviewRunnable = Runnable { fadeOutAndDismissPreview() }
    private var altItems: List<TextView> = emptyList()
    private var selectedAltIndex = -1
    private var downRawX = 0f
    private var lastRawX = 0f
    private var lastDownX = 0f
    private var neighborLeft: Char? = null
    private var neighborRight: Char? = null
    private var cursorDragActive = false
    private var cursorDragAccumPx = 0f
    private var swipeDeleteActive = false
    private var swipeDeleteAccumPx = 0f

    internal fun setNeighborChars(left: Char?, right: Char?) {
        neighborLeft = left
        neighborRight = right
    }

    private val handler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable {
        if (!keyPressed || cursorDragActive || swipeDeleteActive) return@Runnable
        if (spec.action == KeyAction.BACKSPACE) {
            longPressTriggered = true
            listener.onBackspaceRepeatStart()
        } else if (spec.alternates.isNotEmpty()) {
            longPressTriggered = true
            dismissPreviewPopup()
            showAlternatePopup()
        }
    }

    init {
        isClickable = true
        isFocusable = false
        contentDescription = spec.contentDescription

        val (baseFill, pressFill, shadowCol) = when (spec.style) {
            KeyStyle.LETTER, KeyStyle.SPACE ->
                Triple(palette.normalKeyBg, palette.normalKeyPressedBg, palette.normalKeyShadow)
            KeyStyle.NUMBER, KeyStyle.PUNCT ->
                Triple(palette.normalKeyBg, palette.normalKeyPressedBg, palette.normalKeyShadow)
            KeyStyle.SPECIAL ->
                Triple(palette.specialKeyBg, palette.specialKeyPressedBg, palette.specialKeyShadow)
            KeyStyle.SHIFT -> if (shiftActive || capsLock) {
                Triple(palette.shiftActiveBg, palette.specialKeyPressedBg, palette.specialKeyShadow)
            } else {
                Triple(palette.specialKeyBg, palette.specialKeyPressedBg, palette.specialKeyShadow)
            }
            KeyStyle.ENTER ->
                Triple(palette.enterKeyBg, palette.enterKeyPressedBg, palette.specialKeyShadow)
        }

        // Hairline key-cap border: accent-tinted on an active Shift so the state
        // reads even in AMOLED where fill contrast is intentionally low.
        keyBorderColor = when {
            spec.style == KeyStyle.ENTER -> 0
            isActiveKey -> palette.aiAccent
            else -> palette.keyBorderColor
        }
        borderWidthPx = if (keyBorderColor != 0) max(1, (0.9f * density).roundToInt()) else 0

        fgColor = when (spec.style) {
            KeyStyle.ENTER -> palette.enterIconColor
            KeyStyle.SHIFT -> if (shiftActive || capsLock) palette.aiAccent else palette.mainText
            KeyStyle.SPACE -> palette.secondaryText
            KeyStyle.SPECIAL -> palette.mainText
            else -> palette.mainText
        }

        isIconOnlyKey = spec.icon != KeyIcon.NONE && spec.label.isEmpty()

        labelPaint.color = fgColor
        val labelScale = when (spec.style) {
            KeyStyle.SPECIAL -> SPECIAL_LABEL_SCALE
            KeyStyle.SPACE -> SPACE_LABEL_SCALE
            KeyStyle.ENTER -> ENTER_LABEL_SCALE
            else -> 1f
        }
        labelPaint.textSize = sp(
            when (spec.style) {
                KeyStyle.LETTER -> if (spec.label.length > 2) metrics.specialTextSp else metrics.letterTextSp
                KeyStyle.NUMBER -> metrics.numberTextSp
                KeyStyle.SPACE -> metrics.spaceLabelSp
                KeyStyle.SPECIAL -> metrics.specialTextSp
                KeyStyle.PUNCT -> metrics.letterTextSp
                else -> metrics.specialTextSp
            } * labelScale,
        )
        // Visual hierarchy: bold primary letters, medium-weight function keys.
        if (spec.style == KeyStyle.LETTER || spec.style == KeyStyle.PUNCT) {
            labelPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        } else if (spec.style == KeyStyle.SPECIAL || spec.style == KeyStyle.SPACE || spec.style == KeyStyle.ENTER) {
            labelPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        hintPaint.color = KeyboardTheme.withAlpha(palette.secondaryText, 0xC4)
        hintPaint.textSize = sp(metrics.hintTextSp)

        // Icon-only keys carry a lighter glyph than letter keys; the accent key
        // keeps full strength so it stays the visual anchor.
        val glyphColor = when (spec.style) {
            KeyStyle.ENTER -> palette.enterIconColor
            KeyStyle.SPACE -> palette.secondaryText
            else -> if (isIconOnlyKey && !isActiveKey) {
                KeyboardTheme.withAlpha(fgColor, 0xE0)
            } else {
                fgColor
            }
        }
        iconInsetPx = if (spec.style == KeyStyle.ENTER || isActiveKey) 0f else (0.5f * density)

        iconDrawable = when (spec.icon) {
            KeyIcon.SHIFT -> KeyboardIcons.shift(glyphColor, shiftActive, capsLock)
            KeyIcon.BACKSPACE -> KeyboardIcons.backspace(glyphColor)
            KeyIcon.EMOJI -> KeyboardIcons.emoji(glyphColor)
            KeyIcon.GLOBE -> KeyboardIcons.globe(glyphColor)
            KeyIcon.ENTER -> KeyboardIcons.enter(palette.enterIconColor, imeAction)
            KeyIcon.NONE -> null
        }

        // The border is painted in onDraw() (so it can fade with the press tint),
        // except when press animation is disabled, where the drawable carries it.
        animatePress = listener.shouldAnimatePress()
        val drawableBorderW = if (animatePress) 0 else borderWidthPx
        restBg = KeyboardTheme.keyCapDrawable(baseFill, shadowCol, cornerPx, shadowHeightPx, keyBorderColor, drawableBorderW)
        activeBg = KeyboardTheme.keyCapDrawable(pressFill, shadowCol, cornerPx, shadowHeightPx, keyBorderColor, drawableBorderW)

        if (animatePress) {
            pressAnimator.addUpdateListener { animator ->
                pressProgress = animator.animatedValue as Float
                invalidate()
            }
        }
    }

    /** Depth lip under the key face: crisp in light mode, restrained in dark mode. */
    private fun resolveShadowHeight(): Int {
        val factor = when {
            palette.isDark -> if (spec.style == KeyStyle.ENTER) 1.2f else 1.0f
            spec.style == KeyStyle.ENTER -> 1.7f
            spec.style == KeyStyle.LETTER || spec.style == KeyStyle.NUMBER -> 1.35f
            else -> 1.15f
        }
        return max(1, (factor * density).roundToInt())
    }

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val press = pressProgress
        val animate = animatePress

        // 1) Resting keycap (face + depth lip) — one prebuilt drawable, no allocation.
        restBg.setBounds(0, 0, w, h)
        restBg.draw(canvas)

        // 2) Press tint, cross-faded over the resting face. `activeBg` is built
        //    once from the palette's pressed token, so this only adjusts the
        //    drawable alpha — zero allocation while typing.
        if (animate) {
            if (press > 0.01f) {
                activeBg.setBounds(0, 0, w, h)
                activeBg.alpha = (255 * press).roundToInt().coerceIn(0, 255)
                activeBg.draw(canvas)
                activeBg.alpha = 255
            }
        } else if (keyPressed) {
            activeBg.setBounds(0, 0, w, h)
            activeBg.draw(canvas)
        }

        val faceHeight = h - shadowHeightPx
        val cx = w / 2f
        val cy = faceHeight / 2f

        // 3) Hairline key-cap border (optional) and the accessibility focus ring.
        if (keyBorderColor != 0 && borderWidthPx > 0 && animate) {
            strokeFaceBorder(canvas, w, faceHeight, keyBorderColor, press)
        }
        if (isAccessibilityFocused) {
            val ringInset = max(1f, 1f * density)
            accessibilityPaint.color = palette.aiAccent
            accessibilityPaint.strokeWidth = max(1f, 1.6f * density)
            keyRect.set(ringInset, ringInset, w - ringInset, faceHeight - ringInset)
            canvas.drawRoundRect(keyRect, cornerPx, cornerPx, accessibilityPaint)
        }

        // 4) Glyph. The key face dips ~0.8dp when pressed so the cap reads as
        //    physically travelled without scaling text (Gboard-style, no jank).
        val dip = if (animate) press * 0.8f * density else 0f
        val glyphCy = cy + dip

        if (spec.hint.isNotEmpty() && w >= (24 * density)) {
            // Corner hint: tucked into the top-right of the key face, but pushed
            // further out on wide keys (space, wide specials) so it never crowds
            // the primary glyph.
            val wide = spec.style == KeyStyle.SPACE || spec.style == KeyStyle.SPECIAL
            val padEnd = if (wide) 6.5f * density else 4.5f * density
            val padTop = (3.4f * density) - hintPaint.fontMetrics.ascent * 0.82f
            canvas.drawText(spec.hint, w - padEnd, padTop + dip, hintPaint)
        }

        val icon = iconDrawable
        if (icon != null) {
            val iconSize = (metrics.keyIconSizePx - (iconInsetPx * 2f).roundToInt())
                .coerceAtMost((minOf(w, faceHeight) * 0.62f).roundToInt())
                .coerceAtLeast(1)
            val half = iconSize / 2
            val top = (glyphCy - half).roundToInt()
            val left = (cx - half).roundToInt()
            icon.setBounds(left, top, left + iconSize, top + iconSize)
            icon.draw(canvas)
        } else if (spec.label.isNotEmpty()) {
            val fm = labelPaint.fontMetrics
            // Optical vertical centering slightly accounts for baseline metrics on Latin & Indic scripts.
            val baseline = glyphCy - (fm.ascent + fm.descent) / 2f
            canvas.drawText(spec.label, cx, baseline, labelPaint)
        }
    }

    /** Strokes the key face's rounded border inset by half the stroke width. */
    private fun strokeFaceBorder(canvas: Canvas, w: Int, faceHeight: Int, color: Int, press: Float) {
        val half = borderWidthPx / 2f
        keyRect.set(half, half, w - half, faceHeight - half)
        facePath.reset()
        facePath.addRoundRect(keyRect, cornerPx - half, cornerPx - half, Path.Direction.CW)
        borderPaint.color = color
        // Border firms up slightly while pressed so the tap reads on the face too.
        val baseAlpha = if (isActiveKey) 0xFF else 0xC8
        borderPaint.alpha = (baseAlpha + (0x37 * press)).roundToInt().coerceAtMost(0xFF)
        borderPaint.strokeWidth = borderWidthPx.toFloat()
        canvas.drawPath(facePath, borderPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                keyPressed = true
                longPressTriggered = false
                cursorDragActive = false
                cursorDragAccumPx = 0f
                swipeDeleteActive = false
                swipeDeleteAccumPx = 0f
                downRawX = event.rawX
                lastRawX = event.rawX
                lastDownX = event.x
                setPressState(true)
                listener.onKeyPressFeedback(this)

                if (listener.isKeyPreviewEnabled() &&
                    (spec.style == KeyStyle.LETTER || spec.style == KeyStyle.NUMBER) &&
                    spec.label.isNotEmpty()
                ) {
                    handler.removeCallbacks(dismissPreviewRunnable)
                    showPreviewPopup()
                }

                if (spec.action == KeyAction.BACKSPACE) {
                    handler.postDelayed(longPressRunnable, 380L)
                } else if (spec.alternates.isNotEmpty()) {
                    handler.postDelayed(longPressRunnable, 340L)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (altPopup != null && altItems.isNotEmpty()) {
                    updateAlternateSelection(event.rawX)
                    return true
                }
                val dxTotal = event.rawX - downRawX
                val dxStep = event.rawX - lastRawX
                lastRawX = event.rawX

                // Spacebar horizontal slide -> smooth cursor control (Gboard-style)
                if (spec.action == KeyAction.SPACE && !longPressTriggered) {
                    val triggerPx = 11f * density
                    val stepPx = 13f * density
                    if (!cursorDragActive && abs(dxTotal) >= triggerPx) {
                        cursorDragActive = true
                        handler.removeCallbacks(longPressRunnable)
                        cursorDragAccumPx = dxTotal
                    }
                    if (cursorDragActive) {
                        cursorDragAccumPx += dxStep
                        val steps = (cursorDragAccumPx / stepPx).toInt()
                        if (steps != 0) {
                            cursorDragAccumPx -= steps * stepPx
                            listener.onCursorMove(steps)
                        }
                        return true
                    }
                }

                // Backspace swipe left -> word-by-word delete with Undo chip
                if (spec.action == KeyAction.BACKSPACE && !longPressTriggered) {
                    val triggerPx = 18f * density
                    val stepPx = 20f * density
                    if (!swipeDeleteActive && dxTotal <= -triggerPx) {
                        swipeDeleteActive = true
                        handler.removeCallbacks(longPressRunnable)
                        listener.onSwipeDeleteStart()
                        swipeDeleteAccumPx = 0f
                        listener.onSwipeDeleteStep()
                    } else if (swipeDeleteActive) {
                        swipeDeleteAccumPx += -dxStep
                        if (swipeDeleteAccumPx >= stepPx) {
                            swipeDeleteAccumPx -= stepPx
                            listener.onSwipeDeleteStep()
                        }
                        return true
                    }
                }

                if (abs(dxTotal) > width * 1.4f || event.y < -height || event.y > height * 2f) {
                    handler.removeCallbacks(longPressRunnable)
                    dismissPreviewPopup()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                val wasAlt = altPopup != null
                val chosenAlt = if (wasAlt && selectedAltIndex in spec.alternates.indices) {
                    spec.alternates[selectedAltIndex]
                } else {
                    null
                }
                dismissAlternatePopup()
                resetVisualState()
                if (wasAlt || swipeDeleteActive || cursorDragActive) {
                    dismissPreviewPopup()
                } else {
                    schedulePreviewDismiss()
                }
                when {
                    swipeDeleteActive -> {
                        swipeDeleteActive = false
                        listener.onSwipeDeleteEnd()
                    }
                    cursorDragActive -> {
                        cursorDragActive = false
                    }
                    spec.action == KeyAction.BACKSPACE -> {
                        listener.onBackspaceRepeatStop()
                        if (!longPressTriggered) listener.onKeyTap(spec)
                    }
                    chosenAlt != null -> listener.onAlternateSelected(chosenAlt)
                    !longPressTriggered -> {
                        // Gentle outer-22% edge bias check for English letter keys.
                        val neighbor = if (spec.style == KeyStyle.LETTER && spec.label.length == 1 && width > 0) {
                            when {
                                lastDownX < width * 0.22f -> neighborLeft
                                lastDownX > width * 0.78f -> neighborRight
                                else -> null
                            }
                        } else {
                            null
                        }
                        listener.onEdgeKeyTap(spec, neighbor)
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                dismissPreviewPopup()
                dismissAlternatePopup()
                resetVisualState()
                if (swipeDeleteActive) {
                    swipeDeleteActive = false
                    listener.onSwipeDeleteEnd()
                }
                cursorDragActive = false
                if (spec.action == KeyAction.BACKSPACE) {
                    listener.onBackspaceRepeatStop()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        pressAnimator.cancel()
        handler.removeCallbacks(longPressRunnable)
        handler.removeCallbacks(dismissPreviewRunnable)
        dismissPreviewPopup()
        dismissAlternatePopup()
        super.onDetachedFromWindow()
    }

    private fun formatPreviewGlyph(raw: String): String {
        if (raw.length == 1) {
            val code = raw[0].code
            // Render Bengali combining vowel signs / marks clearly with a dotted-circle base.
            if (code in BENGALI_DEPENDENT_MARKS) return "\u25CC$raw"
        }
        return raw
    }

    private fun showPreviewPopup() {
        if (!isAttachedToWindow || width <= 0 || height <= 0) return
        handler.removeCallbacks(dismissPreviewRunnable)
        dismissPreviewPopup()

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val screenW = resources.displayMetrics.widthPixels
        val edgeThreshold = (18f * density)
        val anchor = when {
            loc[0] <= edgeThreshold -> BubbleAnchor.LEFT
            (screenW - (loc[0] + width)) <= edgeThreshold -> BubbleAnchor.RIGHT
            else -> BubbleAnchor.CENTER
        }

        val bubble = KeyPreviewBubbleView(
            context = context,
            label = formatPreviewGlyph(spec.label),
            cornerHint = spec.hint,
            keyWidthPx = width,
            keyHeightPx = height,
            keyCornerRadiusPx = cornerPx,
            density = density,
            palette = palette,
            anchor = anchor,
        )
        previewView = bubble

        val popup = PopupWindow(bubble, bubble.totalWidthPx, bubble.totalHeightPx, false).apply {
            isOutsideTouchable = false
            isTouchable = false
            isClippingEnabled = false
        }
        previewPopup = popup

        // Align the connected stem directly over the pressed keycap on screen.
        val xOff = loc[0] - bubble.stemLeftPx.roundToInt()
        val yOff = (loc[1] - bubble.stemTopPx.roundToInt()).coerceAtLeast(-(bubble.padTopPx.roundToInt()))

        bubble.pivotX = bubble.stemLeftPx + width / 2f
        bubble.pivotY = bubble.stemTopPx + height * 0.5f
        bubble.scaleX = 0.90f
        bubble.scaleY = 0.88f
        bubble.alpha = 0.72f

        try {
            popup.showAtLocation(this, Gravity.TOP or Gravity.START, xOff, yOff)
            bubble.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(48L)
                .start()
        } catch (_: Exception) {
            dismissPreviewPopup()
        }
    }

    private fun schedulePreviewDismiss() {
        handler.removeCallbacks(dismissPreviewRunnable)
        if (previewPopup != null) {
            handler.postDelayed(dismissPreviewRunnable, 68L)
        }
    }

    private fun fadeOutAndDismissPreview() {
        val view = previewView ?: run {
            dismissPreviewPopup()
            return
        }
        view.animate().cancel()
        view.animate()
            .alpha(0f)
            .scaleY(0.95f)
            .setDuration(55L)
            .withEndAction { dismissPreviewPopup() }
            .start()
    }

    private fun dismissPreviewPopup() {
        handler.removeCallbacks(dismissPreviewRunnable)
        previewView?.animate()?.cancel()
        try {
            previewPopup?.dismiss()
        } catch (_: Exception) {
        }
        previewPopup = null
        previewView = null
    }

    companion object {
        /** Press-in / release-out timings — short enough to feel instant. */
        private const val PRESS_IN_MS = 40L
        private const val PRESS_OUT_MS = 90L

        /** Function key labels sit slightly under the letter cap size. */
        private const val SPECIAL_LABEL_SCALE = 0.94f
        private const val SPACE_LABEL_SCALE = 0.96f
        private const val ENTER_LABEL_SCALE = 1.04f

        private val BENGALI_DEPENDENT_MARKS = setOf(
            0x0981, 0x0982, 0x0983, // chandrabindu, anusvara, visarga
            0x09BE, 0x09BF, 0x09C0, 0x09C1, 0x09C2, 0x09C3, // aa, i, ii, u, uu, rri
            0x09C7, 0x09C8, 0x09CB, 0x09CC, 0x09CD, // e, ai, o, au, hasanta
        )
    }

    private fun resetVisualState() {
        setPressState(false)
    }

    /**
     * Drives the pressed visual. When the host animates presses we run a short
     * ValueAnimator that only invalidates this view (no allocation per frame, no
     * layout pass, no RenderNode scale of the text). Otherwise we flip instantly.
     */
    private fun setPressState(pressed: Boolean) {
        keyPressed = pressed
        if (!animatePress) {
            pressProgress = if (pressed) 1f else 0f
            invalidate()
            return
        }
        val target = if (pressed) 1f else 0f
        if (pressProgress == target && !pressAnimator.isRunning) {
            invalidate()
            return
        }
        pressAnimator.cancel()
        pressAnimator.duration = if (pressed) PRESS_IN_MS else PRESS_OUT_MS
        pressAnimator.setFloatValues(pressProgress, target)
        pressAnimator.start()
    }

    private fun showAlternatePopup() {
        val alts = spec.alternates
        if (alts.isEmpty() || !isAttachedToWindow) return
        selectedAltIndex = 0
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            val padH = (5 * density).roundToInt()
            val padV = (4 * density).roundToInt()
            setPadding(padH, padV, padH, padV)
            background = KeyboardTheme.roundedRect(
                palette.popupBg,
                (12 * density),
                palette.popupStroke,
                max(1, (1f * density).roundToInt()),
            )
            elevation = 8 * density
        }
        val itemViews = ArrayList<TextView>(alts.size)
        val hasWideLabels = alts.any { it.length >= 4 }
        val itemW = max((34 * density).roundToInt(), width)
        // 44dp-tall cells keep the popup a comfortable slide target even though
        // the finger is already down (long-press drag selection).
        val itemH = (44 * density).roundToInt()
        val padWideH = (12 * density).roundToInt()
        val itemRadius = 9 * density
        for ((idx, ch) in alts.withIndex()) {
            val tv = TextView(context).apply {
                text = ch
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (hasWideLabels) 13f else 17f)
                maxLines = 1
                gravity = Gravity.CENTER
                if (hasWideLabels) setPadding(padWideH, 0, padWideH, 0)
                setTextColor(if (idx == 0) palette.enterIconColor else palette.mainText)
                if (idx == 0) setTypeface(typeface, Typeface.BOLD)
                background = if (idx == 0) {
                    KeyboardTheme.roundedRect(palette.aiAccent, itemRadius)
                } else {
                    null
                }
                layoutParams = LinearLayout.LayoutParams(
                    if (hasWideLabels) LinearLayout.LayoutParams.WRAP_CONTENT else itemW,
                    itemH,
                )
            }
            row.addView(tv)
            itemViews.add(tv)
        }
        altItems = itemViews
        row.measure(
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        val popup = PopupWindow(row, row.measuredWidth, row.measuredHeight, false).apply {
            isOutsideTouchable = false
            isTouchable = false
        }
        altPopup = popup

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val desiredX = loc[0] + width / 2 - row.measuredWidth / 2
        val maxX = resources.displayMetrics.widthPixels - row.measuredWidth - (6 * density).roundToInt()
        val xOff = desiredX.coerceIn((6 * density).roundToInt(), maxX.coerceAtLeast((6 * density).roundToInt()))
        val yOff = loc[1] - row.measuredHeight - (6 * density).roundToInt()
        try {
            popup.showAtLocation(this, Gravity.TOP or Gravity.START, xOff, yOff.coerceAtLeast(0))
        } catch (_: Exception) {
            dismissAlternatePopup()
        }
    }

    private fun updateAlternateSelection(rawX: Float) {
        val views = altItems
        if (views.isEmpty()) return
        var best = 0
        var bestDist = Float.MAX_VALUE
        val loc = IntArray(2)
        for (i in views.indices) {
            views[i].getLocationOnScreen(loc)
            val center = loc[0] + views[i].width / 2f
            val dist = abs(rawX - center)
            if (dist < bestDist) {
                bestDist = dist
                best = i
            }
        }
        if (best != selectedAltIndex) {
            selectedAltIndex = best
            for (i in views.indices) {
                val active = i == best
                views[i].setTextColor(if (active) palette.enterIconColor else palette.mainText)
                views[i].setTypeface(views[i].typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
                views[i].background = if (active) {
                    KeyboardTheme.roundedRect(palette.aiAccent, 9 * density)
                } else {
                    null
                }
            }
        }
    }

    private fun dismissAlternatePopup() {
        try {
            altPopup?.dismiss()
        } catch (_: Exception) {
        }
        altPopup = null
        altItems = emptyList()
        selectedAltIndex = -1
    }
}

/**
 * Lightweight ViewGroup laying out one keyboard row using exact pixel frames from
 * [KeyboardLayoutEngine]. Routes touches landing in the narrow visual gaps to the
 * nearest keycap so typing has zero dead zones.
 */
@SuppressLint("ViewConstructor")
class KeyboardRowView(
    context: Context,
    private val rowLayout: RowLayout,
    private val metrics: KeyboardMetrics,
    palette: KeyboardPalette,
    shiftActive: Boolean,
    capsLock: Boolean,
    imeAction: Int,
    listener: KeyListener,
) : ViewGroup(context) {

    private var activeTouchChild: View? = null

    init {
        clipChildren = false
        clipToPadding = false
        for ((idx, frame) in rowLayout.keys.withIndex()) {
            val view = KeyCapView(
                context = context,
                spec = frame.spec,
                metrics = metrics,
                palette = palette,
                shiftActive = shiftActive,
                capsLock = capsLock,
                imeAction = imeAction,
                listener = listener,
            )
            val leftChar = rowLayout.keys.getOrNull(idx - 1)?.spec?.takeIf {
                it.style == KeyStyle.LETTER && it.label.length == 1
            }?.label?.firstOrNull()
            val rightChar = rowLayout.keys.getOrNull(idx + 1)?.spec?.takeIf {
                it.style == KeyStyle.LETTER && it.label.length == 1
            }?.label?.firstOrNull()
            view.setNeighborChars(leftChar, rightChar)
            addView(view)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = metrics.contentWidthPx
        val h = rowLayout.rowHeightPx
        for (i in 0 until childCount) {
            val frame = rowLayout.keys[i]
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(frame.widthPx, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(frame.heightPx, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val frame = rowLayout.keys[i]
            getChildAt(i).layout(frame.leftPx, 0, frame.rightPx, frame.heightPx)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (childCount == 0) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val target = findNearestKey(ev.x)
                activeTouchChild = target
                val copy = MotionEvent.obtain(ev)
                copy.offsetLocation(-target.left.toFloat(), -target.top.toFloat())
                val handled = target.dispatchTouchEvent(copy)
                copy.recycle()
                return handled
            }
            else -> {
                val target = activeTouchChild ?: return super.dispatchTouchEvent(ev)
                val copy = MotionEvent.obtain(ev)
                copy.offsetLocation(-target.left.toFloat(), -target.top.toFloat())
                val handled = target.dispatchTouchEvent(copy)
                copy.recycle()
                if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                    activeTouchChild = null
                }
                return handled
            }
        }
    }

    private fun findNearestKey(x: Float): View {
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val dist = when {
                x < child.left -> child.left - x
                x > child.right -> x - child.right
                else -> 0f
            }
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = i
            }
        }
        return getChildAt(bestIdx)
    }
}

/**
 * Wraps the keyboard rows to provide lightweight Glide / Gesture Typing trail rendering
 * and capture without interfering with normal key taps, long-presses, Spacebar cursor
 * dragging, or Backspace swipe-delete.
 */
@SuppressLint("ViewConstructor")
class GlideKeyboardContainer(
    context: Context,
    private val density: Float,
    accentColor: Int,
    private val listener: KeyListener,
) : FrameLayout(context) {

    private val trailColor = accentColor
    private val trailPath = Path()
    // Parallel primitive buffers: recording a glide point must not allocate a Pair
    // on every MotionEvent, and the trail is tapered by age in dispatchDraw().
    private val pointX = FloatArray(MAX_TRAIL_POINTS)
    private val pointY = FloatArray(MAX_TRAIL_POINTS)
    private var pointCount = 0
    private val segmentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var startX = 0f
    private var startY = 0f
    private var trackingEligible = false
    private var gliding = false
    private val startThresholdPx = 28f * density

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!gliding || pointCount < 2) return
        // Gboard-style comet trail: older segments are thinner and fainter, the
        // head under the finger stays full strength. Reuses one Paint.
        val baseWidth = 6f * density
        var i = 1
        while (i < pointCount) {
            val t = i.toFloat() / (pointCount - 1)
            segmentPaint.strokeWidth = baseWidth * (0.35f + 0.65f * t)
            segmentPaint.color = KeyboardTheme.withAlpha(
                trailColor,
                (0x38 + (0xA0 * t)).roundToInt(),
            )
            canvas.drawLine(pointX[i - 1], pointY[i - 1], pointX[i], pointY[i], segmentPaint)
            i++
        }
        // Soft dot under the fingertip.
        segmentPaint.color = KeyboardTheme.withAlpha(trailColor, 0xE0)
        segmentPaint.style = Paint.Style.FILL
        canvas.drawCircle(pointX[pointCount - 1], pointY[pointCount - 1], baseWidth * 0.72f, segmentPaint)
        segmentPaint.style = Paint.Style.STROKE
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = ev.x
                startY = ev.y
                gliding = false
                pointCount = 0
                trackingEligible = listener.isGlideAllowedAt(ev.x, ev.y)
                if (trackingEligible) {
                    appendPoint(ev.x, ev.y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (trackingEligible && !gliding) {
                    val dist = hypot(ev.x - startX, ev.y - startY)
                    if (dist >= startThresholdPx) {
                        gliding = true
                        appendPoint(ev.x, ev.y)
                        invalidate()
                        return true
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                trackingEligible = false
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!gliding) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (pointCount == 0) {
                    appendPoint(event.x, event.y)
                    invalidate()
                    return true
                }
                val dx = event.x - pointX[pointCount - 1]
                val dy = event.y - pointY[pointCount - 1]
                if (hypot(dx, dy) >= 5f * density) {
                    appendPoint(event.x, event.y)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                // Snapshot into the List<Pair<...>> the listener contract needs;
                // this happens once per completed glide, not per touch move.
                val pts = ArrayList<Pair<Float, Float>>(pointCount)
                var i = 0
                while (i < pointCount) {
                    pts.add(pointX[i] to pointY[i])
                    i++
                }
                gliding = false
                trackingEligible = false
                pointCount = 0
                invalidate()
                listener.onGlidePath(pts)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                gliding = false
                trackingEligible = false
                pointCount = 0
                invalidate()
                return true
            }
        }
        return true
    }

    /** Appends a sample, dropping the oldest point once the buffer is full. */
    private fun appendPoint(x: Float, y: Float) {
        if (pointCount >= MAX_TRAIL_POINTS) {
            System.arraycopy(pointX, 1, pointX, 0, MAX_TRAIL_POINTS - 1)
            System.arraycopy(pointY, 1, pointY, 0, MAX_TRAIL_POINTS - 1)
            pointCount = MAX_TRAIL_POINTS - 1
        }
        pointX[pointCount] = x
        pointY[pointCount] = y
        pointCount++
    }

    private companion object {
        const val MAX_TRAIL_POINTS = 96
    }
}

internal enum class BubbleAnchor { LEFT, CENTER, RIGHT }

/**
 * Gboard-style connected teardrop / lollipop key-press preview bubble.
 *
 * Uses cubic Bezier concave waist curves joining the oversized upper balloon head
 * flush onto the pressed keycap stem so the thumb never hides the glyph.
 * Supports LEFT / CENTER / RIGHT edge anchoring so outer keys (`q`, `p`, `া`, `ক`)
 * never clip against the screen border.
 */
@SuppressLint("ViewConstructor")
internal class KeyPreviewBubbleView(
    context: Context,
    private val label: String,
    private val cornerHint: String,
    keyWidthPx: Int,
    keyHeightPx: Int,
    private val keyCornerRadiusPx: Float,
    private val density: Float,
    private val palette: KeyboardPalette,
    private val anchor: BubbleAnchor,
) : View(context) {

    private val padX = 12f * density
    val padTopPx = 10f * density
    private val padBottom = 10f * density

    private val headW = max(56f * density, keyWidthPx * 1.58f)
    private val headH = max(54f * density, keyHeightPx * 1.10f)
    private val neckH = 18f * density
    private val stemW = keyWidthPx.toFloat()
    private val stemH = keyHeightPx.toFloat()
    private val headR = minOf(headW, headH) * 0.47f
    private val stemR = keyCornerRadiusPx.coerceAtMost(stemW * 0.28f)

    val totalWidthPx: Int = (headW + 2f * padX).roundToInt()
    val totalHeightPx: Int = (headH + neckH + stemH + padTopPx + padBottom).roundToInt()

    private val headLeft: Float = padX
    private val headRight: Float = padX + headW
    private val headTop: Float = padTopPx
    private val headBottom: Float = padTopPx + headH

    val stemLeftPx: Float = when (anchor) {
        BubbleAnchor.LEFT -> padX
        BubbleAnchor.RIGHT -> totalWidthPx - padX - stemW
        BubbleAnchor.CENTER -> (totalWidthPx - stemW) / 2f
    }
    private val stemRight: Float = stemLeftPx + stemW
    val stemTopPx: Float = headBottom + neckH
    private val stemBottom: Float = stemTopPx + stemH

    private val bubblePath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = palette.popupBg
        // Token-driven shadow: a touch deeper in dark themes, soft and low in
        // light themes so the balloon lifts off the keys without a halo.
        setShadowLayer(
            if (palette.isDark) 6.5f * density else 5f * density,
            0f,
            if (palette.isDark) 2.5f * density else 2f * density,
            // Shadow tint comes from the theme's own key-shadow token, so dark,
            // AMOLED and every preset stay coherent (no hard-coded hex).
            KeyboardTheme.withAlpha(
                if (palette.isDark) palette.normalKeyShadow else palette.secondaryText,
                if (palette.isDark) 0x59 else 0x29,
            ),
        )
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1f, 0.75f * density)
        // Theme token (not a literal) so presets and AMOLED stay coherent.
        color = palette.popupStroke
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        color = palette.mainText
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            if (label.length <= 1 || label.startsWith("\u25CC")) 32f else 24f,
            resources.displayMetrics,
        )
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        color = KeyboardTheme.withAlpha(palette.secondaryText, 0xA8)
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            10.5f,
            resources.displayMetrics,
        )
    }

    init {
        // Software layer ensures smooth drop shadow along the concave Bezier silhouette on all APIs.
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        buildSilhouettePath()
    }

    private fun buildSilhouettePath() {
        val p = bubblePath
        p.reset()

        val topLeftR = headR
        val topRightR = headR

        // Start right after top-left rounded corner, walk clockwise.
        p.moveTo(headLeft + topLeftR, headTop)
        p.lineTo(headRight - topRightR, headTop)
        // Top-right corner
        p.quadTo(headRight, headTop, headRight, headTop + topRightR)

        // Right edge down to neck -> stem
        if (anchor == BubbleAnchor.RIGHT) {
            p.lineTo(stemRight, stemBottom - stemR)
        } else {
            val curveEndY = headBottom - headR * 0.24f
            p.lineTo(headRight, curveEndY)
            p.cubicTo(
                headRight, headBottom + neckH * 0.52f,
                stemRight, headBottom + neckH * 0.36f,
                stemRight, stemTopPx + 2f * density,
            )
            p.lineTo(stemRight, stemBottom - stemR)
        }

        // Bottom-right stem corner
        p.quadTo(stemRight, stemBottom, stemRight - stemR, stemBottom)
        // Bottom edge across stem
        p.lineTo(stemLeftPx + stemR, stemBottom)
        // Bottom-left stem corner
        p.quadTo(stemLeftPx, stemBottom, stemLeftPx, stemBottom - stemR)

        // Left edge up to head
        if (anchor == BubbleAnchor.LEFT) {
            p.lineTo(headLeft, headTop + topLeftR)
        } else {
            val curveStartY = headBottom - headR * 0.24f
            p.lineTo(stemLeftPx, stemTopPx + 2f * density)
            p.cubicTo(
                stemLeftPx, headBottom + neckH * 0.36f,
                headLeft, headBottom + neckH * 0.52f,
                headLeft, curveStartY,
            )
            p.lineTo(headLeft, headTop + topLeftR)
        }

        // Top-left corner
        p.quadTo(headLeft, headTop, headLeft + topLeftR, headTop)
        p.close()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(bubblePath, fillPaint)
        canvas.drawPath(bubblePath, strokePaint)

        val cx = (headLeft + headRight) / 2f
        val cy = (headTop + headBottom) / 2f + 1.5f * density
        val fm = textPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(label, cx, baseline, textPaint)

        if (cornerHint.isNotEmpty()) {
            val hPadX = headRight - 13.5f * density
            val hPadY = headTop + 10f * density - hintPaint.fontMetrics.ascent * 0.72f
            canvas.drawText(cornerHint, hPadX, hPadY, hintPaint)
        }
    }
}
