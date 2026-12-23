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

    private enum class PanelKind { KEYBOARD, EMOJI, CLIPBOARD, AI, MORE }
    private enum class EmojiTab(val label: String) {
        RECENT("Recent"),
        SMILEYS("Faces"),
        HANDS("Hands"),
        HEARTS("Hearts"),
        OBJECTS("More"),
    }

    private data class AiActionDef(val label: String, val feature: String, val instruction: String)

    private var cfg: ImeSettings = ImeSettings()
    private var languageCode: String = "en"
    private var shifted = false
    private var capsLock = false
    private var lastShiftTapMs = 0L
    private var symbols = false
    private var symbolPage = 1
    private var sensitive = false
    private var toolbarExpanded = true
    private var userPinnedExpanded = false
    private var activeEmojiTab = EmojiTab.SMILEYS
    private val currentWord = StringBuilder()

    private var rootView: LinearLayout? = null
    private var toolbarStrip: FrameLayout? = null
    private var toolbarActionsRow: LinearLayout? = null
    private var suggestionBarRow: LinearLayout? = null
    private var suggestionSlotsContainer: LinearLayout? = null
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
        refreshMetricsAndPalette()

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
        syncToolbarMode(animate = false)
        return root
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        cfg = ImePrefs.load(this)
        languageCode = cfg.language.takeIf { it in SUPPORTED_LANGS } ?: "en"
        sensitive = attribute?.let { isSensitive(it) } ?: false
        shifted = false
        capsLock = false
        symbols = false
        symbolPage = 1
        userPinnedExpanded = false
        currentWord.clear()
        refreshThemeAndGeometry()
        if (currentKind == PanelKind.KEYBOARD) {
            keyboardPanelView?.let { showPanel(it, PanelKind.KEYBOARD, animate = false) }
        }
        updateSuggestions()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        cfg = ImePrefs.load(this)
        refreshThemeAndGeometry()
        updateSuggestions()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshThemeAndGeometry()
        when (currentKind) {
            PanelKind.KEYBOARD -> keyboardPanelView?.let { showPanel(it, PanelKind.KEYBOARD, animate = false) }
            PanelKind.EMOJI -> openEmojiPanel(animate = false)
            PanelKind.CLIPBOARD -> openClipboardPanel(animate = false)
            PanelKind.AI -> openAiPanel(animate = false)
            PanelKind.MORE -> openMorePanel(animate = false)
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // Preserve active composing word across our own commitText() cursor updates so
        // Bengali/Hindi transliteration actually flushes on Space/punctuation. Clear only
        // when text is selected or the cursor jumped away from the tracked word.
        if (newSelStart != newSelEnd) {
            currentWord.clear()
        } else if (currentWord.isNotEmpty()) {
            val before = wordBeforeCursor()
            if (!before.endsWith(currentWord.toString(), ignoreCase = true)) {
                currentWord.clear()
            }
        }
        updateSuggestions()
    }

    override fun onFinishInput() {
        stopDeleteRepeat()
        super.onFinishInput()
    }

    override fun onDestroy() {
        stopDeleteRepeat()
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
        )
        palette = KeyboardTheme.palette(isDark(), cfg.accentColor.toInt())
    }

    private fun refreshThemeAndGeometry() {
        if (!::metrics.isInitialized || rootView == null) return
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

    private fun languageDisplayName(code: String): String = when (code) {
        "bn" -> "বাংলা"
        "hi" -> "हिन्दी"
        else -> "English"
    }

    private fun languageShortCode(code: String): String = when (code) {
        "bn" -> "বাং"
        "hi" -> "हि"
        else -> "EN"
    }

    private fun feedback(view: View) {
        if (cfg.haptics) {
            try {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            } catch (_: Exception) {
            }
        }
        if (cfg.sound) {
            try {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
            } catch (_: Exception) {
            }
        }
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
        val showSuggestions = !toolbarExpanded && (activeSuggestions.isNotEmpty() || sensitive)
        val expandedView = toolbarActionsRow ?: return
        val compactView = suggestionBarRow ?: return
        aiToolbarIcon?.alpha = if (sensitive) 0.35f else 1f
        aiSuggestionIcon?.alpha = if (sensitive) 0.35f else 1f

        val incoming = if (showSuggestions) compactView else expandedView
        val outgoing = if (showSuggestions) expandedView else compactView
        if (incoming.visibility == View.VISIBLE && outgoing.visibility != View.VISIBLE) return

        if (animate) {
            outgoing.animate().cancel()
            incoming.animate().cancel()
            outgoing.visibility = View.GONE
            incoming.alpha = 0f
            incoming.translationX = dp(if (showSuggestions) 6f else -6f).toFloat()
            incoming.visibility = View.VISIBLE
            incoming.animate().alpha(1f).translationX(0f).setDuration(110L).start()
        } else {
            outgoing.visibility = View.GONE
            incoming.alpha = 1f
            incoming.translationX = 0f
            incoming.visibility = View.VISIBLE
        }
    }

    private fun horizontalGap(widthDp: Float): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(widthDp), 1)
    }

    private fun verticalGap(heightPx: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx)
    }

    // --------------------------------------------------------- suggestions

    private fun wordBeforeCursor(): String {
        val text = currentInputConnection?.getTextBeforeCursor(96, 0)?.toString() ?: return ""
        var end = text.length
        while (end > 0) {
            val ch = text[end - 1]
            if (ch.isLetter() || ch == '\'') end-- else break
        }
        return text.substring(end)
    }

    private fun updateSuggestions() {
        val container = suggestionSlotsContainer ?: return
        container.removeAllViews()

        if (sensitive) {
            activeSuggestions = emptyList()
            val notice = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }
            val lock = ImageView(this).apply {
                setImageDrawable(KeyboardIcons.lock(palette.secondaryText))
                layoutParams = LinearLayout.LayoutParams(dp(14f), dp(14f)).apply { marginEnd = dp(5f) }
            }
            val label = TextView(this).apply {
                text = "Password mode — AI & learning off"
                setTextColor(palette.secondaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            notice.addView(lock)
            notice.addView(label)
            container.addView(notice)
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
        if (languageCode != "en" && currentWord.isNotEmpty()) {
            candidates.add(Transliteration.convert(currentWord.toString(), languageCode))
        }
        val word = wordBeforeCursor()
        for (candidate in SuggestionCorpus.suggest(
            word = word,
            language = languageCode,
            recentWords = ImePrefs.recentWords(this),
            includeAutocorrect = cfg.autocorrect,
        )) {
            if (candidate !in candidates) candidates.add(candidate)
        }
        activeSuggestions = candidates.take(3)

        if (activeSuggestions.isNotEmpty()) {
            for (i in 0 until 3) {
                val wordOption = activeSuggestions.getOrNull(i)
                val slot = TextView(this).apply {
                    text = wordOption.orEmpty()
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(dp(4f), 0, dp(4f), 0)
                    setTextColor(if (i == 0 && wordOption != null) palette.mainText else palette.secondaryText)
                    typeface = Typeface.create(
                        if (i == 0) "sans-serif-medium" else "sans-serif",
                        Typeface.NORMAL,
                    )
                    if (wordOption != null) {
                        background = KeyboardTheme.statefulRounded(Color.TRANSPARENT, palette.iconRippleBg, dp(8f).toFloat())
                        setOnClickListener {
                            feedback(it)
                            replaceCurrentWord(wordOption)
                        }
                    }
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                }
                container.addView(slot)
                if (i < 2) {
                    container.addView(
                        View(this).apply {
                            setBackgroundColor(palette.dividerColor)
                            layoutParams = LinearLayout.LayoutParams(max(1, dp(0.75f)), dp(18f))
                        },
                    )
                }
            }
            if (!userPinnedExpanded) {
                toolbarExpanded = false
                syncToolbarMode(animate = true)
            }
        } else {
            userPinnedExpanded = false
            toolbarExpanded = true
            syncToolbarMode(animate = true)
        }
    }

    private fun replaceCurrentWord(replacement: String) {
        val ic = currentInputConnection ?: return
        val removeLength = if (languageCode != "en" && currentWord.isNotEmpty()) {
            currentWord.length
        } else {
            wordBeforeCursor().length
        }
        if (removeLength > 0) ic.deleteSurroundingText(removeLength, 0)
        ic.commitText("$replacement ", 1)
        currentWord.clear()
        updateSuggestions()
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

    private fun buildKeyboardPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(palette.keyboardBg)
            setPadding(0, metrics.topPadPx, 0, metrics.bottomPadPx)
            clipChildren = false
            clipToPadding = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                metrics.keyAreaHeightPx,
            )
        }
        val rows = KeyboardLayoutEngine.buildKeyboardRows(
            metrics = metrics,
            upper = shifted || capsLock,
            capsLock = capsLock,
            symbols = symbols,
            symbolPage = symbolPage,
            languageName = languageDisplayName(languageCode),
            languageCode = languageCode,
        )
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
            panel.addView(rowView)
            if (index < rows.lastIndex) {
                panel.addView(verticalGap(metrics.vGapPx))
            }
        }
        return panel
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
        if (text in listOf(",", ".", "।", ";", ":", "!", "?", "…")) {
            commitSeparator(text)
        } else {
            commitLetter(text)
        }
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
        languageCode = when (languageCode) {
            "en" -> "bn"
            "bn" -> "hi"
            else -> "en"
        }
        ImePrefs.saveLanguage(this, languageCode)
        currentWord.clear()
        rebuildKeyboardPanel()
        updateSuggestions()
    }

    private fun commitLetter(text: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(text, 1)
        if (text.length == 1 && (text[0].isLetter() || text[0] == '\'')) {
            val isUpper = (shifted || capsLock) && languageCode == "en"
            currentWord.append(if (isUpper) text else text.lowercase())
        } else {
            currentWord.clear()
        }
        updateSuggestions()
    }

    private fun commitSeparator(separator: String) {
        val ic = currentInputConnection ?: return
        val finishedWord = currentWord.toString()
        flushTransliteration()
        ic.commitText(separator, 1)
        if (!sensitive && finishedWord.isNotBlank()) {
            ImePrefs.addRecentWord(this, finishedWord)
        }
        currentWord.clear()
        updateSuggestions()
    }

    private fun commitEnter() {
        val ic = currentInputConnection ?: return
        val finishedWord = currentWord.toString()
        flushTransliteration()
        if (!sensitive && finishedWord.isNotBlank()) {
            ImePrefs.addRecentWord(this, finishedWord)
        }
        currentWord.clear()
        val action = currentImeAction()
        if (action != EditorInfo.IME_ACTION_NONE &&
            action != EditorInfo.IME_ACTION_UNSPECIFIED &&
            ic.performEditorAction(action)
        ) {
            updateSuggestions()
            return
        }
        ic.commitText("\n", 1)
        updateSuggestions()
    }

    private fun flushTransliteration() {
        if (languageCode == "en" || currentWord.isEmpty()) return
        val ic = currentInputConnection ?: return
        val word = currentWord.toString()
        val converted = Transliteration.convert(word, languageCode)
        if (converted != word) {
            ic.deleteSurroundingText(word.length, 0)
            ic.commitText(converted, 1)
        }
    }

    private fun deleteOnce() {
        val ic = currentInputConnection ?: return
        if (currentWord.isNotEmpty()) currentWord.deleteCharAt(currentWord.length - 1)
        ic.deleteSurroundingText(1, 0)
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
        moreToolbarIcon?.background = neutralActive(currentKind == PanelKind.MORE)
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

    private fun emojiListForTab(tab: EmojiTab): List<String> = when (tab) {
        EmojiTab.RECENT -> ImePrefs.recentEmojis(this).ifEmpty {
            listOf("😀", "😂", "😊", "❤️", "👍", "🙏", "🔥", "🎉")
        }
        EmojiTab.SMILEYS -> listOf(
            "😀", "😁", "😂", "🤣", "😊", "😍", "😘", "😎",
            "🤔", "😅", "😇", "🙂", "😉", "😋", "🤩", "🥰",
            "😴", "😢", "😭", "😡", "🥺", "😳", "🤯", "🤗",
            "😌", "😬", "🤫", "🤭", "🥳", "😏", "😔", "😷",
        )
        EmojiTab.HANDS -> listOf(
            "👍", "👎", "👏", "🙏", "🙌", "🤝", "👋", "✌️",
            "🤞", "👌", "🤌", "💪", "☝️", "👉", "👈", "🫶",
            "✍️", "🤟", "🤙", "👊", "✊", "🫡", "🤗", "🙋",
        )
        EmojiTab.HEARTS -> listOf(
            "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
            "💔", "❤️‍🔥", "💕", "💖", "💗", "💯", "✨", "⭐",
            "🔥", "🎉", "🎂", "🌹", "🌸", "🦋", "☀️", "🌙",
        )
        EmojiTab.OBJECTS -> listOf(
            "📱", "💻", "⌨️", "📚", "📝", "💰", "⏰", "☕",
            "🍕", "🍔", "🍎", "🚗", "✈️", "🏠", "⚽", "🏏",
            "🎵", "🎬", "📷", "⚡", "🌧️", "✅", "❌", "⚠️",
        )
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
        for (rowEmojis in emojis.chunked(8)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    cellHeight,
                )
            }
            for (i in 0 until 8) {
                val emoji = rowEmojis.getOrNull(i)
                val cell = TextView(this).apply {
                    text = emoji.orEmpty()
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
                    gravity = Gravity.CENTER
                    if (emoji != null) {
                        background = KeyboardTheme.statefulRounded(Color.TRANSPARENT, palette.iconRippleBg, dp(8f).toFloat())
                        setOnClickListener {
                            feedback(it)
                            currentInputConnection?.commitText(emoji, 1)
                            if (!sensitive) ImePrefs.addRecentEmoji(this@TypeGeniusIME, emoji)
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
        if (!sensitive && cfg.clipboardEnabled) {
            try {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val current = clipboard.primaryClip
                if (current != null && current.itemCount > 0) {
                    val text = current.getItemAt(0).coerceToText(this)?.toString()?.take(500)
                    if (!text.isNullOrBlank() && text !in history) {
                        history.add(0, text)
                        ImePrefs.saveClipboardHistory(this, history)
                    }
                }
            } catch (_: Exception) {
            }
        }
        val clearBtn = if (!sensitive && cfg.clipboardEnabled && history.isNotEmpty()) {
            iconButton(
                icon = KeyboardIcons.trash(palette.secondaryText),
                desc = "Clear clipboard history",
                sizeDp = 34f,
                iconSizePx = dp(18f),
            ) {
                ImePrefs.saveClipboardHistory(this@TypeGeniusIME, emptyList())
                openClipboardPanel(animate = false)
            }
        } else {
            null
        }
        root.addView(panelHeader("Clipboard", trailing = clearBtn))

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
            !cfg.clipboardEnabled -> list.addView(
                emptyStateCard("Clipboard history is off. Enable it in TypeGenius Settings → Clipboard."),
            )
            history.isEmpty() -> list.addView(emptyStateCard("Nothing copied yet on this device."))
            else -> {
                for (item in history.take(20)) {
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
                            currentInputConnection?.commitText(item, 1)
                            currentWord.clear()
                            updateSuggestions()
                        }
                    }
                    card.addView(
                        View(this).apply {
                            background = KeyboardTheme.roundedRect(palette.aiAccent, dp(2f).toFloat())
                            layoutParams = LinearLayout.LayoutParams(dp(3f), dp(24f)).apply {
                                marginEnd = dp(10f)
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
        root.addView(panelHeader("Tools"))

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
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Speech recognition is not available on this device.", Toast.LENGTH_LONG).show()
            return
        }
        speechRecognizer?.destroy()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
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
                val text = texts?.firstOrNull()?.trim()
                if (!text.isNullOrBlank()) {
                    currentInputConnection?.commitText("$text ", 1)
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
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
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
