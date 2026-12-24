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

/** Suggestion strip content, smart actions and habit persistence. */

internal fun TypeGeniusIME.isWordChar(ch: Char): Boolean {
    if (ch.isLetter() || ch == '\'') return true
    val code = ch.code
    // Bengali + Devanagari blocks including vowel signs (কার), hasanta (্), anusvara, chandrabindu.
    return code in 0x0900..0x09FF && ch != '।' && ch != '॥'
}


internal fun TypeGeniusIME.wordBeforeCursor(): String {
    val text = currentInputConnection?.getTextBeforeCursor(96, 0)?.toString() ?: return ""
    var end = text.length
    while (end > 0) {
        val ch = text[end - 1]
        if (isWordChar(ch)) end-- else break
    }
    return text.substring(end)
}


internal fun TypeGeniusIME.updateSuggestions() {
    val rowViews = suggestionRowViews ?: return
    val noticeView = sensitiveNoticeView ?: return
    if (suggestionSlotViews.size < 3) return

    if (sensitive) {
        activeSuggestions = emptyList()
        if (lastRenderedSensitive != true) {
            lastRenderedSensitive = true
            lastRenderedSlots = null
            (noticeView.getChildAt(1) as? TextView)?.text = "Password field · learning & AI off"
            noticeView.visibility = View.VISIBLE
            rowViews.visibility = View.GONE
        }
        toolbarExpanded = false
        syncToolbarMode(animate = false)
        return
    }

    if (!cfg.suggestions) {
        activeSuggestions = emptyList()
        toolbarExpanded = true
        syncToolbarMode(animate = false)
        return
    }

    val candidates = mutableListOf<String>()
    val activeWord = if (currentWord.isNotEmpty()) currentWord.toString() else wordBeforeCursor()
    var isHighlightedPrimary = false
    var detectedEntity: SmartEntity? = null

    // Inline offline calculator (`25*4=` -> `100`) & Date/Time shortcuts (`today`, `now`, `আজ`)
    val beforeExpr = currentInputConnection?.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        .substringAfterLast(' ').substringAfterLast('\n')
    val calcResult = SmartUtilitiesEngine.evaluateInlineCalc(beforeExpr)
    if (calcResult != null) {
        candidates.add(calcResult)
        isHighlightedPrimary = true
    }

    // Transient 1-tap OTP pill (valid for 2 minutes; never saved to clipboard history!)
    val activeOtp = pendingOtp?.takeIf { System.currentTimeMillis() - pendingOtpAtMs <= 120_000L }
    if (pendingOtp != null && activeOtp == null) pendingOtp = null

    if (incognitoMode && activeWord.isEmpty() && activeOtp == null && calcResult == null) {
        (noticeView.getChildAt(1) as? TextView)?.text = "Incognito ON · learning & clipboard paused"
        noticeView.visibility = View.VISIBLE
        rowViews.visibility = View.GONE
        lastRenderedSensitive = false
        lastRenderedSlots = null
        return
    }

    if (activeWord.isNotEmpty() && calcResult == null) {
        SmartUtilitiesEngine.dateTimeShortcut(activeWord)?.let { dt ->
            candidates.add(dt)
            isHighlightedPrimary = true
        }
        // Text Expander / Shortcode macro match (disabled in private & CODE fields).
        if (!isPrivate() && appContext != AppContext.CODE) {
            TypingExperienceEngine.matchMacro(activeWord, customMacros)?.let { macro ->
                candidates.add(macro.expansion)
                isHighlightedPrimary = true
            }
        }
        if ((isBnPhonetic() || isHiPhonetic()) && currentWord.isNotEmpty()) {
            isHighlightedPrimary = true
            val converted = Transliteration.candidates(activeWord, languageCode)
            // Keep the conversion first, then real words that complete it.
            val completions = converted.firstOrNull()
                ?.let { Dictionaries.get(this, languageCode)?.complete(it, 2) }
                .orEmpty()
            val nativeCandidates = converted.take(1) + completions + converted.drop(1)
            nativeCandidates.forEach { if (it !in candidates) candidates.add(it) }
            if (candidates.size < 3 && activeWord !in candidates) {
                candidates.add(activeWord)
            }
        } else {
            val bilingual = habits.detectBilingualHint(activeWord, languageCode)
            if (bilingual != null) isHighlightedPrimary = true
            if (isBnNative() || isHiNative()) {
                val nativeLang = if (isBnNative()) "bn" else "hi"
                val nativeSugs = SuggestionCorpus.suggest(
                    word = activeWord,
                    language = nativeLang,
                    recentWords = cachedRecentWords,
                    includeAutocorrect = cfg.autocorrect,
                    dictionary = Dictionaries.get(this, nativeLang),
                )
                for (c in habits.learnedCompletions(activeWord)) {
                    if (c !in candidates) candidates.add(c)
                }
                for (c in nativeSugs) {
                    if (c !in candidates) candidates.add(c)
                }
                if (candidates.isEmpty()) candidates.addAll(SuggestionCorpus.starters(nativeLang))
            } else {
                candidates.addAll(
                    habits.rankActiveWord(
                        word = activeWord,
                        activeLanguage = languageCode,
                        context = appContext,
                        includeAutocorrect = cfg.autocorrect,
                        recentWords = cachedRecentWords,
                        // Code and URL fields keep their own completions.
                        dictionary = if (appContext == AppContext.CODE || appContext == AppContext.URL_SEARCH) {
                            null
                        } else {
                            Dictionaries.get(this, languageCode)
                        },
                    ),
                )
                // A completion of the word being typed is the primary
                // suggestion, so tint the centre slot (Gboard-style). A bare
                // echo of the typed word is not a suggestion worth accenting.
                val first = candidates.firstOrNull()
                if (first != null && !first.equals(activeWord, ignoreCase = true)) {
                    isHighlightedPrimary = true
                }
            }
        }
        // Surface URL/email smart actions calmly right when user types an entity.
        val before = if (activeWord.length >= 6 && (activeWord.contains('@') || activeWord.contains('.'))) {
            activeWord
        } else {
            ""
        }
        if (before.isNotEmpty()) detectedEntity = SmartHabitEngine.detectEntity(before, "")
    } else {
        val before = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        val sel = currentInputConnection?.getSelectedText(0)?.toString().orEmpty()
        detectedEntity = SmartHabitEngine.detectEntity(before, sel)
        if (detectedEntity != null) {
            // One-tap smart actions right in the strip: [Copy] [Open URL/Call/Email] [Search]
            candidates.add(detectedEntity.actionLabel)
            candidates.add("Copy")
            candidates.add("Search")
            isHighlightedPrimary = true
        } else if (activeOtp != null) {
            candidates.add("OTP: $activeOtp")
            isHighlightedPrimary = true
            candidates.addAll(habits.idleSuggestions(lastCommittedWord, languageCode, appContext).take(2))
        } else if (pendingUndo?.kind == UndoRecord.Kind.BULK_DELETE) {
            candidates.add("Undo")
            isHighlightedPrimary = true
            candidates.addAll(habits.idleSuggestions(lastCommittedWord, languageCode, appContext).take(2))
        } else {
            candidates.addAll(habits.idleSuggestions(lastCommittedWord, languageCode, appContext))
        }
    }
    activeEntity = detectedEntity

    activeSuggestions = candidates.take(3)
    val arranged = SuggestionCorpus.arrangeForStrip(activeSuggestions)

    // Skip redundant view mutations so keystrokes + delayed selection callbacks stay rock-solid.
    if (lastRenderedSensitive != false || lastRenderedSlots != arranged) {
        lastRenderedSensitive = false
        lastRenderedSlots = arranged
        noticeView.visibility = View.GONE
        rowViews.visibility = View.VISIBLE

        val autocorrectTarget = resolveAutocorrectTarget(activeWord, arranged)
        val slotRadius = dp(SUGGESTION_CORNER_DP).toFloat()
        for (i in 0 until 3) {
            val tv = suggestionSlotViews[i]
            val option = arranged[i]
            val isCenter = (i == 1)
            if (option != null) {
                if (tv.text.toString() != option) tv.text = option
                tv.isClickable = true
                tv.isFocusable = false
                val accentHighlight = isCenter && isHighlightedPrimary
                val isAutocorrect = autocorrectTarget != null && option == autocorrectTarget
                tv.setTextColor(
                    when {
                        // Autocorrect candidate is the strongest affordance in the
                        // strip: it is what will replace the typed word.
                        isAutocorrect -> palette.aiAccent
                        accentHighlight -> palette.aiAccent
                        isCenter -> palette.mainText
                        else -> palette.secondaryText
                    },
                )
                tv.typeface = if (isCenter || isAutocorrect) suggestionPrimaryFont else suggestionSecondaryFont
                tv.background = when {
                    // Autocorrect: solid, gently accented chip.
                    isAutocorrect -> KeyboardTheme.statefulRounded(
                        palette.aiTintBg,
                        palette.aiTintPressedBg,
                        slotRadius,
                        palette.aiAccent,
                        max(1, dp(1f)),
                    )
                    // Primary/centre suggestion: subtle resting chip, stronger
                    // press ripple so the tap reads immediately.
                    isCenter -> KeyboardTheme.statefulRounded(
                        if (accentHighlight) palette.aiTintBg else palette.chipBg,
                        palette.chipPressedBg,
                        slotRadius,
                        if (accentHighlight) palette.aiAccent else 0,
                        if (accentHighlight) max(1, dp(1f)) else 0,
                    )
                    // Neighbour slots: transparent until pressed (crisp press
                    // highlight without visual noise).
                    else -> KeyboardTheme.statefulRounded(
                        Color.TRANSPARENT,
                        palette.chipPressedBg,
                        slotRadius,
                    )
                }
                // Long completions ellipsize in the middle so the word stays
                // recognisable; short ones stay centred and crisp.
                tv.ellipsize = if (option.length > 12) {
                    TextUtils.TruncateAt.MIDDLE
                } else {
                    TextUtils.TruncateAt.END
                }
                tv.contentDescription = when {
                    isAutocorrect -> "Autocorrect to $option"
                    isCenter -> "Suggested word $option"
                    else -> option
                }
            } else {
                if (tv.text.isNotEmpty()) tv.text = ""
                tv.isClickable = false
                tv.contentDescription = null
                tv.background = null
            }
        }
        if (suggestionDividers.size == 2) {
            suggestionDividers[0].visibility = if (arranged[0] != null && arranged[1] != null) View.VISIBLE else View.INVISIBLE
            suggestionDividers[1].visibility = if (arranged[1] != null && arranged[2] != null) View.VISIBLE else View.INVISIBLE
        }
    }

    if (!userPinnedExpanded) {
        toolbarExpanded = false
        syncToolbarMode(animate = false)
    }
}


/** Corner radius of one suggestion chip, in dp. */
private const val SUGGESTION_CORNER_DP = 9f

/**
 * The candidate that will replace the word being typed, when that candidate is
 * a correction rather than a plain completion. Returns null when the strip is
 * showing the user's own word, a starter, or nothing typed — so the accent
 * autocorrect treatment never appears by accident.
 */
private fun TypeGeniusIME.resolveAutocorrectTarget(
    activeWord: String,
    arranged: List<String?>,
): String? {
    if (!cfg.autocorrect || activeWord.length < 3) return null
    // Never in code / URL fields — those words are deliberately "misspelled".
    if (appContext == AppContext.CODE || appContext == AppContext.URL_SEARCH) return null
    // Only English-style latin words are autocorrected here; Indic scripts go
    // through transliteration and must not be re-tinted.
    if (!activeWord.all { it in 'a'..'z' || it in 'A'..'Z' || it == '\'' }) return null
    val primary = arranged.getOrNull(1) ?: return null
    if (primary.equals(activeWord, ignoreCase = true)) return null
    // A completion shares the typed prefix; a correction does not.
    if (primary.startsWith(activeWord, ignoreCase = true)) return null
    return primary
}


internal fun TypeGeniusIME.replaceCurrentWord(replacement: String) {
    val ic = currentInputConnection ?: return
    if (replacement.startsWith("OTP: ")) {
        val code = replacement.removePrefix("OTP: ").trim()
        pendingOtp = null
        ic.commitText(code, 1)
        currentWord.clear()
        updateSuggestions()
        return
    }
    // Inline calculator tap: append result right after '=' instead of overwriting the expression.
    val beforeExpr = ic.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        .substringAfterLast(' ').substringAfterLast('\n')
    val calcCheck = SmartUtilitiesEngine.evaluateInlineCalc(beforeExpr)
    if (calcCheck != null && replacement == calcCheck) {
        ic.commitText("$calcCheck ", 1)
        currentWord.clear()
        composingActive = false
        updateSuggestions()
        return
    }
    if (replacement == "Undo" && pendingUndo?.kind == UndoRecord.Kind.BULK_DELETE) {
        val restored = pendingUndo?.original.orEmpty()
        pendingUndo = null
        if (restored.isNotEmpty()) ic.commitText(restored, 1)
        currentWord.clear()
        composingActive = false
        updateSuggestions()
        return
    }
    val entity = activeEntity
    if (entity != null && replacement in setOf(entity.actionLabel, "Copy", "Search")) {
        performSmartEntityAction(entity, replacement)
        return
    }
    if (SuggestionCorpus.isEmojiCandidate(replacement)) {
        // Emoji discovery appends right after the word instead of erasing it.
        val active = if (currentWord.isNotEmpty()) currentWord.toString() else wordBeforeCursor()
        if (languageCode != "en" && !isBnNative() && !isHiNative() && currentWord.isNotEmpty()) {
            flushTransliteration()
        } else if (composingActive) {
            ic.finishComposingText()
            composingActive = false
        }
        val prefix = if (active.isNotEmpty()) " " else ""
        ic.commitText("$prefix$replacement ", 1)
        if (!isPrivate()) {
            habits.recordEmoji(replacement)
            ImePrefs.addRecentEmoji(this, replacement)
            schedulePersistHabits()
        }
        lastCommittedWord = ""
        pendingUndo = null
        currentWord.clear()
        updateSuggestions()
        return
    }
    val typedWord = if (currentWord.isNotEmpty()) currentWord.toString() else wordBeforeCursor()
    if (composingActive) {
        ic.commitText("$replacement ", 1)
        composingActive = false
    } else {
        val removeLength = typedWord.length
        if (removeLength > 0) ic.deleteSurroundingText(removeLength, 0)
        ic.commitText("$replacement ", 1)
    }
    pendingUndo = if (typedWord.isNotEmpty() && typedWord != replacement) {
        UndoRecord(UndoRecord.Kind.AUTOCORRECT_REVERT, typedWord, "$replacement ", System.currentTimeMillis())
    } else {
        null
    }
    rememberRecentWord(replacement, previousWord = lastCommittedWord)
    lastCommittedWord = replacement
    currentWord.clear()
    applyAutoCapIfNeeded()
    updateSuggestions()
}


internal fun TypeGeniusIME.performSmartEntityAction(entity: SmartEntity, action: String) {
    try {
        when (action) {
            "Copy" -> {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("TypeGenius", entity.value))
                Toast.makeText(this, "Copied: ${entity.chipLabel}", Toast.LENGTH_SHORT).show()
            }
            "Open URL" -> {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(entity.value)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            "Email" -> {
                startActivity(
                    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${entity.value}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            "Call" -> {
                startActivity(
                    Intent(Intent.ACTION_DIAL, Uri.parse("tel:${entity.value.replace(" ", "")}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            "Search" -> {
                val q = Uri.encode(entity.value)
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$q")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    } catch (_: Exception) {
        Toast.makeText(this, "No app available for $action.", Toast.LENGTH_SHORT).show()
    }
    activeEntity = null
    updateSuggestions()
}


internal fun TypeGeniusIME.schedulePersistHabits() {
    habitsDirty = true
    mainHandler.removeCallbacks(saveHabitsRunnable)
    mainHandler.postDelayed(saveHabitsRunnable, 2000L)
}


internal fun TypeGeniusIME.persistHabitsIfDirty() {
    if (!habitsDirty) return
    habitsDirty = false
    ImePrefs.saveHabits(this, habits.serialize())
}


internal fun TypeGeniusIME.rememberRecentWord(word: String, previousWord: String = "") {
    if (isPrivate() || word.isBlank()) return
    cachedRecentWords.remove(word)
    cachedRecentWords.add(0, word)
    if (cachedRecentWords.size > 40) {
        cachedRecentWords = cachedRecentWords.take(40).toMutableList()
    }
    habits.recordWord(word, previousWord)
    schedulePersistHabits()
    ImePrefs.addRecentWord(this, word)
}
