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

internal fun TypeGeniusIME.switchLanguageMode(newLang: String, newBnMode: String, newHiMode: String = hiInputMode) {
    // Finish the old script's composing span before changing transliteration rules.
    flushTransliteration()
    currentInputConnection?.finishComposingText()
    stopDeleteRepeat()
    lastSpaceTapMs = 0L
    languageCode = newLang
    bnInputMode = if (newBnMode == "native") "native" else "phonetic"
    hiInputMode = if (newHiMode == "native") "native" else "phonetic"
    shifted = false
    capsLock = false
    symbols = false
    symbolPage = 1
    composingActive = false
    ImePrefs.saveLanguage(this, languageCode)
    ImePrefs.saveBnInputMode(this, bnInputMode)
    ImePrefs.saveHiInputMode(this, hiInputMode)
    if (!isPrivate() && activePackageName.isNotBlank()) {
        perAppLangs[activePackageName] = AppLanguageChoice(languageCode, bnInputMode, hiInputMode)
        ImePrefs.savePerAppLangs(this, TypingExperienceEngine.serializePerAppLangs(perAppLangs))
    }
    currentWord.clear()
    lastCommittedWord = ""
    pendingUndo = null
    lastUiSignature = currentUiSignature()
    rebuildKeyboardPanel()
    updateSuggestions()
}


internal fun TypeGeniusIME.handleShiftTap() {
    val now = System.currentTimeMillis()
    when {
        capsLock -> {
            capsLock = false
            shifted = false
        }
        shifted && (now - lastShiftTapMs) < 320L -> {
            capsLock = true
            shifted = true
        }
        shifted -> shifted = false
        else -> shifted = true
    }
    lastShiftTapMs = now
    rebuildKeyboardPanel()
}


internal fun TypeGeniusIME.stopDeleteRepeat() {
    deleteHandler.removeCallbacks(deleteRepeat)
    deleteRepeatCount = 0
}


internal fun TypeGeniusIME.cycleLanguage() {
    val next = when (languageCode) {
        "en" -> "bn"
        "bn" -> "hi"
        else -> "en"
    }
    switchLanguageMode(next, bnInputMode)
}


internal fun TypeGeniusIME.applyAutoCapIfNeeded() {
    if (capsLock || symbols || languageCode != "en") return
    val before = currentInputConnection?.getTextBeforeCursor(16, 0)?.toString().orEmpty()
    val shouldCap = TypingExperienceEngine.shouldAutoCapitalize(
        textBefore = before,
        languageCode = languageCode,
        enabled = cfg.autoCap,
        isCodeOrUrl = (appContext == AppContext.CODE || appContext == AppContext.URL_SEARCH),
    )
    if (shouldCap != shifted) {
        shifted = shouldCap
        rebuildKeyboardPanel()
    }
}


internal fun TypeGeniusIME.commitLetter(text: String) {
    val ic = currentInputConnection ?: return
    val now = System.currentTimeMillis()
    if (!isPrivate() && lastKeyTapMs > 0L) {
        habits.recordKeyInterval(now - lastKeyTapMs)
    }
    lastKeyTapMs = now
    pendingUndo = null

    val isWordPiece = text.all { isWordChar(it) } && text.isNotEmpty()
    val isAvroMark = isBnPhonetic() && text.length == 1 && text[0] in setOf(':', '^', '~', '`')

    if (isWordPiece || isAvroMark) {
        val keepCase = (shifted || capsLock) && (languageCode == "en" || isBnPhonetic() || isHiPhonetic())
        currentWord.append(if (keepCase) text else text.lowercase())
        // Resume smart suggestions cleanly when typing if the user had expanded the toolbar.
        if (userPinnedExpanded && cfg.suggestions && !sensitive) {
            userPinnedExpanded = false
        }
        // Real inline composing text (underlined) for smooth flicker-free Indic phonetic typing!
        if (isBnPhonetic() || isHiPhonetic()) {
            ic.setComposingText(currentWord.toString(), 1)
            composingActive = true
        } else {
            ic.commitText(text, 1)
        }
    } else {
        if (composingActive) {
            ic.finishComposingText()
            composingActive = false
        }
        ic.commitText(text, 1)
        currentWord.clear()
    }
    updateSuggestions()
}


internal fun TypeGeniusIME.commitSeparator(separator: String) {
    val ic = currentInputConnection ?: return
    val now = System.currentTimeMillis()
    val beforeText = ic.getTextBeforeCursor(8, 0)?.toString().orEmpty()

    // 1. Double-space -> ". " (EN) or "। " (BN/HI)
    if (separator == " " && currentWord.isEmpty() && !numpadMode &&
        appContext != AppContext.CODE && appContext != AppContext.URL_SEARCH &&
        currentInputEditorInfo?.inputType?.and(InputType.TYPE_MASK_VARIATION) != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS) {
        val dbl = TypingExperienceEngine.doubleSpaceReplacement(
            textBefore = beforeText,
            elapsedMs = now - lastSpaceTapMs,
            languageCode = languageCode,
            bnNative = isBnNative() || isHiNative(),
            enabled = cfg.doubleSpacePeriod,
        )
        if (dbl != null) {
            ic.deleteSurroundingText(1, 0)
            ic.commitText(dbl, 1)
            lastSpaceTapMs = 0L
            lastCommittedWord = ""
            applyAutoCapIfNeeded()
            updateSuggestions()
            return
        }
    }
    if (separator == " " && !numpadMode && appContext != AppContext.URL_SEARCH &&
        appContext != AppContext.CODE) lastSpaceTapMs = now else lastSpaceTapMs = 0L

    // 2. Smart punctuation spacing: remove extra trailing space before `, . । ? ! ; :`
    if (currentWord.isEmpty() && TypingExperienceEngine.shouldTrimSpaceBeforePunct(beforeText, separator)) {
        ic.deleteSurroundingText(1, 0)
    }

    val finishedWord = currentWord.toString()
    val macroMatch = if (separator == " " && !isPrivate() && appContext != AppContext.CODE) {
        TypingExperienceEngine.matchMacro(finishedWord, customMacros)
    } else {
        null
    }
    val convertedWord = when {
        macroMatch != null -> macroMatch.expansion
        languageCode != "en" && !isBnNative() && !isHiNative() && finishedWord.isNotEmpty() ->
            Transliteration.convert(finishedWord, languageCode)
        else -> finishedWord
    }

    if (macroMatch != null) {
        if (composingActive) {
            ic.commitText(convertedWord + separator, 1)
            composingActive = false
        } else {
            if (finishedWord.isNotEmpty()) ic.deleteSurroundingText(finishedWord.length, 0)
            ic.commitText(convertedWord + separator, 1)
        }
        pendingUndo = UndoRecord(UndoRecord.Kind.AUTOCORRECT_REVERT, finishedWord, convertedWord + separator, now)
    } else {
        flushTransliteration()
        ic.commitText(separator, 1)
        pendingUndo = if (finishedWord.isNotEmpty() && convertedWord != finishedWord) {
            UndoRecord(UndoRecord.Kind.AUTOCORRECT_REVERT, finishedWord, convertedWord + separator, now)
        } else {
            null
        }
    }

    if (!isPrivate() && convertedWord.isNotBlank()) {
        rememberRecentWord(convertedWord, previousWord = lastCommittedWord)
    }
    lastCommittedWord = if (separator == " ") convertedWord else ""
    currentWord.clear()
    applyAutoCapIfNeeded()
    updateSuggestions()
}


internal fun TypeGeniusIME.commitEnter() {
    val ic = currentInputConnection ?: return
    val finishedWord = currentWord.toString()
    val convertedWord = if (languageCode != "en" && !isBnNative() && !isHiNative() && finishedWord.isNotEmpty()) {
        Transliteration.convert(finishedWord, languageCode)
    } else {
        finishedWord
    }
    flushTransliteration()
    if (!isPrivate() && convertedWord.isNotBlank()) {
        rememberRecentWord(convertedWord, previousWord = lastCommittedWord)
    }
    lastCommittedWord = ""
    currentWord.clear()
    pendingUndo = null
    lastSpaceTapMs = 0L
    val action = currentImeAction()
    if (action != EditorInfo.IME_ACTION_NONE &&
        action != EditorInfo.IME_ACTION_UNSPECIFIED &&
        ic.performEditorAction(action)
    ) {
        updateSuggestions()
        return
    }
    ic.commitText("\n", 1)
    applyAutoCapIfNeeded()
    updateSuggestions()
}


internal fun TypeGeniusIME.flushTransliteration() {
    val ic = currentInputConnection ?: return
    if (languageCode == "en" || isBnNative() || isHiNative() || currentWord.isEmpty()) {
        if (composingActive) {
            ic.finishComposingText()
            composingActive = false
        }
        return
    }
    val word = currentWord.toString()
    val converted = Transliteration.convert(word, languageCode)
    if (composingActive) {
        ic.commitText(converted, 1)
        composingActive = false
    } else if (converted != word) {
        ic.deleteSurroundingText(word.length, 0)
        ic.commitText(converted, 1)
    }
}


internal fun TypeGeniusIME.deleteOnce() {
    val ic = currentInputConnection ?: return
    // Immediate Backspace right after transliteration/autocorrect/macro reverts to what the user actually typed!
    val undo = pendingUndo
    if (undo != null && undo.kind == UndoRecord.Kind.AUTOCORRECT_REVERT &&
        undo.replacedWith.isNotEmpty() &&
        (System.currentTimeMillis() - undo.createdAtMs) <= 4500L &&
        currentWord.isEmpty()
    ) {
        pendingUndo = null
        ic.deleteSurroundingText(undo.replacedWith.length, 0)
        if (undo.original.isNotEmpty()) ic.commitText(undo.original, 1)
        updateSuggestions()
        return
    }
    pendingUndo = null
    if (currentWord.isNotEmpty()) {
        if (!isPrivate() && currentWord.last() in setOf('b', 'n', 'v', 'c', 'm')) {
            habits.recordSpaceMiss()
        }
        currentWord.deleteCharAt(currentWord.length - 1)
        if (composingActive) {
            if (currentWord.isEmpty()) {
                ic.setComposingText("", 1)
                ic.finishComposingText()
                composingActive = false
            } else {
                ic.setComposingText(currentWord.toString(), 1)
            }
            updateSuggestions()
            return
        }
    }
    ic.deleteSurroundingText(1, 0)
    applyAutoCapIfNeeded()
    updateSuggestions()
}

