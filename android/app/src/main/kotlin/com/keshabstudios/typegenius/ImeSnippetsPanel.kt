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

/** Firmer haptic for destructive actions (reset habits / delete snippet / delete macro). */
private fun TypeGeniusIME.strongFeedback(view: View) {
    ImeFeedback.special(
        context = this,
        view = view,
        haptics = cfg.haptics,
        strengthMs = cfg.hapticStrengthMs,
        sound = cfg.sound,
    )
}


internal fun TypeGeniusIME.openSnippetsPanel(animate: Boolean = true) {
    showPanel(buildSnippetsPanel(), PanelKind.SNIPPETS, animate = animate)
}


internal fun TypeGeniusIME.buildSnippetsPanel(): View {
    val ime = this
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(palette.keyboardBg)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
    }
    val resetBtn = TextView(this).apply {
        text = "Reset habits"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        // Wipes on-device learning, so it carries the subtle danger token.
        setTextColor(KeyboardTheme.dangerColor(palette))
        background = KeyboardTheme.statefulRounded(
            KeyboardTheme.statusTint(palette, KeyboardTheme.STATUS_DANGER),
            palette.chipPressedBg,
            dp(16f).toFloat(),
        )
        minHeight = dp(40f)
        gravity = Gravity.CENTER
        setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
        setOnClickListener {
            strongFeedback(it)
            habits.reset()
            habitsDirty = false
            cachedRecentWords.clear()
            ImePrefs.clearHabits(ime)
            Toast.makeText(ime, "Learned habits cleared.", Toast.LENGTH_SHORT).show()
            updateSuggestions()
            openSnippetsPanel(animate = false)
        }
    }
    root.addView(panelHeader("Snippets & Habits", trailing = resetBtn))

    val scroll = ScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f,
        )
        setPadding(metrics.contentLeftPx + dp(8f), dp(2f), metrics.contentLeftPx + dp(8f), dp(8f))
    }
    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    if (sensitive) {
        list.addView(emptyStateCard("Snippets are unavailable in password fields to protect your privacy."))
        scroll.addView(list)
        root.addView(scroll)
        return root
    }

    // Pin current clipboard item into quick snippets (never passwords!)
    val pinBtn = TextView(this).apply {
        text = "+ Pin latest copied text as snippet"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        typeface = suggestionPrimaryFont
        setTextColor(palette.aiAccentText)
        gravity = Gravity.CENTER
        background = KeyboardTheme.statefulRounded(palette.aiTintBg, palette.chipPressedBg, dp(16f).toFloat())
        setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(8f) }
        setOnClickListener {
            feedback(it)
            try {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = clipboard.primaryClip?.getItemAt(0)?.coerceToText(ime)?.toString()?.trim()?.take(200)
                if (clip.isNullOrBlank()) {
                    Toast.makeText(ime, "Copy text first, then tap to pin.", Toast.LENGTH_SHORT).show()
                } else {
                    val current = ImePrefs.loadSnippets(ime)
                    current.remove(clip)
                    current.add(0, clip)
                    ImePrefs.saveSnippets(ime, current)
                    openSnippetsPanel(animate = false)
                }
            } catch (_: Exception) {
            }
        }
    }
    list.addView(pinBtn)

    val stats = TextView(this).apply {
        text = "On-device learning: ${habits.learnedWordCount} words · ${habits.learnedPhraseCount} phrases · Context: ${appContext.badge}"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        setTextColor(palette.secondaryText)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(8f) }
    }
    list.addView(stats)

    val pinned = ImePrefs.loadSnippets(this)
    val merged = (pinned + habits.topShortcuts(languageCode, appContext)).distinct()
    if (merged.isEmpty()) list.addView(emptyStateCard("No snippets yet. Copy text and tap Pin above to save a reusable phrase."))
    for (item in merged.take(18)) {
        val isPinned = item in pinned
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = KeyboardTheme.statefulRounded(
                palette.cardBg,
                palette.chipPressedBg,
                dp(16f).toFloat(),
                palette.dividerColor,
                max(1, dp(0.75f)),
            )
            setPadding(dp(12f), dp(8f), dp(4f), dp(8f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6f) }
            setOnClickListener {
                feedback(it)
                val suffix = if (item.endsWith(" ")) "" else " "
                currentInputConnection?.commitText("$item$suffix", 1)
                if (SuggestionCorpus.isEmojiCandidate(item)) {
                    habits.recordEmoji(item)
                    schedulePersistHabits()
                }
                currentWord.clear()
                updateSuggestions()
            }
        }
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
        if (isPinned) {
            card.addView(
                TextView(this).apply {
                    text = "×"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    setTextColor(KeyboardTheme.dangerColor(palette))
                    gravity = Gravity.CENTER
                    contentDescription = "Delete snippet"
                    background = KeyboardTheme.statefulRounded(
                        KeyboardTheme.statusTint(palette, KeyboardTheme.STATUS_DANGER),
                        palette.iconRippleBg,
                        dp(16f).toFloat(),
                    )
                    layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
                    setOnClickListener {
                        strongFeedback(it)
                        val updated = pinned.filterNot { entry -> entry == item }
                        ImePrefs.saveSnippets(ime, updated)
                        openSnippetsPanel(animate = false)
                    }
                },
            )
        }
        list.addView(card)
    }
    val macroSectionTitle = TextView(this).apply {
        text = "Shortcode Macros (type code + Space)"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = suggestionPrimaryFont
        setTextColor(palette.mainText)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = dp(8f)
            bottomMargin = dp(6f)
        }
    }
    list.addView(macroSectionTitle)

    // Create a custom macro cleanly from the last typed word + current clipboard text!
    val addMacroBtn = TextView(this).apply {
        text = "+ Save last typed word as macro for clipboard"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = suggestionPrimaryFont
        setTextColor(palette.aiAccentText)
        gravity = Gravity.CENTER
        background = KeyboardTheme.statefulRounded(palette.aiTintBg, palette.chipPressedBg, dp(16f).toFloat())
        setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(6f) }
        setOnClickListener {
            feedback(it)
            try {
                val code = wordBeforeCursor().trim().lowercase()
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = clipboard.primaryClip?.getItemAt(0)?.coerceToText(ime)?.toString()?.trim()?.take(200)
                when {
                    code.length < 2 -> Toast.makeText(ime, "Type a 2+ letter code (e.g. addr) first.", Toast.LENGTH_SHORT).show()
                    clip.isNullOrBlank() -> Toast.makeText(ime, "Copy the expansion text first.", Toast.LENGTH_SHORT).show()
                    else -> {
                        customMacros.removeAll { m -> m.trigger.equals(code, ignoreCase = true) }
                        customMacros.add(0, TextMacro(code, clip))
                        ImePrefs.saveMacros(ime, TypingExperienceEngine.serializeMacros(customMacros))
                        Toast.makeText(ime, "Macro saved: $code → ${clip.take(24)}", Toast.LENGTH_SHORT).show()
                        openSnippetsPanel(animate = false)
                    }
                }
            } catch (_: Exception) {
            }
        }
    }
    list.addView(addMacroBtn)

    val allMacros = customMacros + TypingExperienceEngine.DEFAULT_MACROS
    for (macro in allMacros.take(12)) {
        val isCustom = macro in customMacros
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = KeyboardTheme.statefulRounded(
                palette.cardBg,
                palette.chipPressedBg,
                dp(16f).toFloat(),
                palette.dividerColor,
                max(1, dp(0.75f)),
            )
            setPadding(dp(12f), dp(7f), dp(4f), dp(7f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(5f) }
            setOnClickListener {
                feedback(it)
                currentInputConnection?.commitText("${macro.expansion} ", 1)
                currentWord.clear()
                updateSuggestions()
            }
        }
        row.addView(
            TextView(this).apply {
                text = "${macro.trigger} → ${macro.expansion}"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.mainText)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            },
        )
        if (isCustom) {
            row.addView(
                TextView(this).apply {
                    text = "×"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    setTextColor(KeyboardTheme.dangerColor(palette))
                    gravity = Gravity.CENTER
                    contentDescription = "Delete macro"
                    background = KeyboardTheme.statefulRounded(
                        KeyboardTheme.statusTint(palette, KeyboardTheme.STATUS_DANGER),
                        palette.iconRippleBg,
                        dp(16f).toFloat(),
                    )
                    layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
                    setOnClickListener {
                        strongFeedback(it)
                        customMacros.remove(macro)
                        ImePrefs.saveMacros(ime, TypingExperienceEngine.serializeMacros(customMacros))
                        openSnippetsPanel(animate = false)
                    }
                },
            )
        }
        list.addView(row)
    }

    scroll.addView(list)
    root.addView(scroll)
    return root
}

