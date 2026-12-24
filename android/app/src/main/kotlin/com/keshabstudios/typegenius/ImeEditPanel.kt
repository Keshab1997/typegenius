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
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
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


/** Extracted from TypeGeniusIME.kt for easier maintenance. */

internal fun TypeGeniusIME.openEditPanel(animate: Boolean = true) {
    showPanel(buildEditPanel(), PanelKind.EDIT, animate = animate)
}


/** Firmer haptic for actions that remove text from the field (Cut). */
private fun TypeGeniusIME.strongFeedback(view: View) {
    ImeFeedback.special(
        context = this,
        view = view,
        haptics = cfg.haptics,
        strengthMs = cfg.hapticStrengthMs,
        sound = cfg.sound,
    )
}


internal fun TypeGeniusIME.buildEditPanel(): View {
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(palette.keyboardBg)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
    }
    val selChip = TextView(this).apply {
        text = if (editSelectMode) "Select: ON" else "Select: OFF"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        typeface = suggestionPrimaryFont
        setTextColor(if (editSelectMode) palette.aiAccentText else palette.secondaryText)
        // Selection mode is a real toggle, so it uses the shared activated pill.
        background = KeyboardTheme.statefulRoundedActivated(
            normalColor = palette.chipBg,
            pressedColor = palette.chipPressedBg,
            activatedColor = palette.aiTintBg,
            radiusPx = dp(12f).toFloat(),
            strokeColor = if (editSelectMode) palette.aiAccentText else palette.dividerColor,
            strokeWidthPx = max(1, dp(0.75f)),
        )
        isActivated = editSelectMode
        minHeight = dp(44f)
        gravity = Gravity.CENTER
        setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        setOnClickListener {
            feedback(it)
            editSelectMode = !editSelectMode
            openEditPanel(animate = false)
        }
    }
    root.addView(panelHeader("Text Edit", trailing = selChip))

    fun sendNavKey(keyCode: Int, withCtrl: Boolean = false) {
        val ic = currentInputConnection ?: return
        if (composingActive) {
            ic.finishComposingText()
            composingActive = false
        }
        val meta = (if (editSelectMode) KeyEvent.META_SHIFT_ON else 0) or
            (if (withCtrl) KeyEvent.META_CTRL_ON else 0)
        val now = System.currentTimeMillis()
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta))
    }

    /**
     * One edit action. [accent] marks cursor movement (the panel's primary job);
     * [destructive] marks actions that remove text from the field, which get the
     * subtle danger affordance shared with Delete elsewhere.
     */
    fun editBtn(label: String, accent: Boolean = false, destructive: Boolean = false, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        typeface = suggestionPrimaryFont
        gravity = Gravity.CENTER
        setTextColor(
            when {
                destructive -> KeyboardTheme.dangerColor(palette)
                accent -> palette.aiAccentText
                else -> palette.mainText
            },
        )
        background = KeyboardTheme.statefulRounded(
            when {
                destructive -> KeyboardTheme.statusTint(palette, KeyboardTheme.STATUS_DANGER)
                accent -> palette.aiTintBg
                else -> palette.cardBg
            },
            palette.chipPressedBg,
            dp(18f).toFloat(),
            when {
                destructive -> KeyboardTheme.dangerColor(palette)
                else -> palette.dividerColor
            },
            max(1, dp(0.75f)),
        )
        layoutParams = LinearLayout.LayoutParams(0, dp(48f), 1f).apply {
            marginStart = dp(3f)
            marginEnd = dp(3f)
        }
        setOnClickListener {
            // Cut removes text from the field, so it gets the firmer tap.
            if (destructive) strongFeedback(it) else feedback(it)
            onClick()
        }
    }

    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(metrics.contentLeftPx + dp(8f), dp(6f), metrics.contentLeftPx + dp(8f), dp(8f))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
    }

    val rowTop = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8f) }
    }
    rowTop.addView(editBtn("Home") { sendNavKey(KeyEvent.KEYCODE_MOVE_HOME) })
    rowTop.addView(editBtn("↑", accent = true) { sendNavKey(KeyEvent.KEYCODE_DPAD_UP) })
    rowTop.addView(editBtn("End") { sendNavKey(KeyEvent.KEYCODE_MOVE_END) })
    rowTop.addView(editBtn("Undo") { sendNavKey(KeyEvent.KEYCODE_Z, withCtrl = true) })
    body.addView(TextView(this).apply {
        text = "CURSOR & SELECTION"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTextColor(palette.secondaryText)
        setPadding(dp(4f), 0, 0, dp(6f))
    })
    body.addView(rowTop)

    val rowMid = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8f) }
    }
    rowMid.addView(editBtn("←", accent = true) { sendNavKey(KeyEvent.KEYCODE_DPAD_LEFT) })
    rowMid.addView(editBtn("↓", accent = true) { sendNavKey(KeyEvent.KEYCODE_DPAD_DOWN) })
    rowMid.addView(editBtn("→", accent = true) { sendNavKey(KeyEvent.KEYCODE_DPAD_RIGHT) })
    rowMid.addView(editBtn("Redo") { sendNavKey(KeyEvent.KEYCODE_Y, withCtrl = true) })
    body.addView(rowMid)

    val rowAct = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }
    rowAct.addView(editBtn("Select All") {
        currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
    })
    rowAct.addView(editBtn("Copy") {
        currentInputConnection?.performContextMenuAction(android.R.id.copy)
    })
    rowAct.addView(editBtn("Cut", destructive = true) {
        currentInputConnection?.performContextMenuAction(android.R.id.cut)
    })
    rowAct.addView(editBtn("Paste") {
        currentInputConnection?.performContextMenuAction(android.R.id.paste)
    })
    body.addView(TextView(this).apply {
        text = "TEXT ACTIONS"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTextColor(palette.secondaryText)
        setPadding(dp(4f), dp(8f), 0, dp(6f))
    })
    body.addView(rowAct)

    root.addView(body)
    return root
}

