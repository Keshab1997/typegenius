package com.keshabstudios.typegenius

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * TypeGenius AI keyboard — native [InputMethodService].
 *
 * The keyboard engine is deliberately dependency-free Android Views so it
 * starts fast and works fully offline for plain typing. AI Magic calls the
 * existing AI Key Hub gateway (see AiHubClient) only when the user taps an
 * action, never per-keystroke, and never in password / no-learning fields.
 */
class TypeGeniusIME : InputMethodService() {

    private enum class PanelKind { KEYBOARD, EMOJI, CLIPBOARD, AI, MORE }

    private data class AiActionDef(val label: String, val feature: String, val instruction: String)

    private var cfg: ImeSettings = ImeSettings()
    private var languageCode: String = "en"
    private var shifted = false
    private var symbols = false
    private var sensitive = false
    private val currentWord = StringBuilder()

    private var panelContainer: FrameLayout? = null
    private var keyboardPanelView: View? = null
    private var emojiPanelView: View? = null
    private var currentKind = PanelKind.KEYBOARD
    private var suggestionChips: LinearLayout? = null
    private var langButton: Button? = null
    private var aiToolbarButton: Button? = null

    // AI panel state
    private var aiStatusView: TextView? = null
    private var aiResultView: TextView? = null
    private var aiInsertButton: Button? = null
    private var aiCopyButton: Button? = null
    private var aiRetryButton: Button? = null
    private var aiUndoButton: Button? = null
    private var lastAction: AiActionDef? = null
    private var lastOldSelection: String = ""
    private var lastInsertedText: String = ""

    private val mainHandler = Handler(Looper.getMainLooper())
    private val deleteHandler = Handler(Looper.getMainLooper())
    private val deleteRepeat = object : Runnable {
        override fun run() {
            deleteOnce()
            deleteHandler.postDelayed(this, 55)
        }
    }
    private var speechRecognizer: SpeechRecognizer? = null

    // ------------------------------------------------------------ lifecycle

    override fun onCreateInputView(): View {
        cfg = ImePrefs.load(this)
        languageCode = cfg.language.ifBlank { "en" }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(surfaceColor())
        }
        root.addView(buildToolbar())
        root.addView(buildSuggestionRow())
        panelContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        root.addView(panelContainer)
        refreshKeyboard()
        showKeyboard()
        return root
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        cfg = ImePrefs.load(this)
        languageCode = cfg.language.takeIf { it in listOf("en", "bn", "hi") } ?: "en"
        sensitive = attribute?.let { isSensitive(it) } ?: false
        shifted = false
        symbols = false
        currentWord.clear()
        refreshToolbar()
        refreshKeyboard()
        if (currentKind == PanelKind.KEYBOARD) showKeyboard()
        updateSuggestions()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        cfg = ImePrefs.load(this)
        refreshToolbar()
        refreshKeyboard()
        updateSuggestions()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        currentWord.clear()
        updateSuggestions()
    }

    override fun onFinishInput() {
        stopDeleteRepeat()
        super.onFinishInput()
    }

    override fun onDestroy() {
        stopDeleteRepeat()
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

    // --------------------------------------------------------------- colours

    private fun isDark(): Boolean = when (cfg.themeMode) {
        "dark" -> true
        "light" -> false
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    private fun surfaceColor(): Int = if (isDark()) 0xFF1F2937.toInt() else 0xFFFFFFFF.toInt()
    private fun keyColor(): Int = if (isDark()) 0xFF374151.toInt() else 0xFFE5E7EB.toInt()
    private fun textColor(): Int = if (isDark()) 0xFFFFFFFF.toInt() else 0xFF111827.toInt()
    private fun subTextColor(): Int = if (isDark()) 0xFF9CA3AF.toInt() else 0xFF6B7280.toInt()
    private fun accentColor(): Int = cfg.accentColor.toInt()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusDp: Int = 10): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
        }
    }

    private fun keyHeight(): Int = dp((54 * cfg.heightFactor).toInt().coerceIn(38, 84))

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

    // --------------------------------------------------------------- toolbar

    private fun buildToolbar(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(2))
        }
        fun tool(label: String, action: () -> Unit): Button {
            val button = Button(this).apply {
                text = label
                textSize = 13f
                isAllCaps = false
                setTextColor(textColor())
                background = rounded(if (isDark()) 0xFF111827.toInt() else 0xFFF3F4F6.toInt(), 8)
                layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                    marginEnd = dp(3)
                }
                setOnClickListener {
                    feedback(it)
                    action()
                }
            }
            row.addView(button)
            return button
        }
        aiToolbarButton = tool("✨ AI Magic") { openAiPanel() }
        tool("😀") { openEmojiPanel() }
        tool("📋") { openClipboardPanel() }
        langButton = tool("🌐 ${languageLabel(languageCode)}") { cycleLanguage() }
        tool("🎤") { startVoice() }
        tool("⚙") { openMainApp() }
        tool("⋯") { openMorePanel() }
        return row
    }

    private fun refreshToolbar() {
        langButton?.text = "🌐 ${languageLabel(languageCode)}"
        aiToolbarButton?.alpha = if (sensitive) 0.35f else 1.0f
    }

    private fun languageLabel(code: String): String = when (code) {
        "bn" -> "বাং"
        "hi" -> "हि"
        else -> "EN"
    }

    private fun cycleLanguage() {
        languageCode = when (languageCode) {
            "en" -> "bn"
            "bn" -> "hi"
            else -> "en"
        }
        ImePrefs.saveLanguage(this, languageCode)
        currentWord.clear()
        refreshToolbar()
        refreshKeyboard()
        updateSuggestions()
    }

    private fun openMainApp() {
        val intent = Intent().setClass(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    // ------------------------------------------------------- suggestion row

    private fun buildSuggestionRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(2), dp(8), dp(2))
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        suggestionChips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        row.addView(suggestionChips)
        return row
    }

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
        val container = suggestionChips ?: return
        container.removeAllViews()
        if (sensitive) {
            container.addView(TextView(this).apply {
                text = "🔒 Password field — suggestions & AI off"
                setTextColor(subTextColor())
                textSize = 13f
            })
            return
        }
        if (!cfg.suggestions) return
        val candidates = mutableListOf<String>()
        if (languageCode != "en" && currentWord.isNotEmpty()) {
            candidates.add(Transliteration.convert(currentWord.toString(), languageCode))
        }
        val word = wordBeforeCursor()
        for (candidate in SuggestionCorpus.suggest(word, languageCode, ImePrefs.recentWords(this))) {
            if (candidate !in candidates) candidates.add(candidate)
        }
        for (candidate in candidates.take(3)) {
            val chip = Button(this).apply {
                text = candidate
                textSize = 14f
                isAllCaps = false
                setTextColor(textColor())
                background = rounded(keyColor(), 8)
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(34),
                ).apply { marginEnd = dp(6) }
                setOnClickListener {
                    feedback(it)
                    replaceCurrentWord(candidate)
                }
            }
            container.addView(chip)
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

    private fun keyButton(label: String, weight: Float = 1f, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = if (label.length == 1) 17f else 14f
            isAllCaps = false
            setTextColor(textColor())
            background = rounded(keyColor(), 10)
            stateListAnimator = null
            layoutParams = LinearLayout.LayoutParams(0, keyHeight(), weight).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            setOnClickListener {
                feedback(it)
                onClick()
            }
        }
    }

    private fun keyRow(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
    }

    private fun refreshKeyboard() {
        keyboardPanelView = buildKeyboardPanel()
        if (currentKind == PanelKind.KEYBOARD) {
            panelContainer?.removeAllViews()
            panelContainer?.addView(keyboardPanelView)
        }
    }

    private fun buildKeyboardPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3), dp(3), dp(3), dp(6))
            setBackgroundColor(surfaceColor())
        }
        if (symbols) {
            buildSymbols(panel)
        } else {
            buildLetters(panel)
        }
        // Bottom row
        val bottom = keyRow()
        bottom.addView(keyButton(if (symbols) "ABC" else "?123", 1.4f) {
            symbols = !symbols
            refreshKeyboard()
        })
        bottom.addView(keyButton(",", 1f) { commitSeparator(",") })
        bottom.addView(keyButton("😀", 1f) { openEmojiPanel() })
        bottom.addView(keyButton("🌐", 1f) { cycleLanguage() })
        val space = keyButton(when (languageCode) { "bn" -> "বাংলা space"; "hi" -> "हिन्दी space"; else -> "English space" }, 4.6f) {
            commitSeparator(" ")
        }
        space.setTextColor(subTextColor())
        bottom.addView(space)
        bottom.addView(keyButton(".", 1f) { commitSeparator(".") })
        bottom.addView(keyButton("⏎", 1.4f) { commitEnter() })
        panel.addView(bottom)
        return panel
    }

    private fun buildLetters(panel: LinearLayout) {
        if (cfg.numberRow) {
            val numbers = keyRow()
            for (d in "1234567890") {
                numbers.addView(keyButton(d.toString()) { commitLetter(d.toString()) })
            }
            panel.addView(numbers)
        }
        for (rowText in listOf("qwertyuiop", "asdfghjkl")) {
            val row = keyRow()
            for (ch in rowText) {
                val label = if (shifted) ch.uppercase() else ch.toString()
                row.addView(keyButton(label) { commitLetter(label) })
            }
            panel.addView(row)
        }
        val third = keyRow()
        val shift = keyButton("⇧", 1.5f) {
            shifted = !shifted
            refreshKeyboard()
        }
        shift.setTextColor(if (shifted) accentColor() else textColor())
        third.addView(shift)
        for (ch in "zxcvbnm") {
            val label = if (shifted) ch.uppercase() else ch.toString()
            third.addView(keyButton(label) { commitLetter(label) })
        }
        third.addView(backspaceKey(1.5f))
        panel.addView(third)
    }

    private fun buildSymbols(panel: LinearLayout) {
        val rows = listOf(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            listOf("-", "/", ":", ";", "(", ")", "&", "@", "\"", "."),
        )
        for (symbolsRow in rows) {
            val row = keyRow()
            for (symbol in symbolsRow) {
                row.addView(keyButton(symbol) { commitLetter(symbol) })
            }
            panel.addView(row)
        }
        val third = keyRow()
        third.addView(keyButton("ABC", 1.5f) {
            symbols = false
            refreshKeyboard()
        })
        for (symbol in listOf(",", "?", "!", "'")) {
            third.addView(keyButton(symbol) { commitSeparator(symbol) })
        }
        third.addView(backspaceKey(1.5f))
        panel.addView(third)
    }

    private fun backspaceKey(weight: Float): Button {
        val button = keyButton("⌫", weight) { deleteOnce() }
        button.setOnLongClickListener {
            deleteHandler.removeCallbacks(deleteRepeat)
            deleteHandler.post(deleteRepeat)
            true
        }
        button.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
                stopDeleteRepeat()
            }
            false
        }
        return button
    }

    private fun stopDeleteRepeat() {
        deleteHandler.removeCallbacks(deleteRepeat)
    }

    // -------------------------------------------------------------- input

    private fun commitLetter(text: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(text, 1)
        // Track the current word (letters only) for transliteration+suggestions.
        if (text.length == 1 && (text[0].isLetter() || text[0] == '\'')) {
            currentWord.append(if (shifted && languageCode == "en") text else text.lowercase())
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
        val action = (currentInputEditorInfo?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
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
            ic.deleteSurroundingText(word.length, word.length)
            ic.commitText(converted, 1)
        }
    }

    private fun deleteOnce() {
        val ic = currentInputConnection ?: return
        if (currentWord.isNotEmpty()) currentWord.deleteCharAt(currentWord.length - 1)
        ic.deleteSurroundingText(1, 1)
        updateSuggestions()
    }

    // --------------------------------------------------------------- panels

    private fun replacePanel(view: View, kind: PanelKind) {
        currentKind = kind
        panelContainer?.removeAllViews()
        panelContainer?.addView(view)
    }

    private fun showKeyboard() {
        val panel = keyboardPanelView ?: buildKeyboardPanel().also { keyboardPanelView = it }
        replacePanel(panel, PanelKind.KEYBOARD)
    }

    private fun panelHeader(title: String): LinearLayout {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        header.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(textColor())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val close = Button(this).apply {
            text = "⌨ Keyboard"
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(accentColor(), 8)
            setOnClickListener {
                feedback(it)
                showKeyboard()
            }
        }
        header.addView(close)
        return header
    }

    // Emoji
    private fun openEmojiPanel() {
        if (emojiPanelView == null) emojiPanelView = buildEmojiPanel()
        replacePanel(emojiPanelView!!, PanelKind.EMOJI)
    }

    private fun buildEmojiPanel(): View {
        val scroll = ScrollView(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(6))
            setBackgroundColor(surfaceColor())
        }
        panel.addView(panelHeader("😀 Emoji"))
        val emojis = listOf(
            "😀", "😁", "😂", "🤣", "😊", "😍", "😘", "😎",
            "🤔", "😴", "😢", "😭", "😡", "🥺", "😇", "🙂",
            "👍", "👎", "👏", "🙏", "💪", "🔥", "❤️", "💯",
            "🎉", "🎂", "⚽", "🏏", "🚗", "✈️", "🏠", "📱",
            "💻", "📚", "💰", "⏰", "☕", "🍕", "🍔", "⚡",
            "🌙", "☀️", "🌧️", "⭐", "✨", "✅", "❌", "⚠️",
            "👋", "🙌", "🤝", "💔", "💙", "💚", "🧡", "💜",
            "🐶", "🐱", "🦁", "🐯", "🐸", "🦋", "🌹", "🍎",
        )
        for (rowEmojis in emojis.chunked(8)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (emoji in rowEmojis) {
                val button = Button(this).apply {
                    text = emoji
                    textSize = 20f
                    setBackgroundColor(Color.TRANSPARENT)
                    stateListAnimator = null
                    layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
                    setOnClickListener {
                        feedback(it)
                        currentInputConnection?.commitText(emoji, 1)
                        if (!sensitive) ImePrefs.addRecentEmoji(this@TypeGeniusIME, emoji)
                        currentWord.clear()
                        updateSuggestions()
                    }
                }
                row.addView(button)
            }
            panel.addView(row)
        }
        scroll.addView(panel)
        return scroll
    }

    // Clipboard
    private fun openClipboardPanel() {
        replacePanel(buildClipboardPanel(), PanelKind.CLIPBOARD)
    }

    private fun buildClipboardPanel(): View {
        val scroll = ScrollView(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(6))
            setBackgroundColor(surfaceColor())
        }
        panel.addView(panelHeader("📋 Clipboard"))
        if (sensitive) {
            panel.addView(TextView(this).apply {
                text = "Clipboard history is off in password fields."
                setTextColor(subTextColor())
                setPadding(dp(10), dp(10), dp(10), dp(10))
            })
            scroll.addView(panel)
            return scroll
        }
        // Capture the current system clipboard (local only, never uploaded).
        val history = ImePrefs.clipboardHistory(this)
        if (cfg.clipboardEnabled) {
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
        if (!cfg.clipboardEnabled) {
            panel.addView(TextView(this).apply {
                text = "Clipboard history is disabled. Enable it in TypeGenius ⚙ Settings → Clipboard."
                setTextColor(subTextColor())
                setPadding(dp(10), dp(10), dp(10), dp(10))
            })
        } else if (history.isEmpty()) {
            panel.addView(TextView(this).apply {
                text = "Nothing copied yet on this device."
                setTextColor(subTextColor())
                setPadding(dp(10), dp(10), dp(10), dp(10))
            })
        } else {
            for (item in history.take(20)) {
                val button = Button(this).apply {
                    text = item
                    textSize = 14f
                    isAllCaps = false
                    maxLines = 2
                    setTextColor(textColor())
                    background = rounded(keyColor(), 8)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) }
                    setOnClickListener {
                        feedback(it)
                        currentInputConnection?.commitText(item, 1)
                        currentWord.clear()
                        updateSuggestions()
                    }
                }
                panel.addView(button)
            }
            val clear = Button(this).apply {
                text = "🗑 Clear clipboard history"
                setTextColor(Color.WHITE)
                background = rounded(accentColor(), 8)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { setMargins(dp(4), dp(8), dp(4), dp(4)) }
                setOnClickListener {
                    feedback(it)
                    ImePrefs.saveClipboardHistory(this@TypeGeniusIME, emptyList())
                    openClipboardPanel()
                }
            }
            panel.addView(clear)
        }
        scroll.addView(panel)
        return scroll
    }

    // More
    private fun openMorePanel() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(8))
            setBackgroundColor(surfaceColor())
        }
        panel.addView(panelHeader("⋯ More"))
        fun action(label: String, run: () -> Unit) {
            val button = Button(this).apply {
                text = label
                textSize = 15f
                isAllCaps = false
                setTextColor(textColor())
                background = rounded(keyColor(), 8)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }
                setOnClickListener {
                    feedback(it)
                    run()
                }
            }
            panel.addView(button)
        }
        action("🎤 Voice typing") { startVoice() }
        action("✨ AI Magic") { openAiPanel() }
        action("📋 Clipboard") { openClipboardPanel() }
        action("⚙ TypeGenius settings") { openMainApp() }
        replacePanel(panel, PanelKind.MORE)
    }

    // ------------------------------------------------------------- AI Magic

    private fun aiActions(): List<AiActionDef> {
        val base = "If the input is Roman Bengali or Roman Hindi (Latin " +
            "letters), rewrite it in the correct native script. "
        return listOf(
            AiActionDef("Fix Grammar", "typegenius_fix_grammar",
                "${base}Fix grammar, spelling and punctuation. Keep the original language and script."),
            AiActionDef("Improve Writing", "typegenius_improve",
                "Improve clarity, flow and word choice. Keep the original language and tone."),
            AiActionDef("Rewrite Text", "typegenius_rewrite",
                "Rewrite differently with the same meaning, language and script."),
            AiActionDef("Make Professional", "typegenius_professional",
                "Rewrite in a polished professional tone, same language and script."),
            AiActionDef("Make Friendly", "typegenius_friendly",
                "Rewrite warmly and friendly, same language and script."),
            AiActionDef("Make Shorter", "typegenius_shorter",
                "Make it noticeably shorter, keeping the key meaning."),
            AiActionDef("Make Longer", "typegenius_longer",
                "Expand with helpful detail, keeping the same meaning."),
            AiActionDef("Translate", "typegenius_translate",
                "Translate into ${languageLabel(languageCode)} (${targetLanguageName()}). " +
                    "Detect the source language yourself; Roman Bengali is Bengali, Roman Hindi is Hindi."),
            AiActionDef("Generate Reply", "typegenius_reply",
                "Write a suitable short reply in the same language and script as the input."),
            AiActionDef("Summarize", "typegenius_summarize",
                "Summarize in one or two short sentences, same language and script."),
        )
    }

    private fun targetLanguageName(): String = when (languageCode) {
        "bn" -> "বাংলা"
        "hi" -> "हिन्दी"
        else -> "English"
    }

    private fun sourceText(): Pair<String, Boolean> {
        val ic = currentInputConnection ?: return "" to false
        val selected = ic.getSelectedText(0)?.toString()
        if (!selected.isNullOrBlank()) return selected to true
        val before = ic.getTextBeforeCursor(1000, 0)?.toString() ?: return "" to false
        return before.substringAfterLast("\n").trim() to false
    }

    private fun openAiPanel() {
        val scroll = ScrollView(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(2), dp(6), dp(8))
            setBackgroundColor(surfaceColor())
        }
        panel.addView(panelHeader("✨ AI Magic"))
        val (source, hadSelection) = sourceText()
        panel.addView(TextView(this).apply {
            text = when {
                sensitive -> "AI is off in password fields."
                source.isBlank() -> "Type something in the app first — or select text — then tap an action. Nothing is sent until you tap."
                hadSelection -> "Selected text:\n$source"
                else -> "Current line:\n$source"
            }
            setTextColor(subTextColor())
            textSize = 13f
            setPadding(dp(8), dp(4), dp(8), dp(6))
        })
        for (rowActions in aiActions().chunked(2)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (def in rowActions) {
                val button = Button(this).apply {
                    text = def.label
                    textSize = 13f
                    isAllCaps = false
                    maxLines = 2
                    setTextColor(textColor())
                    background = rounded(keyColor(), 8)
                    isEnabled = !sensitive
                    layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                        setMargins(dp(3), dp(3), dp(3), dp(3))
                    }
                    setOnClickListener {
                        feedback(it)
                        runAi(def)
                    }
                }
                row.addView(button)
            }
            panel.addView(row)
        }
        aiStatusView = TextView(this).apply {
            textSize = 13f
            setTextColor(subTextColor())
            setPadding(dp(8), dp(6), dp(8), dp(2))
        }
        panel.addView(aiStatusView)
        aiResultView = TextView(this).apply {
            textSize = 15f
            setTextColor(textColor())
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(keyColor(), 10)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { setMargins(dp(3), dp(4), dp(3), dp(4)) }
        }
        panel.addView(aiResultView)

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun actionButton(label: String, primary: Boolean = false, run: () -> Unit): Button {
            val button = Button(this).apply {
                text = label
                textSize = 13f
                isAllCaps = false
                setTextColor(if (primary) Color.WHITE else textColor())
                background = rounded(if (primary) accentColor() else keyColor(), 8)
                isEnabled = false
                layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
                setOnClickListener {
                    feedback(it)
                    run()
                }
            }
            buttons.addView(button)
            return button
        }
        aiInsertButton = actionButton("Insert", primary = true) { insertAiResult() }
        aiCopyButton = actionButton("Copy") { copyAiResult() }
        aiRetryButton = actionButton("Retry") { lastAction?.let { runAi(it) } }
        aiUndoButton = actionButton("Undo") { undoAiInsert() }
        panel.addView(buttons)
        scroll.addView(panel)
        replacePanel(scroll, PanelKind.AI)
    }

    private fun setAiButtonsEnabled(enabled: Boolean) {
        aiInsertButton?.isEnabled = enabled
        aiCopyButton?.isEnabled = enabled
        aiRetryButton?.isEnabled = enabled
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
        aiStatusView?.text = "✨ ${actionDef.label}… (typing is not blocked)"
        aiResultView?.text = ""
        setAiButtonsEnabled(false)
        aiUndoButton?.isEnabled = false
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
                    aiStatusView?.text =
                        "Done — tap Insert to use it. Nothing was changed yet."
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
                    aiStatusView?.text = e.userMessage
                }
            } catch (_: Exception) {
                mainHandler.post {
                    aiStatusView?.text = "Unexpected error. Please retry."
                }
            }
        }.start()
    }

    private fun insertAiResult() {
        val result = aiResultView?.text?.toString()?.trim().orEmpty()
        if (result.isEmpty()) return
        val ic = currentInputConnection ?: return
        // commitText replaces the current selection when there is one,
        // otherwise inserts at the cursor. We only reach here after the
        // user explicitly tapped Insert — text is never replaced silently.
        ic.commitText(result, 1)
        lastInsertedText = result
        aiUndoButton?.isEnabled = true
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
        aiUndoButton?.isEnabled = false
        aiStatusView?.text = "Undone."
        currentWord.clear()
    }

    // ------------------------------------------------------------ voice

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
                    SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that — tap 🎤 and try again."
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
        Toast.makeText(this, "Listening… speak now", Toast.LENGTH_SHORT).show()
        recognizer.startListening(intent)
    }
}
