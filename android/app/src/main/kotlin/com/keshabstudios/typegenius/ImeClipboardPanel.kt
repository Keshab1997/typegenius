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

internal fun TypeGeniusIME.registerClipListener() {
    if (clipListenerRegistered) return
    try {
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.addPrimaryClipChangedListener(clipChangedListener)
        clipListenerRegistered = true
    } catch (_: Exception) {
    }
}


internal fun TypeGeniusIME.handleClipboardChanged() {
    if (isPrivate()) return
    try {
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cb.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()?.take(500).orEmpty()
        if (text.isBlank()) return
        val otp = SmartUtilitiesEngine.detectOtp(text)
        if (otp != null) {
            // Keep OTP codes strictly transient — never save into persistent clipboard history!
            pendingOtp = otp
            pendingOtpAtMs = System.currentTimeMillis()
            updateSuggestions()
            return
        }
        if (!cfg.clipboardEnabled) return
        val history = ImePrefs.clipboardHistory(this)
        ImePrefs.recordClipTimestamp(this, text)
        if (text !in history) {
            history.add(0, text)
            ImePrefs.saveClipboardHistory(this, history)
        }
    } catch (_: Exception) {
    }
}


internal fun TypeGeniusIME.openClipboardPanel(animate: Boolean = true) {
    showPanel(buildClipboardPanel(), PanelKind.CLIPBOARD, animate = animate)
}


/** Firmer haptic for destructive clipboard actions (clear all / delete clip). */
private fun strongFeedback(ime: TypeGeniusIME, view: View?) {
    ImeFeedback.special(
        context = ime,
        view = view,
        haptics = ime.cfg.haptics,
        strengthMs = ime.cfg.hapticStrengthMs,
        sound = ime.cfg.sound,
    )
}


internal fun TypeGeniusIME.buildClipboardPanel(): View {
    val ime = this
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(palette.keyboardBg)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
    }
    val history = ImePrefs.clipboardHistory(this)
    val pinnedClips = ImePrefs.loadPinnedClips(this)
    if (!isPrivate() && cfg.clipboardEnabled) {
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val current = clipboard.primaryClip
            if (current != null && current.itemCount > 0) {
                val text = current.getItemAt(0).coerceToText(this)?.toString()?.take(500)
                if (!text.isNullOrBlank()) {
                    val otp = SmartUtilitiesEngine.detectOtp(text)
                    if (otp != null) {
                        pendingOtp = otp
                        pendingOtpAtMs = System.currentTimeMillis()
                    } else if (text !in history) {
                        ImePrefs.recordClipTimestamp(this, text)
                        history.add(0, text)
                        ImePrefs.saveClipboardHistory(this, history)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }
    val prunedHistory = SmartUtilitiesEngine.pruneExpiredClips(
        clips = history,
        timestamps = ImePrefs.loadClipTimestamps(this),
        pinned = pinnedClips.toSet(),
        expiryHours = cfg.clipboardExpiryHours,
    )
    if (prunedHistory.size != history.size) {
        ImePrefs.saveClipboardHistory(this, prunedHistory)
    }
    val rawMerged = (pinnedClips + prunedHistory.filterNot { it in pinnedClips }).distinct()
    val mergedClips = SmartUtilitiesEngine.filterClipsByTag(rawMerged, activeClipTag)
    val clearBtn = if (!isPrivate() && cfg.clipboardEnabled && prunedHistory.isNotEmpty()) {
        // Destructive affordance: the trash glyph carries the readable danger
        // token and a subtle tinted pill, so "clear history" never looks neutral.
        iconButton(
            icon = KeyboardIcons.trash(KeyboardTheme.dangerColor(palette)),
            desc = "Clear unpinned clipboard history",
            sizeDp = 44f,
            iconSizePx = dp(18f),
            tintedPill = true,
        ) {
            // iconButton's callback carries no view; the vibrator path does not
            // need one (it is only used as the performHapticFeedback fallback).
            strongFeedback(ime, null)
            ImePrefs.saveClipboardHistory(ime, emptyList())
            openClipboardPanel(animate = false)
        }
    } else {
        null
    }
    root.addView(panelHeader(if (incognitoMode) "Clipboard (Incognito)" else "Clipboard", trailing = clearBtn))

    if (!isPrivate() && cfg.clipboardEnabled && rawMerged.isNotEmpty()) {
        val tagScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(metrics.contentLeftPx + dp(8f), 0, metrics.contentLeftPx + dp(8f), dp(4f))
        }
        val tagRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (tag in SmartUtilitiesEngine.ClipTag.entries) {
            val active = activeClipTag == tag
            tagRow.addView(
                TextView(this).apply {
                    text = tag.label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(if (active) palette.aiAccentText else palette.secondaryText)
                    // Selected filter tag uses the shared activated pill token.
                    background = KeyboardTheme.statefulRoundedActivated(
                        normalColor = palette.cardBg,
                        pressedColor = palette.chipPressedBg,
                        activatedColor = palette.aiTintBg,
                        radiusPx = dp(11f).toFloat(),
                        strokeColor = if (active) palette.aiAccentText else palette.dividerColor,
                        strokeWidthPx = max(1, dp(0.75f)),
                    )
                    isActivated = active
                    setPadding(dp(9f), dp(3f), dp(9f), dp(3f))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { marginEnd = dp(5f) }
                    setOnClickListener {
                        feedback(it)
                        activeClipTag = tag
                        openClipboardPanel(animate = false)
                    }
                },
            )
        }
        tagScroll.addView(tagRow)
        root.addView(tagScroll)
    }

    val scroll = ScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f,
        )
        setPadding(metrics.contentLeftPx + dp(8f), dp(2f), metrics.contentLeftPx + dp(8f), dp(8f))
    }
    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    when {
        sensitive -> list.addView(emptyStateCard("Clipboard history is turned off in password fields."))
        incognitoMode -> list.addView(emptyStateCard("Incognito mode is on — clipboard capture is paused."))
        !cfg.clipboardEnabled -> list.addView(
            emptyStateCard("Clipboard history is off. Enable it in TypeGenius Settings → Clipboard."),
        )
        mergedClips.isEmpty() -> list.addView(emptyStateCard("Nothing copied yet. Copy text in any app to find it here."))
        else -> {
            var previousGroup = ""
            for (item in mergedClips.take(20)) {
                val group = if (item in pinnedClips) "PINNED" else "RECENT"
                if (group != previousGroup) {
                    list.addView(TextView(this).apply {
                        text = group
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        typeface = Typeface.DEFAULT_BOLD
                        // Section headers need real contrast, not the dimmest
                        // token; PINNED additionally carries the readable accent.
                        setTextColor(
                            if (group == "PINNED") palette.aiAccentText else palette.mainText,
                        )
                        letterSpacing = 0.06f
                        setPadding(dp(4f), dp(9f), 0, dp(6f))
                    })
                    previousGroup = group
                }
                val isPinned = item in pinnedClips
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = KeyboardTheme.statefulRounded(
                        palette.cardBg,
                        palette.chipPressedBg,
                        dp(10f).toFloat(),
                        if (isPinned) palette.aiAccentText else palette.dividerColor,
                        max(1, dp(0.75f)),
                    )
                    setPadding(dp(12f), dp(8f), dp(4f), dp(8f))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { bottomMargin = dp(6f) }
                    setOnClickListener {
                        feedback(it)
                        currentInputConnection?.commitText(item, 1)
                        currentWord.clear()
                        updateSuggestions()
                    }
                }
                card.addView(
                    TextView(this).apply {
                        text = if (isPinned) "★" else "☆"
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                        setTextColor(if (isPinned) palette.aiAccentText else palette.secondaryText)
                        gravity = Gravity.CENTER
                        contentDescription = if (isPinned) "Unpin clip" else "Pin clip"
                        layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f)).apply { marginEnd = dp(4f) }
                        setOnClickListener {
                            feedback(it)
                            val updated = ImePrefs.loadPinnedClips(ime)
                            if (isPinned) updated.remove(item) else updated.add(0, item)
                            ImePrefs.savePinnedClips(ime, updated)
                            openClipboardPanel(animate = false)
                        }
                    },
                )
                card.addView(
                    TextView(this).apply {
                        text = item
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        setTextColor(palette.mainText)
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    },
                )
                card.addView(
                    TextView(this).apply {
                        text = "×"
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                        // Destructive: readable danger token on a subtle tinted
                        // state so it is clearly the "remove" affordance.
                        setTextColor(KeyboardTheme.dangerColor(palette))
                        gravity = Gravity.CENTER
                        contentDescription = "Delete clip"
                        background = KeyboardTheme.statefulRounded(
                            KeyboardTheme.statusTint(palette, KeyboardTheme.STATUS_DANGER),
                            palette.iconRippleBg,
                            dp(16f).toFloat(),
                        )
                        layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f)).apply {
                            marginStart = dp(4f)
                        }
                        setOnClickListener {
                            strongFeedback(ime, it)
                            val updated = history.filterNot { entry -> entry == item }
                            ImePrefs.saveClipboardHistory(ime, updated)
                            openClipboardPanel(animate = false)
                        }
                    },
                )
                list.addView(card)
            }
        }
    }
    list.addView(TextView(this).apply {
        text = "Private on your device · Pinned clips stay until removed · Recent clips follow your expiry setting"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        // Privacy caption is a trust signal: keep it clearly readable.
        setTextColor(palette.secondaryText)
        setPadding(dp(4f), dp(10f), dp(4f), dp(8f))
    })
    scroll.addView(list)
    root.addView(scroll)
    return root
}

