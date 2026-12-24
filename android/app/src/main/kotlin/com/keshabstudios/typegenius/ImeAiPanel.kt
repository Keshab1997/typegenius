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

internal fun TypeGeniusIME.aiActions(): List<AiActionDef> {
    val base = "If the input is Roman Bengali or Roman Hindi (Latin " +
        "letters), rewrite it in the correct native script. "
    return listOf(
        AiActionDef("Fix Grammar", "typegenius_fix_grammar",
            "${base}Fix grammar, spelling and punctuation. Keep the original language and script."),
        AiActionDef("Rewrite", "typegenius_rewrite",
            "Rewrite differently with the same meaning, language and script."),
        AiActionDef("Improve", "typegenius_improve",
            "Improve clarity, flow and word choice. Keep the original language and tone."),
        AiActionDef("Professional", "typegenius_professional",
            "Rewrite in a polished professional tone, same language and script."),
        AiActionDef("Friendly", "typegenius_friendly",
            "Rewrite warmly and friendly, same language and script."),
        AiActionDef("Shorter", "typegenius_shorter",
            "Make it noticeably shorter, keeping the key meaning."),
        AiActionDef("Longer", "typegenius_longer",
            "Expand with helpful detail, keeping the same meaning."),
        AiActionDef("Translate", "typegenius_translate",
            "Translate into ${languageShortCode(languageCode)} (${languageDisplayName(languageCode)}). " +
                "Detect the source language yourself; Roman Bengali is Bengali, Roman Hindi is Hindi."),
        AiActionDef("Reply", "typegenius_reply",
            "Write a suitable short reply in the same language and script as the input."),
        AiActionDef("Summarize", "typegenius_summarize",
            "Summarize in one or two short sentences, same language and script."),
    )
}


internal fun TypeGeniusIME.sourceText(): Pair<String, Boolean> {
    val ic = currentInputConnection ?: return "" to false
    val selected = ic.getSelectedText(0)?.toString()
    if (!selected.isNullOrBlank()) return selected to true
    val before = ic.getTextBeforeCursor(1000, 0)?.toString() ?: return "" to false
    return before.substringAfterLast("\n").trim() to false
}


internal fun TypeGeniusIME.openAiPanel(animate: Boolean = true) {
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(palette.keyboardBg)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
    }
    val (source, hadSelection) = sourceText()
    val badgeText = when {
        sensitive -> "Off"
        hadSelection -> "Selection"
        source.isNotBlank() -> "Current line"
        else -> "Ready"
    }
    val badge = TextView(this).apply {
        text = badgeText
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(palette.aiAccent)
        background = KeyboardTheme.roundedRect(palette.aiTintBg, dp(10f).toFloat())
        setPadding(dp(8f), dp(3f), dp(8f), dp(3f))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginEnd = dp(4f) }
    }
    root.addView(panelHeader("AI Magic", trailing = badge, accentTitle = true))

    val bodyScroll = ScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f,
        )
        setPadding(metrics.contentLeftPx + dp(8f), 0, metrics.contentLeftPx + dp(8f), dp(4f))
    }
    val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    // Responsive 3-row action chip grid (3 / 4 / 3) so all 10 chips stay compact & visible.
    val actions = aiActions()
    val rows = listOf(actions.subList(0, 3), actions.subList(3, 7), actions.subList(7, 10))
    for (chipRowDefs in rows) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(5f) }
        }
        for ((idx, def) in chipRowDefs.withIndex()) {
            val chip = TextView(this).apply {
                text = def.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(if (sensitive) palette.secondaryText else palette.mainText)
                background = KeyboardTheme.statefulRounded(
                    palette.chipBg,
                    palette.aiTintPressedBg,
                    dp(15f).toFloat(),
                    palette.dividerColor,
                    max(1, dp(0.75f)),
                )
                alpha = if (sensitive) 0.45f else 1f
                isEnabled = !sensitive
                setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
                layoutParams = LinearLayout.LayoutParams(0, dp(31f), 1f).apply {
                    marginEnd = if (idx < chipRowDefs.lastIndex) dp(5f) else 0
                }
                setOnClickListener {
                    feedback(it)
                    runAi(def)
                }
            }
            row.addView(chip)
        }
        body.addView(row)
    }

    // Custom user AI prompt chips synced from Flutter Settings (never run in sensitive/incognito fields).
    val customPrompts = ImePrefs.loadCustomAiPrompts(this)
    if (customPrompts.isNotEmpty() && !isPrivate()) {
        val customScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(5f) }
        }
        val customRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((label, prompt) in customPrompts) {
            customRow.addView(
                TextView(this).apply {
                    text = "✦ $label"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(palette.aiAccent)
                    background = KeyboardTheme.statefulRounded(
                        palette.aiTintBg,
                        palette.aiTintPressedBg,
                        dp(14f).toFloat(),
                    )
                    setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { marginEnd = dp(6f) }
                    setOnClickListener {
                        feedback(it)
                        runAi(AiActionDef(label, "rewrite", prompt))
                    }
                },
            )
        }
        customScroll.addView(customRow)
        body.addView(customScroll)
    }

    if (source.isNotBlank() && !sensitive) {
        body.addView(
            TextView(this).apply {
                text = "${if (hadSelection) "Selected" else "Input"}: $source"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(palette.secondaryText)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                background = KeyboardTheme.roundedRect(palette.specialKeyBg, dp(8f).toFloat())
                setPadding(dp(9f), dp(5f), dp(9f), dp(5f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(6f) }
            },
        )
    }

    aiStatusView = TextView(this).apply {
        text = when {
            sensitive -> "AI is turned off in password fields."
            source.isBlank() -> "Type or select text first, then pick an action."
            else -> "Preview before inserting — nothing changes until you tap Insert."
        }
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        setTextColor(palette.secondaryText)
        setPadding(dp(2f), dp(2f), dp(2f), dp(5f))
    }
    body.addView(aiStatusView)

    aiResultView = TextView(this).apply {
        text = ""
        hint = if (sensitive) {
            "AI unavailable in password fields."
        } else {
            "Tap any action above to preview your AI result here."
        }
        setHintTextColor(palette.secondaryText)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        setTextColor(palette.mainText)
        background = KeyboardTheme.roundedRect(
            palette.cardBg,
            dp(10f).toFloat(),
            palette.dividerColor,
            max(1, dp(0.75f)),
        )
        setPadding(dp(11f), dp(10f), dp(11f), dp(10f))
        minHeight = dp(68f)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(4f) }
    }
    body.addView(aiResultView)

    bodyScroll.addView(body)
    root.addView(bodyScroll)

    // Sticky bottom bar: Insert / Copy / Retry / Undo
    val actionsBar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(metrics.contentLeftPx + dp(8f), dp(4f), metrics.contentLeftPx + dp(8f), dp(8f))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        )
    }
    fun barBtn(label: String, primary: Boolean = false, run: () -> Unit): TextView {
        val btn = TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 1
            isEnabled = false
            alpha = 0.42f
            setTextColor(if (primary) palette.enterIconColor else palette.mainText)
            background = KeyboardTheme.statefulRounded(
                if (primary) palette.enterKeyBg else palette.specialKeyBg,
                if (primary) palette.enterKeyPressedBg else palette.specialKeyPressedBg,
                dp(8f).toFloat(),
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(34f), 1f).apply {
                marginEnd = if (label == "Undo") 0 else dp(5f)
            }
            setOnClickListener {
                feedback(it)
                run()
            }
        }
        actionsBar.addView(btn)
        return btn
    }
    aiInsertButton = barBtn("Insert", primary = true) { insertAiResult() }
    aiCopyButton = barBtn("Copy") { copyAiResult() }
    aiRetryButton = barBtn("Retry") { lastAction?.let { runAi(it) } }
    aiUndoButton = barBtn("Undo") { undoAiInsert() }
    root.addView(actionsBar)

    showPanel(root, PanelKind.AI, animate = animate)
}


internal fun TypeGeniusIME.setBarButtonEnabled(button: TextView?, enabled: Boolean) {
    button?.isEnabled = enabled
    button?.alpha = if (enabled) 1f else 0.42f
}


internal fun TypeGeniusIME.setAiButtonsEnabled(enabled: Boolean) {
    setBarButtonEnabled(aiInsertButton, enabled)
    setBarButtonEnabled(aiCopyButton, enabled)
    setBarButtonEnabled(aiRetryButton, enabled)
}


internal fun TypeGeniusIME.runAi(actionDef: AiActionDef) {
    val ime = this
    if (sensitive) {
        aiStatusView?.text = "AI is off in password fields."
        return
    }
    val freshCfg = ImePrefs.load(this)
    cfg = freshCfg
    if (!freshCfg.hasAiConfig) {
        aiStatusView?.text =
            "AI is not configured in this build (missing build-time AI_HUB_APP_TOKEN)."
        return
    }
    val (source, hadSelection) = sourceText()
    if (source.isBlank()) {
        aiStatusView?.text = "Type or select some text first, then tap an AI action."
        return
    }
    lastAction = actionDef
    aiSource = source
    aiSourceSelected = hadSelection
    aiStatusView?.text = "${actionDef.label}… (typing is not blocked)"
    aiResultView?.text = ""
    aiResultView?.hint = "Working…"
    setAiButtonsEnabled(false)
    setBarButtonEnabled(aiUndoButton, false)
    val systemPrompt = "You are the writing assistant inside TypeGenius AI " +
        "keyboard. Return ONLY the resulting text: no quotes, no preamble, " +
        "no explanation. Preserve names, numbers and links. " + actionDef.instruction
    Thread {
        try {
            val result = AiHubClient(freshCfg).complete(
                messages = listOf("system" to systemPrompt, "user" to source),
                feature = actionDef.feature,
                maxTokens = 512,
            )
            mainHandler.post {
                aiResultView?.text = result.text
                aiResultView?.hint = null
                aiStatusView?.text = "Ready — tap Insert to replace. Nothing was changed yet."
                setAiButtonsEnabled(true)
                ImePrefs.recordAiUsage(
                    ime,
                    freshCfg.aiUsageCount,
                    result.model,
                )
                cfg = ImePrefs.load(ime)
            }
        } catch (e: AiHubException) {
            mainHandler.post {
                aiResultView?.hint = null
                aiStatusView?.text = e.userMessage
                setBarButtonEnabled(aiRetryButton, true)
            }
        } catch (_: Exception) {
            mainHandler.post {
                aiResultView?.hint = null
                aiStatusView?.text = "Unexpected error. Please retry."
                setBarButtonEnabled(aiRetryButton, true)
            }
        }
    }.start()
}


internal fun TypeGeniusIME.insertAiResult() {
    val result = aiResultView?.text?.toString()?.trim().orEmpty()
    if (result.isEmpty()) return
    val ic = currentInputConnection ?: return
    ic.finishComposingText()
    composingActive = false
    // Replace exactly what was sent to the AI, never append next to it.
    val tail = if (aiSourceSelected) {
        aiSource.takeIf { ic.getSelectedText(0)?.toString() == it }
    } else {
        AiReplace.tail(ic.getTextBeforeCursor(aiSource.length + 64, 0)?.toString().orEmpty(), aiSource)
    }
    if (tail == null) {
        aiStatusView?.text = "The text changed. Tap Retry, or use Copy."
        return
    }
    val replacement = if (aiSourceSelected) result else result + tail.substring(aiSource.length)
    ic.beginBatchEdit()
    if (!aiSourceSelected) ic.deleteSurroundingText(tail.length, 0)
    ic.commitText(replacement, 1)
    ic.endBatchEdit()
    lastOldSelection = tail
    lastInsertedText = replacement
    setBarButtonEnabled(aiInsertButton, false)
    setBarButtonEnabled(aiUndoButton, true)
    aiStatusView?.text = "Replaced. Tap Undo to restore the previous text."
    currentWord.clear()
}


internal fun TypeGeniusIME.copyAiResult() {
    val result = aiResultView?.text?.toString()?.trim().orEmpty()
    if (result.isEmpty()) return
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("TypeGenius AI", result))
    aiStatusView?.text = "Copied to clipboard."
}


internal fun TypeGeniusIME.undoAiInsert() {
    val ic = currentInputConnection ?: return
    val inserted = lastInsertedText
    if (inserted.isEmpty()) return
    // Do not delete anything the user typed after inserting.
    if (ic.getTextBeforeCursor(inserted.length, 0)?.toString() != inserted) {
        aiStatusView?.text = "The text changed, so it could not be undone."
        return
    }
    ic.beginBatchEdit()
    ic.deleteSurroundingText(inserted.length, 0)
    ic.commitText(lastOldSelection, 1)
    ic.endBatchEdit()
    lastInsertedText = ""
    setBarButtonEnabled(aiUndoButton, false)
    setBarButtonEnabled(aiInsertButton, true)
    aiStatusView?.text = "Undone."
    currentWord.clear()
}
