package com.keshabstudios.typegenius

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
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
    private val shadowHeightPx = max(1, ((if (palette.isDark) 1.0f else 1.25f) * density).roundToInt())
    private val cornerPx = metrics.cornerRadiusPx.toFloat()

    private val normalBg: Drawable
    private val pressedBg: Drawable
    private val iconDrawable: Drawable?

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

        normalBg = KeyboardTheme.keyCapDrawable(baseFill, shadowCol, cornerPx, shadowHeightPx)
        pressedBg = KeyboardTheme.keyCapDrawable(pressFill, shadowCol, cornerPx, shadowHeightPx)

        val fgColor = when (spec.style) {
            KeyStyle.ENTER -> palette.enterIconColor
            KeyStyle.SHIFT -> if (shiftActive || capsLock) palette.aiAccent else palette.mainText
            KeyStyle.SPACE -> palette.secondaryText
            KeyStyle.SPECIAL -> palette.mainText
            else -> palette.mainText
        }

        labelPaint.color = fgColor
        labelPaint.textSize = sp(
            when (spec.style) {
                KeyStyle.LETTER -> if (spec.label.length > 2) metrics.specialTextSp else metrics.letterTextSp
                KeyStyle.NUMBER -> metrics.numberTextSp
                KeyStyle.SPACE -> metrics.spaceLabelSp
                KeyStyle.SPECIAL -> metrics.specialTextSp
                KeyStyle.PUNCT -> metrics.letterTextSp
                else -> metrics.specialTextSp
            },
        )
        if (spec.style == KeyStyle.SPECIAL || spec.style == KeyStyle.SPACE) {
            labelPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        hintPaint.color = KeyboardTheme.withAlpha(palette.secondaryText, 0xAD)
        hintPaint.textSize = sp(metrics.hintTextSp)

        iconDrawable = when (spec.icon) {
            KeyIcon.SHIFT -> KeyboardIcons.shift(fgColor, shiftActive, capsLock)
            KeyIcon.BACKSPACE -> KeyboardIcons.backspace(fgColor)
            KeyIcon.EMOJI -> KeyboardIcons.emoji(palette.secondaryText)
            KeyIcon.GLOBE -> KeyboardIcons.globe(palette.secondaryText)
            KeyIcon.ENTER -> KeyboardIcons.enter(palette.enterIconColor, imeAction)
            KeyIcon.NONE -> null
        }
    }

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    override fun onDraw(canvas: Canvas) {
        val bg = if (keyPressed) pressedBg else normalBg
        bg.setBounds(0, 0, width, height)
        bg.draw(canvas)

        val faceHeight = height - shadowHeightPx
        val cx = width / 2f
        val cy = faceHeight / 2f

        if (spec.hint.isNotEmpty() && width >= (24 * density)) {
            val padEnd = (4.5f * density)
            val padTop = (3.4f * density) - hintPaint.fontMetrics.ascent * 0.82f
            canvas.drawText(spec.hint, width - padEnd, padTop, hintPaint)
        }

        if (iconDrawable != null) {
            val iconSize = metrics.keyIconSizePx.coerceAtMost((minOf(width, faceHeight) * 0.62f).roundToInt())
            val half = iconSize / 2
            val top = (cy - half).roundToInt()
            val left = (cx - half).roundToInt()
            iconDrawable.setBounds(left, top, left + iconSize, top + iconSize)
            iconDrawable.draw(canvas)
        } else if (spec.label.isNotEmpty()) {
            val fm = labelPaint.fontMetrics
            // Optical vertical centering slightly accounts for baseline metrics on Latin & Indic scripts.
            val baseline = cy - (fm.ascent + fm.descent) / 2f
            canvas.drawText(spec.label, cx, baseline, labelPaint)
        }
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
                invalidate()
                animate().cancel()
                animate().scaleX(0.955f).scaleY(0.955f).setDuration(35L).start()
                listener.onKeyPressFeedback(this)

                if (listener.isKeyPreviewEnabled() &&
                    (spec.style == KeyStyle.LETTER || spec.style == KeyStyle.NUMBER) &&
                    spec.label.isNotEmpty()
                ) {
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
                dismissPreviewPopup()
                val wasAlt = altPopup != null
                val chosenAlt = if (wasAlt && selectedAltIndex in spec.alternates.indices) {
                    spec.alternates[selectedAltIndex]
                } else {
                    null
                }
                dismissAlternatePopup()
                resetVisualState()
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
        handler.removeCallbacks(longPressRunnable)
        dismissPreviewPopup()
        dismissAlternatePopup()
        super.onDetachedFromWindow()
    }

    private fun showPreviewPopup() {
        if (!isAttachedToWindow || width <= 0 || height <= 0) return
        dismissPreviewPopup()
        val bubbleW = max((46 * density).roundToInt(), (width * 1.25f).roundToInt())
        val bubbleH = max((52 * density).roundToInt(), (height * 1.08f).roundToInt())
        val tv = TextView(context).apply {
            text = spec.label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setTextColor(palette.mainText)
            background = KeyboardTheme.roundedRect(
                palette.popupBg,
                10 * density,
                palette.popupStroke,
                max(1, (0.75f * density).roundToInt()),
            )
            elevation = 8 * density
        }
        val popup = PopupWindow(tv, bubbleW, bubbleH, false).apply {
            isOutsideTouchable = false
            isTouchable = false
        }
        previewPopup = popup
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val desiredX = loc[0] + width / 2 - bubbleW / 2
        val maxX = resources.displayMetrics.widthPixels - bubbleW - (4 * density).roundToInt()
        val xOff = desiredX.coerceIn((4 * density).roundToInt(), maxX.coerceAtLeast((4 * density).roundToInt()))
        val yOff = (loc[1] - bubbleH - (4 * density).roundToInt()).coerceAtLeast(0)
        try {
            popup.showAtLocation(this, Gravity.TOP or Gravity.START, xOff, yOff)
        } catch (_: Exception) {
            dismissPreviewPopup()
        }
    }

    private fun dismissPreviewPopup() {
        try {
            previewPopup?.dismiss()
        } catch (_: Exception) {
        }
        previewPopup = null
    }

    private fun resetVisualState() {
        keyPressed = false
        invalidate()
        animate().cancel()
        animate().scaleX(1f).scaleY(1f).setDuration(60L).start()
    }

    private fun showAlternatePopup() {
        val alts = spec.alternates
        if (alts.isEmpty() || !isAttachedToWindow) return
        selectedAltIndex = 0
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            val padH = (6 * density).roundToInt()
            val padV = (5 * density).roundToInt()
            setPadding(padH, padV, padH, padV)
            background = KeyboardTheme.roundedRect(
                palette.popupBg,
                (10 * density),
                palette.popupStroke,
                max(1, (0.75f * density).roundToInt()),
            )
            elevation = 6 * density
        }
        val itemViews = ArrayList<TextView>(alts.size)
        val hasWideLabels = alts.any { it.length >= 4 }
        val itemW = max((32 * density).roundToInt(), width)
        val itemH = (36 * density).roundToInt()
        val padWideH = (10 * density).roundToInt()
        for ((idx, ch) in alts.withIndex()) {
            val tv = TextView(context).apply {
                text = ch
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (hasWideLabels) 13f else 17f)
                maxLines = 1
                gravity = Gravity.CENTER
                if (hasWideLabels) setPadding(padWideH, 0, padWideH, 0)
                setTextColor(if (idx == 0) palette.enterIconColor else palette.mainText)
                background = if (idx == 0) {
                    KeyboardTheme.roundedRect(palette.aiAccent, 7 * density)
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
                views[i].background = if (active) {
                    KeyboardTheme.roundedRect(palette.aiAccent, 7 * density)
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

    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = KeyboardTheme.withAlpha(accentColor, 0xCC)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 6f * density
    }
    private val trailPath = Path()
    private val recordedPoints = ArrayList<Pair<Float, Float>>(64)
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
        if (gliding && !trailPath.isEmpty) {
            canvas.drawPath(trailPath, trailPaint)
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = ev.x
                startY = ev.y
                gliding = false
                trailPath.reset()
                recordedPoints.clear()
                trackingEligible = listener.isGlideAllowedAt(ev.x, ev.y)
                if (trackingEligible) {
                    recordedPoints.add(ev.x to ev.y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (trackingEligible && !gliding) {
                    val dist = hypot(ev.x - startX, ev.y - startY)
                    if (dist >= startThresholdPx) {
                        gliding = true
                        trailPath.moveTo(startX, startY)
                        trailPath.lineTo(ev.x, ev.y)
                        recordedPoints.add(ev.x to ev.y)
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
                val last = recordedPoints.lastOrNull()
                if (last == null || hypot(event.x - last.first, event.y - last.second) >= 5f * density) {
                    recordedPoints.add(event.x to event.y)
                    trailPath.lineTo(event.x, event.y)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val pts = recordedPoints.toList()
                gliding = false
                trackingEligible = false
                trailPath.reset()
                recordedPoints.clear()
                invalidate()
                listener.onGlidePath(pts)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                gliding = false
                trackingEligible = false
                trailPath.reset()
                recordedPoints.clear()
                invalidate()
                return true
            }
        }
        return true
    }
}
