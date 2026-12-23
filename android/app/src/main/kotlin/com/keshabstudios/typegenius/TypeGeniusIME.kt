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

/**
 * TypeGenius AI keyboard — native [InputMethodService].
 *
 * Uses Gboard-inspired proportions, custom lightweight Android Views (no
 * default Button padding/minWidth/elevation), exact pixel row layout via
 * [KeyboardLayoutEngine], original Canvas-drawn icons via [KeyboardIcons],
 * and keeps all typing, transliteration, suggestion, AI Key Hub, clipboard,
 * voice, and privacy behaviors intact.
 */
class TypeGeniusIME : InputMethodService(), KeyListener {

    private enum class PanelKind { KEYBOARD, EMOJI, CLIPBOARD, AI, MORE, SNIPPETS, EDIT }
    private enum class EmojiTab(val label: String) {
        RECENT("Recent"),
        SMILEYS("Faces"),
        HANDS("Hands"),
        HEARTS("Hearts"),
        FOOD("Food"),
        OBJECTS("More"),
        KAOMOJI("Kaomoji"),
    }

    private data class AiActionDef(val label: String, val feature: String, val instruction: String)

    private var cfg: ImeSettings = ImeSettings()
    private var languageCode: String = "en"
    private var bnInputMode: String = "phonetic" // "phonetic" (ABC->বাংলা) or "native" (কখ)
    private var hiInputMode: String = "phonetic" // "phonetic" (ABC->हिन्दी) or "native" (कख)
    private var incognitoMode = false
    private var numpadMode = false
    private var phoneNumpadMode = false
    private var activeClipTag: SmartUtilitiesEngine.ClipTag = SmartUtilitiesEngine.ClipTag.ALL
    private var emojiSearchQuery: String = ""
    private var pendingOtp: String? = null
    private var pendingOtpAtMs: Long = 0L
    private var clipListenerRegistered = false
    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        handleClipboardChanged()
    }
    private var shifted = false
    private var capsLock = false
    private var lastShiftTapMs = 0L
    private var symbols = false
    private var symbolPage = 1
    private var sensitive = false
    private var toolbarExpanded = false
    private var userPinnedExpanded = false
    private var activeEmojiTab = EmojiTab.SMILEYS
    private val currentWord = StringBuilder()
    private var lastCommittedWord: String = ""
    private var cachedRecentWords: MutableList<String> = mutableListOf()
    private val habits = SmartHabitEngine()
    private var appContext: AppContext = AppContext.GENERAL
    private var activeEntity: SmartEntity? = null
    private var lastKeyTapMs: Long = 0L
    private var lastSpaceTapMs: Long = 0L
    private var pendingUndo: UndoRecord? = null
    private var swipeDeletedBuffer = StringBuilder()
    private var editSelectMode = false
    private var composingActive = false
    private var activePackageName: String = ""
    private var oneHandedMode: OneHandedMode = OneHandedMode.OFF
    private var customMacros: MutableList<TextMacro> = mutableListOf()
    private var perAppLangs: MutableMap<String, AppLanguageChoice> = LinkedHashMap()
    private var lastGlideCenters: Map<Char, Pair<Float, Float>> = emptyMap()
    private var lastLetterRowTopY: Float = 0f
    private var lastLetterRowBottomY: Float = 0f
    private var lastRow3TopY: Float = 0f
    private var habitsDirty = false
    private val saveHabitsRunnable = Runnable { persistHabitsIfDirty() }
    private var lastUiSignature: String = ""

    private var rootView: LinearLayout? = null
    private var toolbarStrip: FrameLayout? = null
    private var toolbarActionsRow: LinearLayout? = null
    private var suggestionBarRow: LinearLayout? = null
    private var suggestionSlotsContainer: LinearLayout? = null
    private val suggestionSlotViews: MutableList<TextView> = mutableListOf()
    private val suggestionDividers: MutableList<View> = mutableListOf()
    private var suggestionRowViews: LinearLayout? = null
    private var sensitiveNoticeView: LinearLayout? = null
    private var lastRenderedSensitive: Boolean? = null
    private var lastRenderedSlots: List<String?>? = null
    private val suggestionPrimaryFont: Typeface by lazy { Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val suggestionSecondaryFont: Typeface by lazy { Typeface.create("sans-serif", Typeface.NORMAL) }
    private var aiToolbarIcon: FrameLayout? = null
    private var emojiToolbarIcon: FrameLayout? = null
    private var clipboardToolbarIcon: FrameLayout? = null
    private var moreToolbarIcon: FrameLayout? = null
    private var aiSuggestionIcon: FrameLayout? = null
    private var panelContainer: FrameLayout? = null
    private var keyboardPanelView: View? = null
    private var currentKind = PanelKind.KEYBOARD

    // Cached layout metrics & theme for the current render pass
    private lateinit var metrics: KeyboardMetrics
    private lateinit var palette: KeyboardPalette

    // AI panel state
    private var aiStatusView: TextView? = null
    private var aiResultView: TextView? = null
    private var aiInsertButton: TextView? = null
    private var aiCopyButton: TextView? = null
    private var aiRetryButton: TextView? = null
    private var aiUndoButton: TextView? = null
    private var lastAction: AiActionDef? = null
    private var lastOldSelection: String = ""
    private var lastInsertedText: String = ""
    private var activeSuggestions: List<String> = emptyList()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val deleteHandler = Handler(Looper.getMainLooper())
    private val deleteRepeat = object : Runnable {
        override fun run() {
            deleteOnce()
            deleteHandler.postDelayed(this, 52L)
        }
    }
    private var speechRecognizer: SpeechRecognizer? = null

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
        super.onConfigurationChanged(newConfig)
        refreshThemeAndGeometry(force = true)
        when (currentKind) {
            PanelKind.KEYBOARD -> keyboardPanelView?.let { showPanel(it, PanelKind.KEYBOARD, animate = false) }
            PanelKind.EMOJI -> openEmojiPanel(animate = false)
            PanelKind.CLIPBOARD -> openClipboardPanel(animate = false)
            PanelKind.AI -> openAiPanel(animate = false)
            PanelKind.MORE -> openMorePanel(animate = false)
            PanelKind.SNIPPETS -> openSnippetsPanel(animate = false)
            PanelKind.EDIT -> openEditPanel(animate = false)
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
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

    override fun onFinishInput() {
        stopDeleteRepeat()
        persistHabitsIfDirty()
        super.onFinishInput()
    }

    private fun isPrivate(): Boolean = sensitive || incognitoMode

    private fun registerClipListener() {
        if (clipListenerRegistered) return
        try {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.addPrimaryClipChangedListener(clipChangedListener)
            clipListenerRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun handleClipboardChanged() {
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

    override fun onDestroy() {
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
        speechRecognizer?.destroy()
        speechRecognizer = null
        super.onDestroy()
    }

    private fun isSensitive(info: EditorInfo): Boolean {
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

    private fun isDark(): Boolean = when (cfg.themeMode) {
        "dark" -> true
        "light" -> false
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    private fun refreshMetricsAndPalette() {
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

    private fun currentUiSignature(): String {
        val dm = resources.displayMetrics
        val orient = resources.configuration.orientation
        return "${dm.widthPixels}x${dm.heightPixels}@${dm.density}|$orient|${isDark()}|${cfg.amoledDark}|${cfg.keyBorders}|${cfg.themePreset}|${cfg.accentColor}|${cfg.heightFactor}|${cfg.numberRow}|$languageCode|$bnInputMode|$hiInputMode|${oneHandedMode.name}|$incognitoMode|$numpadMode|$phoneNumpadMode"
    }

    private fun refreshThemeAndGeometry(force: Boolean = false) {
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

    private fun dp(value: Float): Int = (value * metrics.density).roundToInt()

    private fun currentImeAction(): Int {
        val info = currentInputEditorInfo ?: return EditorInfo.IME_ACTION_NONE
        if ((info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
            return EditorInfo.IME_ACTION_NONE
        }
        return info.imeOptions and EditorInfo.IME_MASK_ACTION
    }

    private fun isBnNative(): Boolean = languageCode == "bn" && bnInputMode == "native"
    private fun isBnPhonetic(): Boolean = languageCode == "bn" && bnInputMode != "native"
    private fun isHiNative(): Boolean = languageCode == "hi" && hiInputMode == "native"
    private fun isHiPhonetic(): Boolean = languageCode == "hi" && hiInputMode != "native"

    private fun languageDisplayName(code: String): String = when (code) {
        "bn" -> if (bnInputMode == "native") "বাংলা (কখ)" else "বাংলা (Abc)"
        "hi" -> if (hiInputMode == "native") "हिन्दी (कख)" else "हिन्दी (Abc)"
        else -> "English"
    }

    private fun languageShortCode(code: String): String = when (code) {
        "bn" -> "বাং"
        "hi" -> "हि"
        else -> "EN"
    }

    private fun feedback(view: View) {
        ImeFeedback.tap(
            context = this,
            view = view,
            haptics = cfg.haptics,
            strengthMs = cfg.hapticStrengthMs,
            sound = cfg.sound,
        )
    }

    private fun iconButton(
        icon: Drawable,
        desc: String,
        sizeDp: Float = 36f,
        iconSizePx: Int = metrics.toolbarIconSizePx,
        tintedPill: Boolean = false,
        onClick: () -> Unit,
    ): FrameLayout {
        val maxBtnPx = (metrics.toolbarHeightPx - dp(6f)).coerceAtLeast(dp(26f))
        val sizePx = dp(sizeDp).coerceAtMost(maxBtnPx)
        val clampedIconPx = iconSizePx.coerceAtMost((sizePx * 0.60f).roundToInt())
        val container = FrameLayout(this).apply {
            contentDescription = desc
            isClickable = true
            isFocusable = false
            background = KeyboardTheme.toolbarButtonBg(palette, sizePx / 2f, tinted = tintedPill)
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            setOnClickListener {
                feedback(it)
                onClick()
            }
        }
        val iv = ImageView(this).apply {
            setImageDrawable(icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(clampedIconPx, clampedIconPx, Gravity.CENTER)
        }
        container.addView(iv)
        return container
    }

    // --------------------------------------------------- toolbar / suggestions

    private fun rebuildToolbarStrip() {
        val root = rootView ?: return
        val old = toolbarStrip
        val strip = buildToolbarStrip()
        toolbarStrip = strip
        if (old != null) {
            val idx = root.indexOfChild(old)
            root.removeView(old)
            root.addView(strip, idx.coerceAtLeast(0))
        } else {
            root.addView(strip, 0)
        }
    }

    private fun buildToolbarStrip(): FrameLayout {
        val strip = FrameLayout(this).apply {
            setBackgroundColor(palette.keyboardBg)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                metrics.toolbarHeightPx,
            )
            setPadding(metrics.contentLeftPx + dp(4f), 0, metrics.contentLeftPx + dp(4f), 0)
        }

        // Expanded toolbar state: Left = AI Magic, Emoji, Clipboard, More; Right = Mic, Collapse chevron
        val expanded = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        val aiBtn = iconButton(
            icon = KeyboardIcons.aiSparkle(palette.aiAccent),
            desc = "AI Magic",
            sizeDp = 36f,
            tintedPill = true,
        ) { openAiPanel() }
        aiBtn.alpha = if (sensitive) 0.35f else 1f
        aiToolbarIcon = aiBtn
        expanded.addView(aiBtn)
        expanded.addView(horizontalGap(4f))

        val emojiBtn = iconButton(KeyboardIcons.emoji(palette.secondaryText), "Emoji") { openEmojiPanel() }
        emojiToolbarIcon = emojiBtn
        expanded.addView(emojiBtn)
        expanded.addView(horizontalGap(4f))
        val clipBtn = iconButton(KeyboardIcons.clipboard(palette.secondaryText), "Clipboard") { openClipboardPanel() }
        clipboardToolbarIcon = clipBtn
        expanded.addView(clipBtn)
        expanded.addView(horizontalGap(4f))
        val moreBtn = iconButton(KeyboardIcons.moreGrid(palette.secondaryText), "More options") { openMorePanel() }
        moreToolbarIcon = moreBtn
        expanded.addView(moreBtn)

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        expanded.addView(spacer)

        val micBtn = iconButton(KeyboardIcons.mic(palette.secondaryText), "Voice typing") { startVoice() }
        micBtn.alpha = if (sensitive) 0.35f else 1f
        expanded.addView(micBtn)
        expanded.addView(horizontalGap(2f))
        expanded.addView(
            iconButton(
                icon = KeyboardIcons.chevronLeft(palette.secondaryText),
                desc = "Collapse toolbar",
                sizeDp = 32f,
                iconSizePx = dp(18f),
            ) {
                toolbarExpanded = false
                userPinnedExpanded = false
                syncToolbarMode(animate = true)
            },
        )
        toolbarActionsRow = expanded
        strip.addView(expanded)

        // Compact suggestion state: Left = AI Magic + Expand chevron; Center = 3 balanced suggestions; Right = Mic
        val suggestionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
            visibility = View.GONE
        }
        val aiCompact = iconButton(
            icon = KeyboardIcons.aiSparkle(palette.aiAccent),
            desc = "AI Magic",
            sizeDp = 34f,
            iconSizePx = dp(18f),
            tintedPill = true,
        ) { openAiPanel() }
        aiCompact.alpha = if (sensitive) 0.35f else 1f
        aiSuggestionIcon = aiCompact
        suggestionRow.addView(aiCompact)
        suggestionRow.addView(horizontalGap(2f))
        suggestionRow.addView(
            iconButton(
                icon = KeyboardIcons.chevronRight(palette.secondaryText),
                desc = "Expand toolbar",
                sizeDp = 28f,
                iconSizePx = dp(18f),
            ) {
                toolbarExpanded = true
                userPinnedExpanded = true
                syncToolbarMode(animate = true)
            },
        )

        val slots = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = dp(2f)
                marginEnd = dp(2f)
            }
        }
        // Pre-allocate reusable suggestion views so typing never calls removeAllViews() or blinks.
        suggestionSlotViews.clear()
        suggestionDividers.clear()
        lastRenderedSensitive = null
        lastRenderedSlots = null

        val notice = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        notice.addView(
            ImageView(this).apply {
                setImageDrawable(KeyboardIcons.lock(palette.secondaryText))
                layoutParams = LinearLayout.LayoutParams(dp(14f), dp(14f)).apply { marginEnd = dp(5f) }
            },
        )
        notice.addView(
            TextView(this).apply {
                text = "Password mode — AI & learning off"
                setTextColor(palette.secondaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        sensitiveNoticeView = notice
        slots.addView(notice)

        val rowViews = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        for (i in 0 until 3) {
            val isCenter = (i == 1)
            val tv = TextView(this).apply {
                text = ""
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isCenter) 14.5f else 13.5f)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(6f), dp(5f), dp(6f), dp(5f))
                setTextColor(if (isCenter) palette.mainText else palette.secondaryText)
                typeface = if (isCenter) suggestionPrimaryFont else suggestionSecondaryFont
                isClickable = false
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    val vMargin = dp(4f)
                    topMargin = vMargin
                    bottomMargin = vMargin
                    marginStart = dp(2f)
                    marginEnd = dp(2f)
                }
                setOnClickListener { view ->
                    val chosen = text?.toString().orEmpty()
                    if (chosen.isNotEmpty()) {
                        feedback(view)
                        replaceCurrentWord(chosen)
                    }
                }
            }
            suggestionSlotViews.add(tv)
            rowViews.addView(tv)
            if (i < 2) {
                val div = View(this).apply {
                    setBackgroundColor(palette.dividerColor)
                    layoutParams = LinearLayout.LayoutParams(max(1, dp(0.75f)), dp(18f))
                }
                suggestionDividers.add(div)
                rowViews.addView(div)
            }
        }
        suggestionRowViews = rowViews
        slots.addView(rowViews)

        suggestionSlotsContainer = slots
        suggestionRow.addView(slots)

        val micCompact = iconButton(
            icon = KeyboardIcons.mic(palette.secondaryText),
            desc = "Voice typing",
            sizeDp = 34f,
            iconSizePx = dp(18f),
        ) { startVoice() }
        micCompact.alpha = if (sensitive) 0.35f else 1f
        suggestionRow.addView(micCompact)

        suggestionBarRow = suggestionRow
        strip.addView(suggestionRow)

        return strip
    }

    private fun syncToolbarMode(animate: Boolean) {
        val showSuggestions = !toolbarExpanded && (cfg.suggestions || sensitive)
        val expandedView = toolbarActionsRow ?: return
        val compactView = suggestionBarRow ?: return
        aiToolbarIcon?.alpha = if (sensitive) 0.35f else 1f
        aiSuggestionIcon?.alpha = if (sensitive) 0.35f else 1f

        val incoming = if (showSuggestions) compactView else expandedView
        val outgoing = if (showSuggestions) expandedView else compactView
        if (incoming.visibility == View.VISIBLE && outgoing.visibility != View.VISIBLE) return

        // Avoid alpha-to-zero flash when toggling toolbar state; keep transitions crisp and instant.
        outgoing.animate().cancel()
        incoming.animate().cancel()
        outgoing.visibility = View.GONE
        incoming.alpha = 1f
        incoming.translationX = 0f
        incoming.visibility = View.VISIBLE
        if (animate) {
            incoming.translationX = dp(if (showSuggestions) 4f else -4f).toFloat()
            incoming.animate().translationX(0f).setDuration(90L).start()
        }
    }

    private fun horizontalGap(widthDp: Float): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(widthDp), 1)
    }

    private fun verticalGap(heightPx: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx)
    }

    // --------------------------------------------------------- suggestions

    private fun isWordChar(ch: Char): Boolean {
        if (ch.isLetter() || ch == '\'') return true
        val code = ch.code
        // Bengali + Devanagari blocks including vowel signs (কার), hasanta (্), anusvara, chandrabindu.
        return code in 0x0900..0x09FF && ch != '।' && ch != '॥'
    }

    private fun wordBeforeCursor(): String {
        val text = currentInputConnection?.getTextBeforeCursor(96, 0)?.toString() ?: return ""
        var end = text.length
        while (end > 0) {
            val ch = text[end - 1]
            if (isWordChar(ch)) end-- else break
        }
        return text.substring(end)
    }

    private fun updateSuggestions() {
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
                val nativeCandidates = Transliteration.candidates(activeWord, languageCode)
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
                        ),
                    )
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

            for (i in 0 until 3) {
                val tv = suggestionSlotViews[i]
                val option = arranged[i]
                val isCenter = (i == 1)
                if (option != null) {
                    if (tv.text.toString() != option) tv.text = option
                    tv.isClickable = true
                    val accentHighlight = isCenter && isHighlightedPrimary
                    tv.setTextColor(
                        when {
                            accentHighlight -> palette.aiAccent
                            isCenter -> palette.mainText
                            else -> palette.secondaryText
                        },
                    )
                    tv.typeface = if (isCenter) suggestionPrimaryFont else suggestionSecondaryFont
                    tv.background = if (isCenter) {
                        KeyboardTheme.statefulRounded(
                            palette.chipPressedBg,
                            palette.iconRippleBg,
                            dp(8f).toFloat(),
                            if (accentHighlight) palette.aiAccent else Color.TRANSPARENT,
                            if (accentHighlight) max(1, dp(0.75f)) else 0,
                        )
                    } else {
                        KeyboardTheme.statefulRounded(
                            Color.TRANSPARENT,
                            palette.iconRippleBg,
                            dp(8f).toFloat(),
                        )
                    }
                } else {
                    if (tv.text.isNotEmpty()) tv.text = ""
                    tv.isClickable = false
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

    private fun replaceCurrentWord(replacement: String) {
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

    private fun performSmartEntityAction(entity: SmartEntity, action: String) {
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

    private fun schedulePersistHabits() {
        habitsDirty = true
        mainHandler.removeCallbacks(saveHabitsRunnable)
        mainHandler.postDelayed(saveHabitsRunnable, 2000L)
    }

    private fun persistHabitsIfDirty() {
        if (!habitsDirty) return
        habitsDirty = false
        ImePrefs.saveHabits(this, habits.serialize())
    }

    private fun rememberRecentWord(word: String, previousWord: String = "") {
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

    // ------------------------------------------------------------ keyboards

    private fun rebuildKeyboardPanel() {
        val panel = buildKeyboardPanel()
        keyboardPanelView = panel
        if (currentKind == PanelKind.KEYBOARD) {
            panelContainer?.removeAllViews()
            panelContainer?.addView(panel)
        }
    }

    private fun buildKeyboardPanel(): View {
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
        dock.addView(dockBtn("⤢", "Full width keyboard") { setOneHandedMode(OneHandedMode.OFF) })
        dock.addView(
            dockBtn(if (oneHandedMode == OneHandedMode.LEFT) "→" else "←", "Switch hand side") {
                setOneHandedMode(if (oneHandedMode == OneHandedMode.LEFT) OneHandedMode.RIGHT else OneHandedMode.LEFT)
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

    private fun setOneHandedMode(mode: OneHandedMode) {
        oneHandedMode = mode
        cfg = cfg.copy(oneHandedMode = mode.name)
        ImePrefs.saveOneHandedMode(this, mode.name)
        refreshThemeAndGeometry(force = true)
        if (currentKind == PanelKind.KEYBOARD) showKeyboard()
    }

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

    private fun switchLanguageMode(newLang: String, newBnMode: String, newHiMode: String = hiInputMode) {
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
        deleteHandler.post(deleteRepeat)
    }

    override fun onBackspaceRepeatStop() {
        stopDeleteRepeat()
    }

    private fun handleShiftTap() {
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

    private fun stopDeleteRepeat() {
        deleteHandler.removeCallbacks(deleteRepeat)
    }

    // -------------------------------------------------------------- input

    private fun cycleLanguage() {
        val next = when (languageCode) {
            "en" -> "bn"
            "bn" -> "hi"
            else -> "en"
        }
        switchLanguageMode(next, bnInputMode)
    }

    private fun applyAutoCapIfNeeded() {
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

    private fun commitLetter(text: String) {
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

    private fun commitSeparator(separator: String) {
        val ic = currentInputConnection ?: return
        val now = System.currentTimeMillis()
        val beforeText = ic.getTextBeforeCursor(8, 0)?.toString().orEmpty()

        // 1. Double-space -> ". " (EN) or "। " (BN/HI)
        if (separator == " " && currentWord.isEmpty()) {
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
        if (separator == " ") lastSpaceTapMs = now else lastSpaceTapMs = 0L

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

    private fun commitEnter() {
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

    private fun flushTransliteration() {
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

    private fun deleteOnce() {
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

    private fun openMainApp() {
        val intent = Intent().setClass(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    // -------------------------------------------------------------- panels

    private fun syncToolbarActiveHighlights() {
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

    private fun showPanel(view: View, kind: PanelKind, animate: Boolean = true) {
        val container = panelContainer ?: return
        currentKind = kind
        syncToolbarActiveHighlights()
        val targetHeight = if (kind == PanelKind.AI) {
            // Keep AI Magic comfortable while staying anchored to the keyboard footprint.
            max(metrics.keyAreaHeightPx, (metrics.screenHeightPx * 0.36f).roundToInt().coerceAtMost(dp(340f)))
        } else {
            metrics.keyAreaHeightPx
        }
        container.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            targetHeight,
        )
        container.removeAllViews()
        container.addView(view)
        if (animate) {
            view.alpha = 0f
            view.translationY = dp(8f).toFloat()
            view.animate().alpha(1f).translationY(0f).setDuration(120L).start()
        }
    }

    private fun showKeyboard() {
        val panel = keyboardPanelView ?: buildKeyboardPanel().also { keyboardPanelView = it }
        showPanel(panel, PanelKind.KEYBOARD, animate = true)
    }

    private fun panelHeader(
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

    private fun openEmojiPanel(animate: Boolean = true) {
        showPanel(buildEmojiPanel(), PanelKind.EMOJI, animate = animate)
    }

    private fun emojiListForTab(tab: EmojiTab): List<String> {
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

    private fun buildEmojiPanel(): View {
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
            sizeDp = 34f,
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
                    setTextColor(if (active) palette.enterIconColor else palette.secondaryText)
                    background = KeyboardTheme.roundedRect(
                        if (active) palette.aiAccent else palette.cardBg,
                        dp(11f).toFloat(),
                    )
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
                setTextColor(if (active) palette.enterIconColor else palette.secondaryText)
                background = KeyboardTheme.roundedRect(
                    if (active) palette.aiAccent else palette.chipBg,
                    dp(14f).toFloat(),
                )
                setPadding(dp(11f), dp(5f), dp(11f), dp(5f))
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
        val cellHeight = dp(40f)
        val isKaomojiTab = emojiSearchQuery.isBlank() && activeEmojiTab == EmojiTab.KAOMOJI
        val cols = if (isKaomojiTab) 4 else 8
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
                                ImePrefs.addRecentEmoji(this@TypeGeniusIME, emoji)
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

    // ---------------------------------------------------------- Clipboard

    private fun openClipboardPanel(animate: Boolean = true) {
        showPanel(buildClipboardPanel(), PanelKind.CLIPBOARD, animate = animate)
    }

    private fun buildClipboardPanel(): View {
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
            iconButton(
                icon = KeyboardIcons.trash(palette.secondaryText),
                desc = "Clear unpinned clipboard history",
                sizeDp = 34f,
                iconSizePx = dp(18f),
            ) {
                ImePrefs.saveClipboardHistory(this@TypeGeniusIME, emptyList())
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
                        setTextColor(if (active) palette.enterIconColor else palette.secondaryText)
                        background = KeyboardTheme.roundedRect(
                            if (active) palette.aiAccent else palette.cardBg,
                            dp(11f).toFloat(),
                        )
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
            mergedClips.isEmpty() -> list.addView(emptyStateCard("Nothing copied yet on this device."))
            else -> {
                for (item in mergedClips.take(20)) {
                    val isPinned = item in pinnedClips
                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = KeyboardTheme.statefulRounded(
                            palette.cardBg,
                            palette.chipPressedBg,
                            dp(10f).toFloat(),
                            if (isPinned) palette.aiAccent else palette.dividerColor,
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
                            setTextColor(if (isPinned) palette.aiAccent else palette.secondaryText)
                            gravity = Gravity.CENTER
                            layoutParams = LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { marginEnd = dp(4f) }
                            setOnClickListener {
                                feedback(it)
                                val updated = ImePrefs.loadPinnedClips(this@TypeGeniusIME)
                                if (isPinned) updated.remove(item) else updated.add(0, item)
                                ImePrefs.savePinnedClips(this@TypeGeniusIME, updated)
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
                            setTextColor(palette.secondaryText)
                            gravity = Gravity.CENTER
                            contentDescription = "Delete clip"
                            background = KeyboardTheme.statefulRounded(
                                Color.TRANSPARENT,
                                palette.iconRippleBg,
                                dp(16f).toFloat(),
                            )
                            layoutParams = LinearLayout.LayoutParams(dp(34f), dp(34f)).apply {
                                marginStart = dp(4f)
                            }
                            setOnClickListener {
                                feedback(it)
                                val updated = history.filterNot { entry -> entry == item }
                                ImePrefs.saveClipboardHistory(this@TypeGeniusIME, updated)
                                openClipboardPanel(animate = false)
                            }
                        },
                    )
                    list.addView(card)
                }
            }
        }
        scroll.addView(list)
        root.addView(scroll)
        return root
    }

    private fun emptyStateCard(message: String): TextView = TextView(this).apply {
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

    private fun openSnippetsPanel(animate: Boolean = true) {
        showPanel(buildSnippetsPanel(), PanelKind.SNIPPETS, animate = animate)
    }

    private fun buildSnippetsPanel(): View {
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
            setTextColor(palette.secondaryText)
            background = KeyboardTheme.statefulRounded(palette.chipBg, palette.chipPressedBg, dp(10f).toFloat())
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            setOnClickListener {
                feedback(it)
                habits.reset()
                habitsDirty = false
                cachedRecentWords.clear()
                ImePrefs.clearHabits(this@TypeGeniusIME)
                Toast.makeText(this@TypeGeniusIME, "Learned habits cleared.", Toast.LENGTH_SHORT).show()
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
            list.addView(emptyStateCard("Snippets and habit learning are off in password fields."))
            scroll.addView(list)
            root.addView(scroll)
            return root
        }

        // Pin current clipboard item into quick snippets (never passwords!)
        val pinBtn = TextView(this).apply {
            text = "+ Pin latest copied text as snippet"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = suggestionPrimaryFont
            setTextColor(palette.aiAccent)
            gravity = Gravity.CENTER
            background = KeyboardTheme.statefulRounded(palette.aiTintBg, palette.chipPressedBg, dp(10f).toFloat())
            setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8f) }
            setOnClickListener {
                feedback(it)
                try {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this@TypeGeniusIME)?.toString()?.trim()?.take(200)
                    if (clip.isNullOrBlank()) {
                        Toast.makeText(this@TypeGeniusIME, "Copy text first, then tap to pin.", Toast.LENGTH_SHORT).show()
                    } else {
                        val current = ImePrefs.loadSnippets(this@TypeGeniusIME)
                        current.remove(clip)
                        current.add(0, clip)
                        ImePrefs.saveSnippets(this@TypeGeniusIME, current)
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
        for (item in merged.take(18)) {
            val isPinned = item in pinned
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = KeyboardTheme.statefulRounded(
                    palette.cardBg,
                    palette.chipPressedBg,
                    dp(10f).toFloat(),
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
                        setTextColor(palette.secondaryText)
                        gravity = Gravity.CENTER
                        contentDescription = "Delete snippet"
                        background = KeyboardTheme.statefulRounded(Color.TRANSPARENT, palette.iconRippleBg, dp(16f).toFloat())
                        layoutParams = LinearLayout.LayoutParams(dp(34f), dp(34f))
                        setOnClickListener {
                            feedback(it)
                            val updated = pinned.filterNot { entry -> entry == item }
                            ImePrefs.saveSnippets(this@TypeGeniusIME, updated)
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
            setTextColor(palette.aiAccent)
            gravity = Gravity.CENTER
            background = KeyboardTheme.statefulRounded(palette.aiTintBg, palette.chipPressedBg, dp(10f).toFloat())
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
                    val clip = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this@TypeGeniusIME)?.toString()?.trim()?.take(200)
                    when {
                        code.length < 2 -> Toast.makeText(this@TypeGeniusIME, "Type a 2+ letter code (e.g. addr) first.", Toast.LENGTH_SHORT).show()
                        clip.isNullOrBlank() -> Toast.makeText(this@TypeGeniusIME, "Copy the expansion text first.", Toast.LENGTH_SHORT).show()
                        else -> {
                            customMacros.removeAll { m -> m.trigger.equals(code, ignoreCase = true) }
                            customMacros.add(0, TextMacro(code, clip))
                            ImePrefs.saveMacros(this@TypeGeniusIME, TypingExperienceEngine.serializeMacros(customMacros))
                            Toast.makeText(this@TypeGeniusIME, "Macro saved: $code → ${clip.take(24)}", Toast.LENGTH_SHORT).show()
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
                    dp(10f).toFloat(),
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
                        setTextColor(palette.secondaryText)
                        gravity = Gravity.CENTER
                        contentDescription = "Delete macro"
                        layoutParams = LinearLayout.LayoutParams(dp(34f), dp(34f))
                        setOnClickListener {
                            feedback(it)
                            customMacros.remove(macro)
                            ImePrefs.saveMacros(this@TypeGeniusIME, TypingExperienceEngine.serializeMacros(customMacros))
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

    // ---------------------------------------------------------- Text Edit

    private fun openEditPanel(animate: Boolean = true) {
        showPanel(buildEditPanel(), PanelKind.EDIT, animate = animate)
    }

    private fun buildEditPanel(): View {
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
            setTextColor(if (editSelectMode) palette.enterIconColor else palette.secondaryText)
            background = KeyboardTheme.roundedRect(
                if (editSelectMode) palette.aiAccent else palette.chipBg,
                dp(10f).toFloat(),
            )
            setPadding(dp(9f), dp(4f), dp(9f), dp(4f))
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

        fun editBtn(label: String, accent: Boolean = false, onClick: () -> Unit) = TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = suggestionPrimaryFont
            gravity = Gravity.CENTER
            setTextColor(if (accent) palette.aiAccent else palette.mainText)
            background = KeyboardTheme.statefulRounded(
                if (accent) palette.aiTintBg else palette.cardBg,
                palette.chipPressedBg,
                dp(10f).toFloat(),
                palette.dividerColor,
                max(1, dp(0.75f)),
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(42f), 1f).apply {
                marginStart = dp(3f)
                marginEnd = dp(3f)
            }
            setOnClickListener {
                feedback(it)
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
        rowAct.addView(editBtn("Cut") {
            currentInputConnection?.performContextMenuAction(android.R.id.cut)
        })
        rowAct.addView(editBtn("Paste") {
            currentInputConnection?.performContextMenuAction(android.R.id.paste)
        })
        body.addView(rowAct)

        root.addView(body)
        return root
    }

    // --------------------------------------------------------------- More

    private fun openMorePanel(animate: Boolean = true) {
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
            background = KeyboardTheme.roundedRect(palette.chipBg, dp(10f).toFloat())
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
            setTextColor(if (active) palette.enterIconColor else palette.mainText)
            background = KeyboardTheme.statefulRounded(
                if (active) palette.aiAccent else palette.cardBg,
                palette.chipPressedBg,
                dp(12f).toFloat(),
                if (active) palette.aiAccent else palette.dividerColor,
                max(1, dp(0.75f)),
            )
            setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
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
                            setTextColor(palette.aiAccent)
                            maxLines = 1
                            background = KeyboardTheme.statefulRounded(
                                palette.aiTintBg,
                                palette.chipPressedBg,
                                dp(12f).toFloat(),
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
                    setTextColor(palette.aiAccent)
                    background = KeyboardTheme.roundedRect(palette.aiTintBg, dp(12f).toFloat())
                    setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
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
                            dp(12f).toFloat(),
                            palette.dividerColor,
                            max(1, dp(0.75f)),
                        )
                        setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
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

        data class ToolTile(val label: String, val sub: String, val icon: Drawable, val tinted: Boolean = false, val run: () -> Unit)

        val currentPreset = HeightPreset.fromFactor(cfg.heightFactor)
        val tiles = listOf(
            ToolTile("Voice", "Dictate", KeyboardIcons.mic(palette.mainText)) { startVoice() },
            ToolTile("AI Magic", "Write", KeyboardIcons.aiSparkle(palette.aiAccent), tinted = true) { openAiPanel() },
            ToolTile("Clipboard", "History", KeyboardIcons.clipboard(palette.mainText)) { openClipboardPanel() },
            ToolTile("Emoji", "Picker", KeyboardIcons.emoji(palette.mainText)) { openEmojiPanel() },
            ToolTile("Language", languageShortCode(languageCode), KeyboardIcons.globe(palette.mainText)) {
                cycleLanguage()
                openMorePanel(animate = false)
            },
            ToolTile("Numbers", if (cfg.numberRow) "On" else "Off", KeyboardIcons.numberHash(palette.mainText)) {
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
            ToolTile("One-Hand", oneHandedMode.label, KeyboardIcons.heightAdjust(palette.mainText)) {
                val next = when (oneHandedMode) {
                    OneHandedMode.OFF -> OneHandedMode.RIGHT
                    OneHandedMode.RIGHT -> OneHandedMode.LEFT
                    OneHandedMode.LEFT -> OneHandedMode.OFF
                }
                setOneHandedMode(next)
                openMorePanel(animate = false)
            },
            ToolTile("Preview", if (cfg.keyPreview) "On" else "Off", KeyboardIcons.aiSparkle(palette.mainText)) {
                val next = !cfg.keyPreview
                cfg = cfg.copy(keyPreview = next)
                ImePrefs.saveBoolSetting(this, "keyPreview", next)
                openMorePanel(animate = false)
            },
            ToolTile("Glide", if (cfg.glideTyping) "On" else "Off", KeyboardIcons.aiSparkle(palette.mainText)) {
                val next = !cfg.glideTyping
                cfg = cfg.copy(glideTyping = next)
                ImePrefs.saveBoolSetting(this, "glideTyping", next)
                openMorePanel(animate = false)
            },
            ToolTile("Auto-Cap", if (cfg.autoCap) "On" else "Off", KeyboardIcons.numberHash(palette.mainText)) {
                val next = !cfg.autoCap
                cfg = cfg.copy(autoCap = next)
                ImePrefs.saveBoolSetting(this, "autoCap", next)
                openMorePanel(animate = false)
            },
            ToolTile("2×Space", if (cfg.doubleSpacePeriod) "On" else "Off", KeyboardIcons.numberHash(palette.mainText)) {
                val next = !cfg.doubleSpacePeriod
                cfg = cfg.copy(doubleSpacePeriod = next)
                ImePrefs.saveBoolSetting(this, "doubleSpacePeriod", next)
                openMorePanel(animate = false)
            },
            ToolTile("Snippets", "Macros", KeyboardIcons.clipboard(palette.mainText)) { openSnippetsPanel() },
            ToolTile("Incognito", if (incognitoMode) "On" else "Off", KeyboardIcons.settings(palette.mainText), tinted = incognitoMode) {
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
            ToolTile("Borders", if (cfg.keyBorders) "On" else "Off", KeyboardIcons.numberHash(palette.mainText)) {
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
            ToolTile("AI Reply", "Smart", KeyboardIcons.aiSparkle(palette.aiAccent), tinted = true) { openAiPanel() },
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
                        background = KeyboardTheme.statefulRounded(
                            palette.cardBg,
                            palette.chipPressedBg,
                            dp(12f).toFloat(),
                        )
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
                            if (tile.tinted) palette.aiTintBg else palette.specialKeyBg,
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
                            setTextColor(palette.mainText)
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        },
                    )
                    cell.addView(
                        TextView(this).apply {
                            text = tile.sub
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                            setTextColor(palette.secondaryText)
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

    // ------------------------------------------------------------- AI Magic

    private fun aiActions(): List<AiActionDef> {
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

    private fun sourceText(): Pair<String, Boolean> {
        val ic = currentInputConnection ?: return "" to false
        val selected = ic.getSelectedText(0)?.toString()
        if (!selected.isNullOrBlank()) return selected to true
        val before = ic.getTextBeforeCursor(1000, 0)?.toString() ?: return "" to false
        return before.substringAfterLast("\n").trim() to false
    }

    private fun openAiPanel(animate: Boolean = true) {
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

    private fun setBarButtonEnabled(button: TextView?, enabled: Boolean) {
        button?.isEnabled = enabled
        button?.alpha = if (enabled) 1f else 0.42f
    }

    private fun setAiButtonsEnabled(enabled: Boolean) {
        setBarButtonEnabled(aiInsertButton, enabled)
        setBarButtonEnabled(aiCopyButton, enabled)
        setBarButtonEnabled(aiRetryButton, enabled)
    }

    private fun runAi(actionDef: AiActionDef) {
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
        lastOldSelection = if (hadSelection) source else ""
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
                        this@TypeGeniusIME,
                        freshCfg.aiUsageCount,
                        result.model,
                    )
                    cfg = ImePrefs.load(this@TypeGeniusIME)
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

    private fun insertAiResult() {
        val result = aiResultView?.text?.toString()?.trim().orEmpty()
        if (result.isEmpty()) return
        val ic = currentInputConnection ?: return
        ic.commitText(result, 1)
        lastInsertedText = result
        setBarButtonEnabled(aiUndoButton, true)
        aiStatusView?.text = "Inserted. Tap Undo to restore the previous text."
        currentWord.clear()
    }

    private fun copyAiResult() {
        val result = aiResultView?.text?.toString()?.trim().orEmpty()
        if (result.isEmpty()) return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("TypeGenius AI", result))
        aiStatusView?.text = "Copied to clipboard."
    }

    private fun undoAiInsert() {
        val ic = currentInputConnection ?: return
        val inserted = lastInsertedText
        if (inserted.isNotEmpty()) {
            ic.deleteSurroundingText(inserted.length, 0)
            if (lastOldSelection.isNotEmpty()) {
                ic.commitText(lastOldSelection, 1)
            }
            lastInsertedText = ""
        }
        setBarButtonEnabled(aiUndoButton, false)
        aiStatusView?.text = "Undone."
        currentWord.clear()
    }

    // -------------------------------------------------------------- voice

    private fun startVoice() {
        if (sensitive) {
            Toast.makeText(this, "Voice typing is off in password fields.", Toast.LENGTH_SHORT).show()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(
                this,
                "Microphone permission needed — opening TypeGenius to allow it.",
                Toast.LENGTH_LONG,
            ).show()
            openMainApp()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this) &&
            !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(this))
        ) {
            Toast.makeText(this, "Speech recognition is not available on this device.", Toast.LENGTH_LONG).show()
            return
        }
        speechRecognizer?.destroy()
        val useOnDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        val recognizer = if (useOnDevice) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        } else {
            SpeechRecognizer.createSpeechRecognizer(this)
        }
        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                Toast.makeText(this@TypeGeniusIME, "🎤 Listening… speak now", Toast.LENGTH_SHORT).show()
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                if (!partial.isNullOrBlank()) {
                    currentInputConnection?.setComposingText(
                        SmartUtilitiesEngine.applyVoicePunctuation(partial),
                        1,
                    )
                    composingActive = true
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onError(error: Int) {
                val message = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that — tap Mic and try again."
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    SpeechRecognizer.ERROR_NETWORK -> "Voice typing needs a network connection here."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "Microphone permission is missing."
                    else -> "Voice typing failed. Please retry."
                }
                Toast.makeText(this@TypeGeniusIME, message, Toast.LENGTH_LONG).show()
            }

            override fun onResults(results: Bundle?) {
                val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val raw = texts?.firstOrNull()?.trim()
                if (!raw.isNullOrBlank()) {
                    val formatted = SmartUtilitiesEngine.applyVoicePunctuation(raw)
                    // commitText replaces active composing text from onPartialResults cleanly without duplication.
                    currentInputConnection?.commitText("$formatted ", 1)
                    composingActive = false
                    currentWord.clear()
                    updateSuggestions()
                }
            }
        })
        val locale = when (languageCode) {
            "bn" -> "bn-IN"
            "hi" -> "hi-IN"
            else -> "en-US"
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        try {
            Toast.makeText(this, "Listening… speak now", Toast.LENGTH_SHORT).show()
            recognizer.startListening(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Could not start voice recognition on this device.", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private val SUPPORTED_LANGS = setOf("en", "bn", "hi")
        private val PUNCT_SEPARATORS = setOf(",", ".", "।", "!", "?", ";", ":")
    }
}
