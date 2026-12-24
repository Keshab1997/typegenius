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

    // One-handed mode: dock slim Flip (⇄) + Full Width (⤢) controls opposite the thumb side.
    val dockWidth = (metrics.screenWidthPx - metrics.contentWidthPx).coerceAtLeast(dp(36f))
    val dock = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(palette.keyboardBg)
        layoutParams = LinearLayout.LayoutParams(dockWidth, metrics.keyAreaHeightPx)
    }
    fun dockBtn(label: String, desc: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
        setTextColor(palette.secondaryText)
        gravity = Gravity.CENTER
        contentDescription = desc
        background = KeyboardTheme.statefulRounded(palette.cardBg, palette.chipPressedBg, dp(16f).toFloat())
        layoutParams = LinearLayout.LayoutParams(kotlin.math.min(dp(40f), dockWidth - dp(8f)), dp(44f)).apply {
            topMargin = dp(8f)
            bottomMargin = dp(8f)
        }
        setOnClickListener {
            feedback(it)
            onClick()
        }
    }
    dock.addView(dockBtn("⤢", "Full width keyboard") { applyOneHandedMode(OneHandedMode.OFF) })
    dock.addView(
        dockBtn(if (oneHandedMode == OneHandedMode.LEFT) "→" else "←", "Switch hand side") {
            applyOneHandedMode(if (oneHandedMode == OneHandedMode.LEFT) OneHandedMode.RIGHT else OneHandedMode.LEFT)
        },
    )
    return LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setBackgroundColor(palette.keyboardBg)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            metrics.keyAreaHeightPx,
        )
        if (oneHandedMode == OneHandedMode.LEFT) {
            addView(glideHost)
            addView(dock)
        } else {
            addView(dock)
            addView(glideHost)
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
