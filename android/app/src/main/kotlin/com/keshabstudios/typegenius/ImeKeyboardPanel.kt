package com.keshabstudios.typegenius

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.max
import kotlin.math.roundToInt

/** Key area construction and one-handed mode. */

internal fun TypeGeniusIME.rebuildKeyboardPanel() {
    val panel = buildKeyboardPanel()
    keyboardPanelView = panel
    if (currentKind == PanelKind.KEYBOARD) {
        panelContainer?.removeAllViews()
        panelContainer?.addView(panel)
    }
}


internal fun TypeGeniusIME.buildKeyboardPanel(): View {
    val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val useOneHanded = !isLandscape && oneHandedMode != OneHandedMode.OFF && metrics.screenWidthPx > metrics.contentWidthPx

    val glideHost = GlideKeyboardContainer(
        context = this,
        density = metrics.density,
        accentColor = palette.aiAccent,
        listener = this,
    ).apply {
        layoutParams = LinearLayout.LayoutParams(metrics.contentWidthPx, metrics.keyAreaHeightPx)
    }

    val rowsStack = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setBackgroundColor(palette.keyboardBg)
        setPadding(0, metrics.topPadPx, 0, metrics.bottomPadPx)
        clipChildren = false
        clipToPadding = false
        layoutParams = FrameLayout.LayoutParams(
            metrics.contentWidthPx,
            metrics.keyAreaHeightPx,
        )
    }
    val rows = if (numpadMode && !symbols) {
        KeyboardLayoutEngine.buildNumpadRows(metrics, phoneMode = phoneNumpadMode)
    } else {
        KeyboardLayoutEngine.buildKeyboardRows(
            metrics = metrics,
            upper = shifted || capsLock,
            capsLock = capsLock,
            symbols = symbols,
            symbolPage = symbolPage,
            languageName = languageDisplayName(languageCode),
            languageCode = languageCode,
            bnNative = isBnNative(),
            hiNative = isHiNative(),
            adaptiveSpaceBoost = habits.adaptiveSpaceBoost(),
        )
    }
    // Cache exact letter centers & safe glide Y-bounds for GlideKeyboardContainer.
    val centers = LinkedHashMap<Char, Pair<Float, Float>>()
    var minLetterY = Float.MAX_VALUE
    var maxLetterY = 0f
    var row3Top = 0f
    val letterRowStart = if (metrics.numberRow && !symbols) 1 else 0
    for ((idx, r) in rows.withIndex()) {
        if (!symbols && idx in letterRowStart..(rows.lastIndex - 1)) {
            val rTop = r.keys.firstOrNull()?.topPx?.toFloat() ?: 0f
            val rBot = r.keys.firstOrNull()?.bottomPx?.toFloat() ?: 0f
            if (rTop < minLetterY) minLetterY = rTop
            if (rBot > maxLetterY) maxLetterY = rBot
            if (idx == rows.lastIndex - 1) row3Top = rTop
            for (k in r.keys) {
                if (k.spec.style == KeyStyle.LETTER && k.spec.label.length == 1) {
                    val c = k.spec.label[0].lowercaseChar()
                    if (c in 'a'..'z') {
                        centers[c] = (k.leftPx + k.widthPx / 2f) to (k.topPx + k.heightPx / 2f)
                    }
                }
            }
        }
    }
    lastGlideCenters = centers
    lastLetterRowTopY = if (minLetterY < Float.MAX_VALUE) minLetterY else 0f
    lastLetterRowBottomY = maxLetterY
    lastRow3TopY = row3Top

    val imeAction = currentImeAction()
    for ((index, rowLayout) in rows.withIndex()) {
        val rowView = KeyboardRowView(
            context = this,
            rowLayout = rowLayout,
            metrics = metrics,
            palette = palette,
            shiftActive = shifted,
            capsLock = capsLock,
            imeAction = imeAction,
            listener = this,
        ).apply {
            layoutParams = LinearLayout.LayoutParams(metrics.contentWidthPx, rowLayout.rowHeightPx)
        }
        rowsStack.addView(rowView)
        if (index < rows.lastIndex) {
            rowsStack.addView(verticalGap(metrics.vGapPx))
        }
    }
    glideHost.addView(rowsStack)

    if (!useOneHanded) {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(palette.keyboardBg)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                metrics.keyAreaHeightPx,
            )
            addView(glideHost)
        }
    }

    // One-handed mode: a slim side rail opposite the thumb side carrying
    // Expand (full width), Swap side and cursor controls.
    val rail = buildOneHandedRail(useOneHanded, oneHandedMode, metrics)
    return LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setBackgroundColor(palette.keyboardBg)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            metrics.keyAreaHeightPx,
        )
        if (oneHandedMode == OneHandedMode.LEFT) {
            addView(glideHost)
            addView(rail)
        } else {
            addView(rail)
            addView(glideHost)
        }
    }
}

/** Minimum accessible touch target, in dp. */
private const val RAIL_MIN_TARGET_DP = 44f

/** Widest a single rail button may grow, in dp. */
private const val RAIL_MAX_BUTTON_DP = 56f

/** Hairline separator thickness, in dp. */
private const val RAIL_HAIRLINE_DP = 1f

/**
 * Builds the one-handed side rail.
 *
 * Layout (top to bottom): Expand keyboard / Swap side, then a hairline, then
 * cursor-left and cursor-right when the rail is wide enough to host four
 * comfortably sized targets. Every control is at least 44x44dp, the rail never
 * gets narrower than one full target (so landscape and 320dp screens stay
 * usable), and all colours come from [KeyboardTheme] tokens.
 */
private fun TypeGeniusIME.buildOneHandedRail(
    useOneHanded: Boolean,
    mode: OneHandedMode,
    metrics: KeyboardMetrics,
): View {
    val palette = palette
    val density = metrics.density
    val gapPx = dp(4f)

    // Space left over beside the keyboard. On very narrow screens fall back to
    // the minimum target width so the controls never shrink below 44dp.
    val available = (metrics.screenWidthPx - metrics.contentWidthPx).coerceAtLeast(dp(RAIL_MIN_TARGET_DP))
    // Never let the rail eat more than ~34% of the screen: the keys matter more.
    val maxRail = (metrics.screenWidthPx * 0.34f).roundToInt().coerceAtLeast(dp(RAIL_MIN_TARGET_DP))
    val railWidth = available.coerceAtMost(maxRail)

    val buttonW = railWidth
        .minus(dp(8f))
        .coerceIn(dp(RAIL_MIN_TARGET_DP), dp(RAIL_MAX_BUTTON_DP))
        .coerceAtMost(railWidth)
    val buttonH = dp(RAIL_MIN_TARGET_DP)

    val isLeft = mode == OneHandedMode.LEFT
    val rail = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(palette.keyboardBg)
        layoutParams = LinearLayout.LayoutParams(railWidth, metrics.keyAreaHeightPx)
        val padV = dp(6f)
        setPadding(0, padV, 0, padV)
    }

    /** One rail control: 44dp minimum, crisp pill, token colours, a11y label. */
    fun railButton(
        glyph: String,
        desc: String,
        emphasized: Boolean,
        onClick: () -> Unit,
    ): TextView = TextView(this).apply {
        text = glyph
        contentDescription = desc
        gravity = Gravity.CENTER
        includeFontPadding = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setTextColor(if (emphasized) palette.aiAccentText else palette.secondaryText)
        isClickable = true
        isFocusable = false
        isHapticFeedbackEnabled = false
        background = KeyboardTheme.statefulRounded(
            if (emphasized) palette.aiTintBg else palette.cardBg,
            if (emphasized) palette.aiTintPressedBg else palette.chipPressedBg,
            dp(14f).toFloat(),
            if (emphasized) palette.aiAccentText else palette.dividerColor,
            max(1, dp(RAIL_HAIRLINE_DP)),
        )
        minWidth = dp(RAIL_MIN_TARGET_DP)
        minHeight = dp(RAIL_MIN_TARGET_DP)
        layoutParams = LinearLayout.LayoutParams(buttonW, buttonH).apply {
            topMargin = gapPx
            bottomMargin = gapPx
            gravity = Gravity.CENTER_HORIZONTAL
        }
        setOnClickListener {
            feedback(it)
            onClick()
        }
    }

    // Expand: leave one-handed mode and return to the full-width keyboard.
    rail.addView(
        railButton(
            glyph = "⤢",
            desc = "Full width keyboard",
            emphasized = false,
        ) { applyOneHandedMode(OneHandedMode.OFF) },
    )
    // Swap: move the whole keyboard to the other thumb.
    rail.addView(
        railButton(
            glyph = if (isLeft) "→" else "←",
            desc = if (isLeft) "Move keyboard to the right" else "Move keyboard to the left",
            emphasized = true,
        ) {
            applyOneHandedMode(if (isLeft) OneHandedMode.RIGHT else OneHandedMode.LEFT)
        },
    )

    // Cursor keys: only when the rail is genuinely wide enough for four 44dp
    // targets, so landscape / narrow screens keep a clean two-button rail.
    val fitsCursorKeys = railWidth >= dp(RAIL_MIN_TARGET_DP + 8f) &&
        metrics.keyAreaHeightPx >= (buttonH * 4) + dp(28f)
    if (fitsCursorKeys) {
        rail.addView(
            View(this).apply {
                setBackgroundColor(palette.dividerColor)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(
                    (buttonW * 0.5f).roundToInt().coerceAtLeast(1),
                    max(1, dp(RAIL_HAIRLINE_DP)),
                ).apply {
                    topMargin = gapPx
                    bottomMargin = gapPx
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            },
        )
        val cursorRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        cursorRow.addView(
            railButton(
                glyph = "‹",
                desc = "Move cursor left",
                emphasized = false,
            ) { currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)) },
        )
        cursorRow.addView(
            railButton(
                glyph = "›",
                desc = "Move cursor right",
                emphasized = false,
            ) { currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)) },
        )
        rail.addView(cursorRow)
    }

    // Crisp visual separation between the keyboard and the rail: a hairline on
    // the edge that touches the keys.
    val hairline = View(this).apply {
        setBackgroundColor(palette.dividerColor)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(
            max(1, dp(RAIL_HAIRLINE_DP)),
            (metrics.keyAreaHeightPx - dp(16f)).coerceAtLeast(1),
        ).apply {
            gravity = Gravity.CENTER_VERTICAL
        }
    }
    return LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setBackgroundColor(palette.keyboardBg)
        layoutParams = LinearLayout.LayoutParams(railWidth, metrics.keyAreaHeightPx)
        if (isLeft) {
            // Rail sits to the right of the keyboard -> hairline on its left edge.
            addView(hairline)
            addView(rail, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        } else {
            addView(rail, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            addView(hairline)
        }
    }
}


internal fun TypeGeniusIME.applyOneHandedMode(mode: OneHandedMode) {
    oneHandedMode = mode
    cfg = cfg.copy(oneHandedMode = mode.name)
    ImePrefs.saveOneHandedMode(this, mode.name)
    refreshThemeAndGeometry(force = true)
    if (currentKind == PanelKind.KEYBOARD) showKeyboard()
}
