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
import android.view.animation.DecelerateInterpolator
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

/**
 * TypeGenius AI keyboard — native [InputMethodService].
 *
 * Uses Gboard-inspired proportions, custom lightweight Android Views (no
 * default Button padding/minWidth/elevation), exact pixel row layout via
 * [KeyboardLayoutEngine], original Canvas-drawn icons via [KeyboardIcons],
 * and keeps all typing, transliteration, suggestion, AI Key Hub, clipboard,
 * voice, and privacy behaviors intact.
 */
internal enum class PanelKind { KEYBOARD, EMOJI, CLIPBOARD, AI, MORE, SNIPPETS, EDIT, VOICE, SPELL }
internal enum class EmojiTab(val label: String) {
    RECENT("Recent"),
    SMILEYS("Faces"),
    HANDS("Hands"),
    HEARTS("Hearts"),
    FOOD("Food"),
    OBJECTS("More"),
    KAOMOJI("Kaomoji"),
}

/** What happens with an AI answer: replace the text, offer three replies, only show it, or proofread. */
internal enum class AiMode { REPLACE, REPLIES, READ_ONLY, PROOFREAD }

internal data class AiActionDef(
    val label: String,
    val feature: String,
    val instruction: String,
    val mode: AiMode = AiMode.REPLACE,
)

class TypeGeniusIME : InputMethodService(), KeyListener {

    internal var cfg: ImeSettings = ImeSettings()
    internal var languageCode: String = "en"
    internal var bnInputMode: String = "phonetic" // "phonetic" (ABC->বাংলা) or "native" (কখ)
    internal var hiInputMode: String = "phonetic" // "phonetic" (ABC->हिन्दी) or "native" (कख)
    internal var incognitoMode = false
    internal var numpadMode = false
    internal var phoneNumpadMode = false
    internal var activeClipTag: SmartUtilitiesEngine.ClipTag = SmartUtilitiesEngine.ClipTag.ALL
    internal var emojiSearchQuery: String = ""
    internal var pendingOtp: String? = null
    internal var pendingOtpAtMs: Long = 0L
    internal var clipListenerRegistered = false
    internal val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        handleClipboardChanged()
    }
    internal var shifted = false
    internal var capsLock = false
    internal var lastShiftTapMs = 0L
    internal var symbols = false
    internal var symbolPage = 1
    internal var sensitive = false
    internal var toolbarExpanded = false
    internal var userPinnedExpanded = false
    internal var activeEmojiTab = EmojiTab.SMILEYS
    internal val currentWord = StringBuilder()
    internal var lastCommittedWord: String = ""
    internal var cachedRecentWords: MutableList<String> = mutableListOf()
    internal val habits = SmartHabitEngine()
    internal var appContext: AppContext = AppContext.GENERAL
    internal var activeEntity: SmartEntity? = null
    internal var lastKeyTapMs: Long = 0L
    internal var lastSpaceTapMs: Long = 0L
    internal var pendingUndo: UndoRecord? = null
    internal var swipeDeletedBuffer = StringBuilder()
    internal var editSelectMode = false
    internal var composingActive = false
    internal var activePackageName: String = ""
    internal var oneHandedMode: OneHandedMode = OneHandedMode.OFF
    internal var customMacros: MutableList<TextMacro> = mutableListOf()
    internal var perAppLangs: MutableMap<String, AppLanguageChoice> = LinkedHashMap()
    internal var lastGlideCenters: Map<Char, Pair<Float, Float>> = emptyMap()
    internal var lastLetterRowTopY: Float = 0f
    internal var lastLetterRowBottomY: Float = 0f
    internal var lastRow3TopY: Float = 0f
    internal var habitsDirty = false
    internal val saveHabitsRunnable = Runnable { persistHabitsIfDirty() }
    internal var lastUiSignature: String = ""

    internal var rootView: LinearLayout? = null
    internal var toolbarStrip: FrameLayout? = null
    internal var toolbarActionsRow: LinearLayout? = null
    internal var suggestionBarRow: LinearLayout? = null
    internal var suggestionSlotsContainer: LinearLayout? = null
    internal val suggestionSlotViews: MutableList<TextView> = mutableListOf()
    internal val suggestionDividers: MutableList<View> = mutableListOf()
    internal var suggestionRowViews: LinearLayout? = null
    internal var sensitiveNoticeView: LinearLayout? = null
    internal var lastRenderedSensitive: Boolean? = null
    internal var lastRenderedSlots: List<String?>? = null
    internal val suggestionPrimaryFont: Typeface by lazy { Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    internal val suggestionSecondaryFont: Typeface by lazy { Typeface.create("sans-serif", Typeface.NORMAL) }
    internal var aiToolbarIcon: FrameLayout? = null
    internal var emojiToolbarIcon: FrameLayout? = null
    internal var clipboardToolbarIcon: FrameLayout? = null
    internal var moreToolbarIcon: FrameLayout? = null
    internal var aiSuggestionIcon: FrameLayout? = null
    internal var panelContainer: FrameLayout? = null
    internal var keyboardPanelView: View? = null
    internal var currentKind = PanelKind.KEYBOARD

    // Cached layout metrics & theme for the current render pass
    internal lateinit var metrics: KeyboardMetrics
    internal lateinit var palette: KeyboardPalette

    // AI panel state
    internal var aiStatusView: TextView? = null
    internal var aiResultView: TextView? = null
    internal var aiInsertButton: TextView? = null
    internal var aiCopyButton: TextView? = null
    internal var aiRetryButton: TextView? = null
    internal var aiUndoButton: TextView? = null
    internal var lastAction: AiActionDef? = null
    internal var lastOldSelection: String = ""
    internal var aiSource: String = ""
    internal var aiSourceSelected = false
    internal var aiInsertOnly = false
    internal var aiRequestId = 0
    internal var aiRepliesView: LinearLayout? = null
    internal var aiScrollView: ScrollView? = null
    internal var lastInsertedText: String = ""
    internal var activeSuggestions: List<String> = emptyList()

    internal val mainHandler = Handler(Looper.getMainLooper())
    internal val deleteHandler = Handler(Looper.getMainLooper())
    internal var deleteRepeatCount = 0
    internal val deleteRepeat = object : Runnable {
        override fun run() {
            deleteOnce()
            deleteRepeatCount++
            deleteHandler.postDelayed(this, (80L - deleteRepeatCount * 3L).coerceAtLeast(42L))
        }
    }
    internal val voice by lazy { VoiceController(this) }
    internal val offlineVoice by lazy { OfflineVoiceController(this) }

    /** Stops whichever voice engine is active (Google recognizer or offline tinyasr). */
    internal fun stopVoiceEngines() {
        voice.stop()
        offlineVoice.stop()
    }

    // ------------------------------------------------------------ lifecycle

    override fun onCreateInputView(): View {
        cfg = ImePrefs.load(this)
        languageCode = cfg.language.takeIf { it in SUPPORTED_LANGS } ?: "en"
        bnInputMode = cfg.bnInputMode
        hiInputMode = cfg.hiInputMode
        oneHandedMode = OneHandedMode.fromName(cfg.oneHandedMode)
        customMacros = ImePrefs.loadMacrosSynced(this)
        perAppLangs = TypingExperienceEngine.restorePerAppLangs(ImePrefs.loadPerAppLangs(this))
        cachedRecentWords = ImePrefs.recentWords(this).toMutableList()
        habits.restore(ImePrefs.loadHabits(this))
        registerClipListener()
        refreshMetricsAndPalette()
        lastUiSignature = currentUiSignature()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.keyboardBg)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        rootView = root

        val strip = buildToolbarStrip()
        toolbarStrip = strip
        root.addView(strip)

        val container = FrameLayout(this).apply {
            setBackgroundColor(palette.keyboardBg)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                metrics.keyAreaHeightPx,
            )
        }
        panelContainer = container
        root.addView(container)

        rebuildKeyboardPanel()
        showPanel(keyboardPanelView!!, PanelKind.KEYBOARD, animate = false)
        toolbarExpanded = !cfg.suggestions && !sensitive
        syncToolbarMode(animate = false)
        updateSuggestions()
        return root
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        cfg = ImePrefs.load(this)
        languageCode = cfg.language.takeIf { it in SUPPORTED_LANGS } ?: "en"
        bnInputMode = cfg.bnInputMode
        hiInputMode = cfg.hiInputMode
        oneHandedMode = OneHandedMode.fromName(cfg.oneHandedMode)
        customMacros = ImePrefs.loadMacrosSynced(this)
        if (cfg.resetHabitsAtMs > ImePrefs.loadLastHabitResetMs(this)) {
            ImePrefs.clearHabits(this)
            ImePrefs.markHabitResetDone(this, cfg.resetHabitsAtMs)
            habits.restore("")
            cachedRecentWords.clear()
        }
        cachedRecentWords = ImePrefs.recentWords(this).toMutableList()
        sensitive = attribute?.let { isSensitive(it) } ?: false
        if (!restarting || sensitive) {
            stopVoiceEngines()
            if (currentKind == PanelKind.VOICE) showKeyboard()
        }
        // A spelling result must never be applied to another field.
        if (!restarting && (currentKind == PanelKind.SPELL || currentKind == PanelKind.AI)) showKeyboard()
        val inputClass = (attribute?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        numpadMode = inputClass == InputType.TYPE_CLASS_NUMBER ||
            inputClass == InputType.TYPE_CLASS_PHONE ||
            inputClass == InputType.TYPE_CLASS_DATETIME
        phoneNumpadMode = inputClass == InputType.TYPE_CLASS_PHONE
        activePackageName = attribute?.packageName.orEmpty()
        pendingUndo = null
        composingActive = false
        // Per-app language memory: recall preferred language, Bengali mode & Hindi mode (never in sensitive fields).
        if (!sensitive && activePackageName.isNotBlank()) {
            perAppLangs[activePackageName]?.let { saved ->
                languageCode = saved.languageCode
                bnInputMode = saved.bnInputMode
                hiInputMode = saved.hiInputMode
            }
        }
        appContext = if (sensitive || attribute == null) {
            AppContext.GENERAL
        } else {
            SmartHabitEngine.detectContext(attribute.packageName, attribute.inputType, attribute.imeOptions)
        }
        activeEntity = null
        shifted = false
        capsLock = false
        symbols = false
        symbolPage = 1
        userPinnedExpanded = false
        toolbarExpanded = !cfg.suggestions && !sensitive
        currentWord.clear()
        lastCommittedWord = ""
        Dictionaries.get(this, languageCode)
        refreshThemeAndGeometry(force = false)
        if (currentKind == PanelKind.KEYBOARD) {
            keyboardPanelView?.let { showPanel(it, PanelKind.KEYBOARD, animate = false) }
        }
        updateSuggestions()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        cfg = ImePrefs.load(this)
        refreshThemeAndGeometry(force = false)
        updateSuggestions()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        panelContainer?.getChildAt(0)?.animate()?.cancel()
        super.onConfigurationChanged(newConfig)
        refreshThemeAndGeometry(force = true)
        when (currentKind) {
            PanelKind.KEYBOARD -> keyboardPanelView?.let { showPanel(it, PanelKind.KEYBOARD, animate = false) }
            PanelKind.EMOJI -> openEmojiPanel(animate = false)
            PanelKind.CLIPBOARD -> openClipboardPanel(animate = false)
            PanelKind.AI -> openAiPanel(animate = false)
            PanelKind.MORE -> openMorePanel(animate = false)
            PanelKind.SNIPPETS -> openSnippetsPanel(animate = false)
            PanelKind.VOICE, PanelKind.SPELL -> showKeyboard()
            PanelKind.EDIT -> openEditPanel(animate = false)
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (currentKind == PanelKind.VOICE) {
            voice.onSelectionChanged(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
            return
        }
        // Preserve active composing word across our own commitText() cursor updates so
        // Bengali/Hindi transliteration flushes cleanly and suggestions never flicker.
        // Only clear when text is selected or the cursor actually moved elsewhere.
        if (newSelStart != newSelEnd) {
            currentWord.clear()
            lastCommittedWord = ""
            updateSuggestions()
        } else if (currentWord.isNotEmpty()) {
            val before = wordBeforeCursor()
            if (before.isNotEmpty() && !before.endsWith(currentWord.toString(), ignoreCase = true)) {
                currentWord.clear()
                lastCommittedWord = ""
                updateSuggestions()
            }
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopVoiceEngines()
        super.onFinishInputView(finishingInput)
    }

    override fun onWindowHidden() {
        // Never keep the microphone open behind a hidden keyboard.
        stopVoiceEngines()
        if (currentKind == PanelKind.VOICE) showKeyboard()
        super.onWindowHidden()
    }

    override fun onFinishInput() {
        stopVoiceEngines()
        stopDeleteRepeat()
        persistHabitsIfDirty()
        super.onFinishInput()
    }

    internal fun isPrivate(): Boolean = sensitive || incognitoMode

    override fun onDestroy() {
        panelContainer?.getChildAt(0)?.animate()?.cancel()
        stopDeleteRepeat()
        persistHabitsIfDirty()
        if (clipListenerRegistered) {
            try {
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.removePrimaryClipChangedListener(clipChangedListener)
            } catch (_: Exception) {
            }
            clipListenerRegistered = false
        }
        mainHandler.removeCallbacksAndMessages(null)
        deleteHandler.removeCallbacksAndMessages(null)
        stopVoiceEngines()
        super.onDestroy()
    }

    internal fun isSensitive(info: EditorInfo): Boolean {
        val type = info.inputType
        val variation = type and InputType.TYPE_MASK_VARIATION
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        ) return true
        if ((type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0) return true
        val opts = info.privateImeOptions ?: ""
        if (opts.contains("noPersonalizedLearning")) return true
        return false
    }

    // -------------------------------------------------------- theme/metrics

    internal fun isDark(): Boolean = when (cfg.themeMode) {
        "dark" -> true
        "light" -> false
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    /** Voice teardown can run before the first input view is created. */
    internal fun isUiReady(): Boolean = ::metrics.isInitialized && ::palette.isInitialized

    internal fun refreshMetricsAndPalette() {
        val dm = resources.displayMetrics
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        metrics = KeyboardLayoutEngine.computeMetrics(
            screenWidthPx = dm.widthPixels,
            screenHeightPx = dm.heightPixels,
            density = dm.density,
            heightFactor = cfg.heightFactor,
            numberRow = cfg.numberRow,
            isLandscape = isLandscape,
            oneHandedMode = oneHandedMode,
        )
        palette = KeyboardTheme.palette(
            isDark = isDark(),
            configuredAccent = cfg.accentColor.toInt(),
            amoledDark = cfg.amoledDark,
            keyBorders = cfg.keyBorders,
            themePreset = cfg.themePreset,
        )
    }

    internal fun currentUiSignature(): String {
        val dm = resources.displayMetrics
        val orient = resources.configuration.orientation
        return "${dm.widthPixels}x${dm.heightPixels}@${dm.density}|$orient|${isDark()}|${cfg.amoledDark}|${cfg.keyBorders}|${cfg.themePreset}|${cfg.accentColor}|${cfg.heightFactor}|${cfg.numberRow}|$languageCode|$bnInputMode|$hiInputMode|${oneHandedMode.name}|$incognitoMode|$numpadMode|$phoneNumpadMode"
    }

    internal fun refreshThemeAndGeometry(force: Boolean = false) {
        if (!::metrics.isInitialized || rootView == null) return
        val sig = currentUiSignature()
        if (!force && sig == lastUiSignature) return
        lastUiSignature = sig
        refreshMetricsAndPalette()
        rootView?.setBackgroundColor(palette.keyboardBg)
        panelContainer?.setBackgroundColor(palette.keyboardBg)
        panelContainer?.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            metrics.keyAreaHeightPx,
        )
        rebuildToolbarStrip()
        rebuildKeyboardPanel()
        syncToolbarMode(animate = false)
    }

    internal fun dp(value: Float): Int = (value * metrics.density).roundToInt()

    internal fun currentImeAction(): Int {
        val info = currentInputEditorInfo ?: return EditorInfo.IME_ACTION_NONE
        if ((info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
            return EditorInfo.IME_ACTION_NONE
        }
        return info.imeOptions and EditorInfo.IME_MASK_ACTION
    }

    internal fun isBnNative(): Boolean = languageCode == "bn" && bnInputMode == "native"
    internal fun isBnPhonetic(): Boolean = languageCode == "bn" && bnInputMode != "native"
    internal fun isHiNative(): Boolean = languageCode == "hi" && hiInputMode == "native"
    internal fun isHiPhonetic(): Boolean = languageCode == "hi" && hiInputMode != "native"

    internal fun languageDisplayName(code: String): String = when (code) {
        "bn" -> if (bnInputMode == "native") "বাংলা (কখ)" else "বাংলা (Abc)"
        "hi" -> if (hiInputMode == "native") "हिन्दी (कख)" else "हिन्दी (Abc)"
        else -> "English"
    }

    internal fun languageShortCode(code: String): String = when (code) {
        "bn" -> "বাং"
        "hi" -> "हि"
        else -> "EN"
    }

    internal fun feedback(view: View) {
        ImeFeedback.tap(
            context = this,
            view = view,
            haptics = cfg.haptics,
            strengthMs = cfg.hapticStrengthMs,
            sound = cfg.sound,
        )
    }

    // --------------------------------------------------- toolbar / suggestions

    // --------------------------------------------------------- suggestions

    // ------------------------------------------------------------ keyboards

    // --------------------------------------------------------- KeyListener

    override fun onKeyPressFeedback(view: View) {
        feedback(view)
    }

    override fun onKeyTap(spec: KeySpec) {
        when (spec.action) {
            KeyAction.CHAR -> {
                if (spec.style == KeyStyle.PUNCT || spec.label in PUNCT_SEPARATORS) {
                    commitSeparator(spec.label)
                } else {
                    commitLetter(spec.label)
                    if (shifted && !capsLock && !symbols) {
                        shifted = false
                        rebuildKeyboardPanel()
                    }
                }
            }
            KeyAction.SPACE -> commitSeparator(" ")
            KeyAction.SHIFT -> handleShiftTap()
            KeyAction.BACKSPACE -> deleteOnce()
            KeyAction.SYMBOLS_TOGGLE -> {
                symbols = !symbols
                symbolPage = 1
                rebuildKeyboardPanel()
            }
            KeyAction.SYMBOLS_PAGE_TOGGLE -> {
                symbolPage = if (symbolPage == 1) 2 else 1
                rebuildKeyboardPanel()
            }
            KeyAction.EMOJI -> openEmojiPanel()
            KeyAction.LANGUAGE -> cycleLanguage()
            KeyAction.ENTER -> commitEnter()
        }
    }

    override fun onAlternateSelected(text: String) {
        when (text) {
            "English" -> {
                switchLanguageMode("en", bnInputMode, hiInputMode)
                return
            }
            "বাংলা (Abc)" -> {
                switchLanguageMode("bn", "phonetic", hiInputMode)
                return
            }
            "বাংলা (কখ)" -> {
                switchLanguageMode("bn", "native", hiInputMode)
                return
            }
            "हिन्दी", "हिन्दी (Abc)" -> {
                switchLanguageMode("hi", bnInputMode, "phonetic")
                return
            }
            "हिन्दी (कख)" -> {
                switchLanguageMode("hi", bnInputMode, "native")
                return
            }
        }
        if (text in listOf(",", ".", "।", ";", ":", "!", "?", "…")) {
            commitSeparator(text)
        } else {
            commitLetter(text)
        }
    }

    override fun onEdgeKeyTap(spec: KeySpec, neighborChar: Char?) {
        if (spec.action == KeyAction.CHAR && spec.style == KeyStyle.LETTER &&
            spec.label.length == 1 && neighborChar != null && !symbols
        ) {
            val adjusted = TypingExperienceEngine.resolveEdgeBias(
                currentWord = currentWord.toString(),
                tappedChar = spec.label[0],
                neighborChar = neighborChar,
                languageCode = languageCode,
            )
            if (adjusted != spec.label[0]) {
                onKeyTap(spec.copy(label = adjusted.toString()))
                return
            }
        }
        onKeyTap(spec)
    }

    override fun isKeyPreviewEnabled(): Boolean = cfg.keyPreview

    override fun isGlideAllowedAt(xPx: Float, yPx: Float): Boolean {
        if (!cfg.glideTyping || numpadMode || symbols || isBnNative() || isHiNative() || lastGlideCenters.isEmpty()) {
            return false
        }
        if (yPx < lastLetterRowTopY || yPx > lastLetterRowBottomY) return false
        // Leave the Backspace key zone free for swipe-left word delete!
        if (yPx >= lastRow3TopY && xPx >= metrics.contentWidthPx * 0.82f) return false
        return true
    }

    override fun onGlidePath(points: List<Pair<Float, Float>>) {
        val ic = currentInputConnection ?: return
        val extra = cachedRecentWords + habits.learnedCompletions("")
        val matches = TypingExperienceEngine.decodeGlide(points, lastGlideCenters, languageCode, extra)
        val best = matches.firstOrNull() ?: return
        if (composingActive) {
            ic.finishComposingText()
            composingActive = false
        }
        val output = when {
            isBnPhonetic() -> Transliteration.convert(best, "bn")
            isHiPhonetic() -> Transliteration.convert(best, "hi")
            else -> best
        }
        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        val needsLeadSpace = before.isNotEmpty() && !before.endsWith(' ') && !before.endsWith('\n')
        val lead = if (needsLeadSpace) " " else ""
        ic.commitText("$lead$output ", 1)
        pendingUndo = UndoRecord(UndoRecord.Kind.AUTOCORRECT_REVERT, "", "$lead$output ", System.currentTimeMillis())
        rememberRecentWord(output, previousWord = lastCommittedWord)
        lastCommittedWord = output
        currentWord.clear()
        applyAutoCapIfNeeded()
        updateSuggestions()
    }

    override fun onCursorMove(steps: Int) {
        val ic = currentInputConnection ?: return
        if (composingActive) {
            ic.finishComposingText()
            composingActive = false
        }
        try {
            val before = ic.getTextBeforeCursor(256, 0)?.toString().orEmpty()
            val after = ic.getTextAfterCursor(256, 0)?.toString().orEmpty()
            val currentPos = before.length
            // Soft arrow-event fallback works across every Android editor including WebViews & Terminals.
            val keyCode = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            val count = kotlin.math.abs(steps).coerceIn(1, 6)
            if (before.isNotEmpty() || after.isNotEmpty()) {
                repeat(count) {
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
                }
            }
            if (cfg.haptics && currentPos >= 0) {
                toolbarStrip?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            currentWord.clear()
            updateSuggestions()
        } catch (_: Exception) {
        }
    }

    override fun onSwipeDeleteStart() {
        swipeDeletedBuffer.clear()
    }

    override fun onSwipeDeleteStep() {
        val ic = currentInputConnection ?: return
        if (composingActive) {
            ic.finishComposingText()
            composingActive = false
        }
        val before = ic.getTextBeforeCursor(40, 0)?.toString().orEmpty()
        if (before.isEmpty()) return
        var cut = before.length
        while (cut > 0 && before[cut - 1].isWhitespace()) cut--
        while (cut > 0 && !before[cut - 1].isWhitespace()) cut--
        val deleteCount = before.length - cut
        if (deleteCount > 0) {
            val removed = before.substring(cut)
            swipeDeletedBuffer.insert(0, removed)
            ic.deleteSurroundingText(deleteCount, 0)
            currentWord.clear()
            if (cfg.haptics) {
                toolbarStrip?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
        }
    }

    override fun onSwipeDeleteEnd() {
        if (swipeDeletedBuffer.isNotEmpty()) {
            pendingUndo = UndoRecord(
                UndoRecord.Kind.BULK_DELETE,
                swipeDeletedBuffer.toString(),
                "",
                System.currentTimeMillis(),
            )
            swipeDeletedBuffer.clear()
        }
        updateSuggestions()
    }

    override fun onBackspaceRepeatStart() {
        deleteHandler.removeCallbacks(deleteRepeat)
        deleteRepeatCount = 0
        deleteHandler.post(deleteRepeat)
    }

    override fun onBackspaceRepeatStop() {
        stopDeleteRepeat()
    }

    // -------------------------------------------------------------- input

    internal fun openMainApp() {
        val intent = Intent().setClass(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    // -------------------------------------------------------------- panels

    internal fun syncToolbarActiveHighlights() {
        val radius = dp(18f).toFloat()
        fun neutralActive(active: Boolean) = KeyboardTheme.statefulRounded(
            if (active) palette.iconRippleBg else Color.TRANSPARENT,
            palette.iconRippleBg,
            radius,
        )
        emojiToolbarIcon?.background = neutralActive(currentKind == PanelKind.EMOJI)
        clipboardToolbarIcon?.background = neutralActive(currentKind == PanelKind.CLIPBOARD)
        moreToolbarIcon?.background = neutralActive(
            currentKind == PanelKind.MORE || currentKind == PanelKind.SNIPPETS || currentKind == PanelKind.EDIT,
        )
        aiToolbarIcon?.background = KeyboardTheme.toolbarButtonBg(
            palette, radius, tinted = true,
        )
    }

    internal fun showPanel(view: View, kind: PanelKind, animate: Boolean = true) {
        val container = panelContainer ?: return
        if (kind != PanelKind.VOICE) stopVoiceEngines()
        currentKind = kind
        syncToolbarActiveHighlights()
        val targetHeight = if (kind == PanelKind.AI || kind == PanelKind.SPELL) {
            // Keep AI Magic comfortable while staying anchored to the keyboard footprint.
            max(metrics.keyAreaHeightPx, (metrics.screenHeightPx * 0.36f).roundToInt().coerceAtMost(dp(340f)))
        } else {
            metrics.keyAreaHeightPx
        }
        container.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            targetHeight,
        )
        // Cancel the outgoing animator before detaching its view. Reused keyboard views
        // must never inherit an interrupted panel's opacity or translation.
        container.getChildAt(0)?.animate()?.cancel()
        view.animate().cancel()
        container.removeAllViews()
        (view.parent as? ViewGroup)?.removeView(view)
        container.addView(view)
        view.alpha = 1f
        view.translationY = 0f
        if (animate) {
            view.alpha = 0f
            view.translationY = dp(8f).toFloat()
            view.animate().alpha(1f).translationY(0f)
                .setInterpolator(DecelerateInterpolator(1.5f)).setDuration(140L).start()
        }
    }

    internal fun showKeyboard() {
        val panel = keyboardPanelView ?: buildKeyboardPanel().also { keyboardPanelView = it }
        showPanel(panel, PanelKind.KEYBOARD, animate = true)
    }

    internal fun panelHeader(
        title: String,
        trailing: View? = null,
        accentTitle: Boolean = false,
    ): LinearLayout {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(metrics.contentLeftPx + dp(4f), dp(2f), metrics.contentLeftPx + dp(4f), dp(2f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36f),
            )
        }
        header.addView(
            iconButton(
                icon = KeyboardIcons.backArrow(palette.mainText),
                desc = "Back to keyboard",
                sizeDp = 34f,
                iconSizePx = dp(20f),
            ) { showKeyboard() },
        )
        header.addView(horizontalGap(4f))
        header.addView(
            TextView(this).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(if (accentTitle) palette.aiAccent else palette.mainText)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            },
        )
        if (trailing != null) header.addView(trailing)
        return header
    }

    // ------------------------------------------------------------- Emoji

    // ---------------------------------------------------------- Clipboard

    internal fun emptyStateCard(message: String): TextView = TextView(this).apply {
        text = message
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        setTextColor(palette.secondaryText)
        gravity = Gravity.CENTER
        background = KeyboardTheme.roundedRect(palette.cardBg, dp(10f).toFloat())
        setPadding(dp(14f), dp(18f), dp(14f), dp(18f))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(6f) }
    }

    // ----------------------------------------------------------- Snippets

    // ---------------------------------------------------------- Text Edit

    // --------------------------------------------------------------- More

    // ------------------------------------------------------------- AI Magic

    // -------------------------------------------------------------- voice

    companion object {
        internal val SUPPORTED_LANGS = setOf("en", "bn", "hi")
        internal val PUNCT_SEPARATORS = setOf(",", ".", "।", "!", "?", ";", ":")
    }
}
