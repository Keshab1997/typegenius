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

internal fun TypeGeniusIME.openEmojiPanel(animate: Boolean = true) {
    showPanel(buildEmojiPanel(), PanelKind.EMOJI, animate = animate)
}


internal fun TypeGeniusIME.emojiListForTab(tab: EmojiTab): List<String> {
    if (emojiSearchQuery.isNotBlank()) return EmojiCatalog.search(emojiSearchQuery)
    return when (tab) {
        EmojiTab.RECENT -> ImePrefs.recentEmojis(this).ifEmpty {
            listOf("😀", "😂", "😊", "❤️", "👍", "🙏", "🔥", "🎉")
        }
        EmojiTab.SMILEYS -> EmojiCatalog.SMILEYS
        EmojiTab.HANDS -> EmojiCatalog.HANDS
        EmojiTab.HEARTS -> EmojiCatalog.HEARTS
        EmojiTab.FOOD -> EmojiCatalog.FOOD
        EmojiTab.OBJECTS -> EmojiCatalog.OBJECTS
        EmojiTab.KAOMOJI -> EmojiCatalog.KAOMOJI
    }
}


internal fun TypeGeniusIME.buildEmojiPanel(): View {
    val ime = this
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(palette.keyboardBg)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
    }
    val deleteBtn = iconButton(
        icon = KeyboardIcons.backspace(palette.secondaryText),
        desc = "Backspace",
        sizeDp = 44f,
        iconSizePx = dp(20f),
    ) { deleteOnce() }
    root.addView(panelHeader("Emoji", trailing = deleteBtn))

    // Quick keyword search bar (EN / BN / HI) right above tabs
    val searchScroll = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        setPadding(metrics.contentLeftPx + dp(6f), 0, metrics.contentLeftPx + dp(6f), dp(3f))
    }
    val searchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val searchChips = listOf("" to "All", "happy" to "happy", "love" to "love", "চা" to "চা", "ধন্যবাদ" to "thanks", "laugh" to "laugh", "fire" to "fire", "party" to "party", "food" to "food", "call" to "call", "money" to "money", "night" to "night")
    for ((q, lbl) in searchChips) {
        val active = emojiSearchQuery == q && q.isNotEmpty()
        searchRow.addView(
            TextView(this).apply {
                text = if (q.isEmpty()) "All" else "🔍 $lbl"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(if (active) palette.aiAccentText else palette.secondaryText)
                // Activated state uses the shared token so the selected search
                // chip reads identically in all six presets.
                background = KeyboardTheme.statefulRoundedActivated(
                    normalColor = palette.cardBg,
                    pressedColor = palette.chipPressedBg,
                    activatedColor = palette.aiTintBg,
                    radiusPx = dp(11f).toFloat(),
                    strokeColor = if (active) palette.aiAccentText else 0,
                    strokeWidthPx = if (active) max(1, dp(0.75f)) else 0,
                )
                isActivated = active
                setPadding(dp(8f), dp(3f), dp(8f), dp(3f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(5f) }
                setOnClickListener {
                    feedback(it)
                    emojiSearchQuery = q
                    openEmojiPanel(animate = false)
                }
            },
        )
    }
    searchScroll.addView(searchRow)
    root.addView(searchScroll)

    val tabScroll = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        setPadding(metrics.contentLeftPx + dp(6f), 0, metrics.contentLeftPx + dp(6f), dp(4f))
    }
    val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    for (tab in EmojiTab.entries) {
        val active = tab == activeEmojiTab
        val chip = TextView(this).apply {
            text = tab.label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (active) palette.aiAccentText else palette.secondaryText)
            // Active category tab: shared activated-pill token, readable in
            // light, dark, AMOLED and every colour preset.
            background = KeyboardTheme.statefulRoundedActivated(
                normalColor = palette.chipBg,
                pressedColor = palette.chipPressedBg,
                activatedColor = palette.aiTintBg,
                radiusPx = dp(14f).toFloat(),
                strokeColor = if (active) palette.aiAccentText else palette.dividerColor,
                strokeWidthPx = max(1, dp(0.75f)),
            )
            isActivated = active
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = dp(6f) }
            setOnClickListener {
                feedback(it)
                activeEmojiTab = tab
                openEmojiPanel(animate = false)
            }
        }
        tabRow.addView(chip)
    }
    tabScroll.addView(tabRow)
    root.addView(tabScroll)

    val scroll = ScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f,
        )
        setPadding(metrics.contentLeftPx + dp(4f), dp(2f), metrics.contentLeftPx + dp(4f), dp(6f))
    }
    val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val emojis = emojiListForTab(activeEmojiTab)
    val cellHeight = dp(46f)
    val isKaomojiTab = emojiSearchQuery.isBlank() && activeEmojiTab == EmojiTab.KAOMOJI
    val cols = if (isKaomojiTab) 4 else 8
    if (emojis.isEmpty()) {
        grid.addView(emptyStateCard("No emoji found. Try another category or search chip."))
    }
    if (activeEmojiTab == EmojiTab.RECENT && emojiSearchQuery.isBlank() && ImePrefs.recentEmojis(this).isEmpty()) {
        grid.addView(TextView(this).apply {
            text = "Recently used emoji will appear here · Try these to start"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(palette.secondaryText)
            setPadding(dp(8f), dp(4f), dp(8f), dp(8f))
        })
    }
    for (rowEmojis in emojis.chunked(cols)) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                cellHeight,
            )
        }
        for (i in 0 until cols) {
            val emoji = rowEmojis.getOrNull(i)
            val cell = TextView(this).apply {
                text = emoji.orEmpty()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isKaomojiTab) 12.5f else 21f)
                maxLines = 1
                gravity = Gravity.CENTER
                if (emoji != null) {
                    background = KeyboardTheme.statefulRounded(Color.TRANSPARENT, palette.iconRippleBg, dp(8f).toFloat())
                    setOnClickListener {
                        feedback(it)
                        currentInputConnection?.commitText(emoji, 1)
                        if (!isPrivate()) {
                            habits.recordEmoji(emoji)
                            schedulePersistHabits()
                            ImePrefs.addRecentEmoji(ime, emoji)
                        }
                        currentWord.clear()
                        updateSuggestions()
                    }
                }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }
            row.addView(cell)
        }
        grid.addView(row)
    }
    scroll.addView(grid)
    root.addView(scroll)
    return root
}

