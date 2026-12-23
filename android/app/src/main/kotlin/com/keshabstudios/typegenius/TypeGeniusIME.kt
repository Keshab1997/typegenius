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

/**
 * TypeGenius AI keyboard — native [InputMethodService].
 *
 * Uses Gboard-inspired proportions, custom lightweight Android Views (no
 * default Button padding/minWidth/elevation), exact pixel row layout via
 * [KeyboardLayoutEngine], original Canvas-drawn icons via [KeyboardIcons],
 * and keeps all typing, transliteration, suggestion, AI Key Hub, clipboard,
 * voice, and privacy behaviors intact.
 */
internal enum class PanelKind { KEYBOARD, EMOJI, CLIPBOARD, AI, MORE, SNIPPETS, EDIT, VOICE }
internal enum class EmojiTab(val label: String) {
    RECENT("Recent"),
    SMILEYS("Faces"),
    HANDS("Hands"),
    HEARTS("Hearts"),
    FOOD("Food"),
    OBJECTS("More"),
    KAOMOJI("Kaomoji"),
}

internal data class AiActionDef(val label: String, val feature: String, val instruction: String)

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
    internal var lastInsertedText: String = ""
    internal var activeSuggestions: List<String> = emptyList()

    internal val mainHandler = Handler(Looper.getMainLooper())
    internal val deleteHandler = Handler(Looper.getMainLooper())
    internal val deleteRepeat = object : Runnable {
        override fun run() {
            deleteOnce()
            deleteHandler.postDelayed(this, 52L)
        }
    }
    internal val voice by lazy { VoiceController(this) }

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
            voice.stop()
            if (currentKind == PanelKind.VOICE) showKeyboard()
        }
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
            PanelKind.VOICE -> showKeyboard()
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
        voice.stop()
        super.onFinishInputView(finishingInput)
    }

    override fun onWindowHidden() {
        // Never keep the microphone open behind a hidden keyboard.
        voice.stop()
        if (currentKind == PanelKind.VOICE) showKeyboard()
        super.onWindowHidden()
    }

    override fun onFinishInput() {
        voice.stop()
        stopDeleteRepeat()
        persistHabitsIfDirty()
        super.onFinishInput()
    }

    internal fun isPrivate(): Boolean = sensitive || incognitoMode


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
        voice.stop()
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

    internal fun iconButton(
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

    internal fun rebuildToolbarStrip() {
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

    internal fun buildToolbarStrip(): FrameLayout {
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

    internal fun syncToolbarMode(animate: Boolean) {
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

    internal fun horizontalGap(widthDp: Float): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(widthDp), 1)
    }

    internal fun verticalGap(heightPx: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx)
    }

    // --------------------------------------------------------- suggestions

    internal fun isWordChar(ch: Char): Boolean {
        if (ch.isLetter() || ch == '\'') return true
        val code = ch.code
        // Bengali + Devanagari blocks including vowel signs (কার), hasanta (্), anusvara, chandrabindu.
        return code in 0x0900..0x09FF && ch != '।' && ch != '॥'
    }

    internal fun wordBeforeCursor(): String {
        val text = currentInputConnection?.getTextBeforeCursor(96, 0)?.toString() ?: return ""
        var end = text.length
        while (end > 0) {
            val ch = text[end - 1]
            if (isWordChar(ch)) end-- else break
        }
        return text.substring(end)
    }

    internal fun updateSuggestions() {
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

    internal fun replaceCurrentWord(replacement: String) {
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

    internal fun performSmartEntityAction(entity: SmartEntity, action: String) {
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

    internal fun schedulePersistHabits() {
        habitsDirty = true
        mainHandler.removeCallbacks(saveHabitsRunnable)
        mainHandler.postDelayed(saveHabitsRunnable, 2000L)
    }

    internal fun persistHabitsIfDirty() {
        if (!habitsDirty) return
        habitsDirty = false
        ImePrefs.saveHabits(this, habits.serialize())
    }

    internal fun rememberRecentWord(word: String, previousWord: String = "") {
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

    internal fun rebuildKeyboardPanel() {
        val panel = buildKeyboardPanel()
        keyboardPanelView = panel
        if (currentKind == PanelKind.KEYBOARD) {
            panelContainer?.removeAllViews()
            panelContainer?.addView(panel)
        }
    }

    internal fun buildKeyboardPanel(): View {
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
        dock.addView(dockBtn("⤢", "Full width keyboard") { applyOneHandedMode(OneHandedMode.OFF) })
        dock.addView(
            dockBtn(if (oneHandedMode == OneHandedMode.LEFT) "→" else "←", "Switch hand side") {
                applyOneHandedMode(if (oneHandedMode == OneHandedMode.LEFT) OneHandedMode.RIGHT else OneHandedMode.LEFT)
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

    internal fun applyOneHandedMode(mode: OneHandedMode) {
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
        if (kind != PanelKind.VOICE) voice.stop()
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
