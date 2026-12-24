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

internal fun TypeGeniusIME.openMorePanel(animate: Boolean = true) {
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(palette.keyboardBg)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
    }
    root.addView(panelHeader("Tools", trailing = TextView(this).apply {
        text = "${appContext.badge} · ${habits.learnedWordCount} learned"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        setTextColor(palette.secondaryText)
        setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
        background = KeyboardTheme.roundedRect(
            palette.chipBg,
            dp(10f).toFloat(),
            palette.dividerColor,
            max(1, dp(0.75f)),
        )
    }))

    // 1-tap Gboard-style Bangla mode switcher: ABC->বাংলা (Phonetic) <-> কখ (Native)
    val bnBar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(metrics.contentLeftPx + dp(8f), dp(2f), metrics.contentLeftPx + dp(8f), dp(4f))
    }
    fun modeChip(label: String, active: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = if (active) suggestionPrimaryFont else suggestionSecondaryFont
        setTextColor(if (active) palette.aiAccentText else palette.mainText)
        // Active input mode is a toggle, so it uses the shared activated pill.
        background = KeyboardTheme.statefulRoundedActivated(
            normalColor = palette.cardBg,
            pressedColor = palette.chipPressedBg,
            activatedColor = palette.aiTintBg,
            radiusPx = dp(18f).toFloat(),
            strokeColor = if (active) palette.aiAccentText else palette.dividerColor,
            strokeWidthPx = max(1, dp(0.75f)),
        )
        isActivated = active
        minHeight = dp(40f)
        gravity = Gravity.CENTER
        setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginEnd = dp(6f) }
        setOnClickListener {
            feedback(it)
            onClick()
        }
    }
    bnBar.addView(modeChip("বাংলা (Abc)", languageCode == "bn" && bnInputMode == "phonetic") {
        switchLanguageMode("bn", "phonetic", hiInputMode)
        showKeyboard()
    })
    bnBar.addView(modeChip("বাংলা (কখ)", languageCode == "bn" && bnInputMode == "native") {
        switchLanguageMode("bn", "native", hiInputMode)
        showKeyboard()
    })
    bnBar.addView(modeChip("English", languageCode == "en") {
        switchLanguageMode("en", bnInputMode, hiInputMode)
        showKeyboard()
    })
    bnBar.addView(modeChip("हिन्दी (Abc)", languageCode == "hi" && hiInputMode == "phonetic") {
        switchLanguageMode("hi", bnInputMode, "phonetic")
        showKeyboard()
    })
    bnBar.addView(modeChip("हिन्दी (कख)", languageCode == "hi" && hiInputMode == "native") {
        switchLanguageMode("hi", bnInputMode, "native")
        showKeyboard()
    })
    val bnBarScroll = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(bnBar)
    }
    root.addView(bnBarScroll)

    // On-device Contextual Quick Replies (inferred from latest copied text, zero network calls)
    if (!sensitive) {
        val latestClip = try {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        } catch (_: Exception) {
            ""
        }
        val replies = TypingExperienceEngine.contextualReplies(latestClip, languageCode)
        if (replies.isNotEmpty()) {
            val replyScroll = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(metrics.contentLeftPx + dp(8f), dp(1f), metrics.contentLeftPx + dp(8f), dp(4f))
            }
            val replyRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (r in replies) {
                replyRow.addView(
                    TextView(this).apply {
                        text = "↩ $r"
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setTextColor(palette.aiAccentText)
                        maxLines = 1
                        background = KeyboardTheme.statefulRounded(
                            palette.aiTintBg,
                            palette.chipPressedBg,
                            dp(18f).toFloat(),
                        )
                        setPadding(dp(9f), dp(4f), dp(9f), dp(4f))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { marginEnd = dp(6f) }
                        setOnClickListener {
                            feedback(it)
                            currentInputConnection?.commitText("$r ", 1)
                            currentWord.clear()
                            updateSuggestions()
                        }
                    },
                )
            }
            replyScroll.addView(replyRow)
            root.addView(replyScroll)
        }
    }

    // Personalized shortcut bar: auto-promoted frequent phrases & emojis (1-tap insert!)
    if (!sensitive) {
        val shortcuts = habits.topShortcuts(languageCode, appContext)
        if (shortcuts.isNotEmpty()) {
            val stripScroll = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(metrics.contentLeftPx + dp(8f), dp(2f), metrics.contentLeftPx + dp(8f), dp(4f))
            }
            val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val manageBtn = TextView(this).apply {
                text = "Snippets +"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = suggestionPrimaryFont
                setTextColor(palette.aiAccentText)
                background = KeyboardTheme.statefulRounded(
                    palette.aiTintBg,
                    palette.aiTintPressedBg,
                    dp(18f).toFloat(),
                )
                minHeight = dp(40f)
                gravity = Gravity.CENTER
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(6f) }
                setOnClickListener {
                    feedback(it)
                    openSnippetsPanel()
                }
            }
            chipRow.addView(manageBtn)
            for (phrase in shortcuts) {
                val chip = TextView(this).apply {
                    text = phrase
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(palette.mainText)
                    maxLines = 1
                    background = KeyboardTheme.statefulRounded(
                        palette.cardBg,
                        palette.chipPressedBg,
                        dp(18f).toFloat(),
                        palette.dividerColor,
                        max(1, dp(0.75f)),
                    )
                    setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { marginEnd = dp(6f) }
                    setOnClickListener {
                        feedback(it)
                        val suffix = if (phrase.endsWith(" ")) "" else " "
                        currentInputConnection?.commitText("$phrase$suffix", 1)
                        if (SuggestionCorpus.isEmojiCandidate(phrase)) {
                            habits.recordEmoji(phrase)
                            schedulePersistHabits()
                        }
                        currentWord.clear()
                        updateSuggestions()
                    }
                }
                chipRow.addView(chip)
            }
            stripScroll.addView(chipRow)
            root.addView(stripScroll)
        }
    }

    val scroll = ScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f,
        )
        setPadding(metrics.contentLeftPx + dp(8f), dp(4f), metrics.contentLeftPx + dp(8f), dp(8f))
    }
    val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    /**
     * One tool tile. [tinted] marks AI features; [active] marks a toggle that is
     * currently ON so it can be drawn with the shared activated-pill token.
     */
    data class ToolTile(
        val label: String,
        val sub: String,
        val icon: Drawable,
        val tinted: Boolean = false,
        val active: Boolean = false,
        val run: () -> Unit,
    )

    val currentPreset = HeightPreset.fromFactor(cfg.heightFactor)
    val tiles = listOf(
        ToolTile("Voice", "Dictate", KeyboardIcons.mic(palette.mainText)) { startVoice() },
        ToolTile("AI Magic", "Write", KeyboardIcons.aiSparkle(palette.aiAccentText), tinted = true) { openAiPanel() },
        ToolTile("Clipboard", "History", KeyboardIcons.clipboard(palette.mainText)) { openClipboardPanel() },
        ToolTile("Emoji", "Picker", KeyboardIcons.emoji(palette.mainText)) { openEmojiPanel() },
        ToolTile("Language", languageShortCode(languageCode), KeyboardIcons.globe(palette.mainText)) {
            cycleLanguage()
            openMorePanel(animate = false)
        },
        ToolTile("Numbers", if (cfg.numberRow) "On" else "Off", KeyboardIcons.numberHash(palette.mainText), active = cfg.numberRow) {
            val next = !cfg.numberRow
            ImePrefs.saveNumberRow(this, next)
            cfg = cfg.copy(numberRow = next)
            refreshThemeAndGeometry()
            openMorePanel(animate = false)
        },
        ToolTile("Height", currentPreset.label, KeyboardIcons.heightAdjust(palette.mainText)) {
            val nextPreset = currentPreset.next()
            ImePrefs.saveHeightFactor(this, nextPreset.factor)
            cfg = cfg.copy(heightFactor = nextPreset.factor)
            refreshThemeAndGeometry()
            openMorePanel(animate = false)
        },
        ToolTile("Settings", "App", KeyboardIcons.settings(palette.mainText)) { openMainApp() },
        ToolTile("Text Edit", "Cursor", KeyboardIcons.heightAdjust(palette.mainText)) { openEditPanel() },
        ToolTile("One-Hand", oneHandedMode.label, KeyboardIcons.heightAdjust(palette.mainText), active = oneHandedMode != OneHandedMode.OFF) {
            val next = when (oneHandedMode) {
                OneHandedMode.OFF -> OneHandedMode.RIGHT
                OneHandedMode.RIGHT -> OneHandedMode.LEFT
                OneHandedMode.LEFT -> OneHandedMode.OFF
            }
            applyOneHandedMode(next)
            openMorePanel(animate = false)
        },
        ToolTile("Preview", if (cfg.keyPreview) "On" else "Off", KeyboardIcons.aiSparkle(palette.mainText), active = cfg.keyPreview) {
            val next = !cfg.keyPreview
            cfg = cfg.copy(keyPreview = next)
            ImePrefs.saveBoolSetting(this, "keyPreview", next)
            openMorePanel(animate = false)
        },
        ToolTile("Glide", if (cfg.glideTyping) "On" else "Off", KeyboardIcons.aiSparkle(palette.mainText), active = cfg.glideTyping) {
            val next = !cfg.glideTyping
            cfg = cfg.copy(glideTyping = next)
            ImePrefs.saveBoolSetting(this, "glideTyping", next)
            openMorePanel(animate = false)
        },
        ToolTile("Auto-Cap", if (cfg.autoCap) "On" else "Off", KeyboardIcons.numberHash(palette.mainText), active = cfg.autoCap) {
            val next = !cfg.autoCap
            cfg = cfg.copy(autoCap = next)
            ImePrefs.saveBoolSetting(this, "autoCap", next)
            openMorePanel(animate = false)
        },
        ToolTile("2×Space", if (cfg.doubleSpacePeriod) "On" else "Off", KeyboardIcons.numberHash(palette.mainText), active = cfg.doubleSpacePeriod) {
            val next = !cfg.doubleSpacePeriod
            cfg = cfg.copy(doubleSpacePeriod = next)
            ImePrefs.saveBoolSetting(this, "doubleSpacePeriod", next)
            openMorePanel(animate = false)
        },
        ToolTile("Snippets", "Macros", KeyboardIcons.clipboard(palette.mainText)) { openSnippetsPanel() },
        ToolTile("Incognito", if (incognitoMode) "On" else "Off", KeyboardIcons.settings(if (incognitoMode) palette.aiAccentText else palette.mainText), tinted = incognitoMode, active = incognitoMode) {
            incognitoMode = !incognitoMode
            if (incognitoMode) {
                pendingOtp = null
                Toast.makeText(this, "Incognito ON — learning & clipboard paused.", Toast.LENGTH_SHORT).show()
            }
            updateSuggestions()
            openMorePanel(animate = false)
        },
        ToolTile("Theme", cfg.themePreset.replaceFirstChar { it.uppercase() }, KeyboardIcons.heightAdjust(palette.mainText)) {
            val order = listOf("default", "amoled", "ocean", "forest", "sunset")
            val next = order[(order.indexOf(cfg.themePreset) + 1) % order.size]
            cfg = cfg.copy(themePreset = next, amoledDark = next == "amoled")
            ImePrefs.saveStringSetting(this, "themePreset", next)
            ImePrefs.saveBoolSetting(this, "amoledDark", next == "amoled")
            refreshThemeAndGeometry(force = true)
            openMorePanel(animate = false)
        },
        ToolTile("Borders", if (cfg.keyBorders) "On" else "Off", KeyboardIcons.numberHash(palette.mainText), active = cfg.keyBorders) {
            val next = !cfg.keyBorders
            cfg = cfg.copy(keyBorders = next)
            ImePrefs.saveBoolSetting(this, "keyBorders", next)
            refreshThemeAndGeometry(force = true)
            openMorePanel(animate = false)
        },
        ToolTile("Haptic", "${cfg.hapticStrengthMs}ms", KeyboardIcons.mic(palette.mainText)) {
            val next = when {
                cfg.hapticStrengthMs <= 12 -> 20
                cfg.hapticStrengthMs <= 24 -> 32
                else -> 10
            }
            cfg = cfg.copy(hapticStrengthMs = next)
            ImePrefs.saveIntSetting(this, "hapticStrengthMs", next)
            openMorePanel(animate = false)
        },
        ToolTile("AI Reply", "Smart", KeyboardIcons.aiSparkle(palette.aiAccentText), tinted = true) { openAiPanel() },
    )

    val cols = 4
    for (chunk in tiles.chunked(cols)) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8f) }
        }
        for (i in 0 until cols) {
            val tile = chunk.getOrNull(i)
            if (tile == null) {
                row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            } else {
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = if (tile.active) {
                        KeyboardTheme.statefulRoundedActivated(
                            normalColor = palette.aiTintBg,
                            pressedColor = palette.aiTintPressedBg,
                            activatedColor = palette.aiTintBg,
                            radiusPx = dp(18f).toFloat(),
                            strokeColor = palette.aiAccentText,
                            strokeWidthPx = max(1, dp(0.75f)),
                        )
                    } else {
                        KeyboardTheme.statefulRounded(
                            palette.cardBg,
                            palette.chipPressedBg,
                            dp(18f).toFloat(),
                            palette.dividerColor,
                            max(1, dp(0.75f)),
                        )
                    }
                    isActivated = tile.active
                    setPadding(dp(6f), dp(10f), dp(6f), dp(10f))
                    layoutParams = LinearLayout.LayoutParams(0, dp(76f), 1f).apply {
                        marginStart = if (i == 0) 0 else dp(4f)
                        marginEnd = if (i == cols - 1) 0 else dp(4f)
                    }
                    setOnClickListener {
                        feedback(it)
                        tile.run()
                    }
                }
                val iconWrap = FrameLayout(this).apply {
                    background = KeyboardTheme.roundedRect(
                        when {
                            tile.tinted || tile.active -> palette.aiTintBg
                            else -> palette.specialKeyBg
                        },
                        dp(16f).toFloat(),
                    )
                    layoutParams = LinearLayout.LayoutParams(dp(32f), dp(32f)).apply {
                        bottomMargin = dp(5f)
                    }
                }
                iconWrap.addView(
                    ImageView(this).apply {
                        setImageDrawable(tile.icon)
                        layoutParams = FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER)
                    },
                )
                cell.addView(iconWrap)
                cell.addView(
                    TextView(this).apply {
                        text = tile.label
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        setTextColor(if (tile.active) palette.aiAccentText else palette.mainText)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                )
                cell.addView(
                    TextView(this).apply {
                        text = tile.sub
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        setTextColor(
                            if (tile.active) palette.aiAccentText else palette.secondaryText,
                        )
                        maxLines = 1
                    },
                )
                row.addView(cell)
            }
        }
        grid.addView(row)
    }
    scroll.addView(grid)
    root.addView(scroll)
    showPanel(root, PanelKind.MORE, animate = animate)
}

