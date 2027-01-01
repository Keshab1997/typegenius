package com.keshabstudios.typegenius

import android.Manifest
import android.animation.ValueAnimator
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.max
import kotlin.math.min


/** Extracted from TypeGeniusIME.kt for easier maintenance. */

internal fun TypeGeniusIME.startVoice() {
    if (sensitive) {
        Toast.makeText(this, "Voice typing is off in password fields.", Toast.LENGTH_SHORT).show()
        return
    }
    // The toolbar mic toggles the voice panel, like Gboard.
    if (currentKind == PanelKind.VOICE) {
        showKeyboard()
        return
    }
    // Offline engine: the Kotlin side captures audio itself (no Google).
    if (cfg.voiceEngine == "offline") {
        startOfflineVoice()
        return
    }
    // Google's own voice typing is the closest match to Gboard; our panel is the fallback.
    if (switchToGoogleVoiceTyping()) return
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        startActivity(
            Intent().setClass(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_REQUEST_MIC, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return
    }
    // Convert any half-typed Roman word first so dictation never overwrites it.
    flushTransliteration()
    currentInputConnection?.finishComposingText()
    composingActive = false
    currentWord.clear()
    showPanel(voice.buildPanel(), PanelKind.VOICE)
    voice.start()
}

private val GOOGLE_VOICE_PACKAGES = listOf("com.google.android.tts", "com.google.android.googlequicksearchbox")

/** Hands over to the enabled Google voice keyboard, which returns here by itself when done. */
private fun TypeGeniusIME.switchToGoogleVoiceTyping(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    return try {
        val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        for (pkg in GOOGLE_VOICE_PACKAGES) {
            for (method in manager.enabledInputMethodList.filter { it.packageName == pkg }) {
                val subtype = manager.getEnabledInputMethodSubtypeList(method, true)
                    .firstOrNull { it.mode == "voice" }
                    // Auxiliary voice subtypes are not always listed as enabled.
                    ?: (0 until method.subtypeCount).map { method.getSubtypeAt(it) }
                        .firstOrNull { it.mode == "voice" }
                    ?: continue
                flushTransliteration()
                currentInputConnection?.finishComposingText()
                composingActive = false
                currentWord.clear()
                switchInputMethod(method.id, subtype)
                return true
            }
        }
        false
    } catch (_: Exception) {
        false
    }
}

/** Continuous dictation session plus its in-keyboard panel. Main thread only. */
internal class VoiceController(private val ime: TypeGeniusIME) {
    private class Engine(val create: () -> SpeechRecognizer)

    /** What the dictation panel is currently telling the user. */
    private enum class State { IDLE, LISTENING, PROCESSING, PAUSED, ERROR }

    private var engines: List<Engine> = emptyList()
    private var engineIndex = 0
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var generation = 0
    private var silentRounds = 0
    private var retries = 0
    private var partial = ""
    private var sawComposing = false
    private var state: State = State.IDLE
    private var lastErrorAction: (() -> Unit)? = null

    // ---- Panel views (all owned by the panel; cleared on teardown so nothing
    // ---- outlives the view tree and no View is leaked past onDestroy).
    private var stateChip: TextView? = null
    private var statusView: TextView? = null
    private var partialView: TextView? = null
    private var partialCard: View? = null
    private var micButton: View? = null
    private var micIcon: ImageView? = null
    private var haloView: View? = null
    private var waveform: VoiceWaveformView? = null
    private var retryButton: TextView? = null
    private var languageBadge: TextView? = null
    private var pulseAnimator: ValueAnimator? = null
    private var idleWaveAnimator: ValueAnimator? = null
    private val handler = Handler(Looper.getMainLooper())

    fun start() {
        engines = availableEngines()
        engineIndex = 0
        silentRounds = 0
        retries = 0
        if (engines.isEmpty()) {
            showError(
                text(
                    "Speech service not found. Install/enable the Google app.",
                    "Speech service নেই। Google app install/enable করুন।",
                    "Speech service नहीं मिली। Google app चालू करें।",
                ),
            ) { start() }
            return
        }
        listen()
    }

    /**
     * Ends the session, keeping whatever is already visible in the text field.
     *
     * Called by the IME whenever the panel goes away ([TypeGeniusIME.showPanel]
     * calls this for every non-VOICE panel, plus onFinishInputView/onWindowHidden/
     * onDestroy), so it is also the single teardown point for the panel's UI:
     * animators are cancelled, handler callbacks dropped and every view
     * reference cleared. Nothing of the panel outlives dismissal.
     */
    fun stop() {
        listening = false
        release()
        commitPartial()
        if (state != State.ERROR) setState(State.IDLE, null)
        renderMic()
        stopPulse()
        stopIdleWave()
        // Decide *after* the current message whether the panel is really gone.
        // The IME calls stop() from showPanel() before it swaps the container's
        // children, so at this instant our views may still be attached; a posted
        // check sees the final state. Mic-pause keeps the panel attached, so the
        // views (and the paused state they render) survive; a dismissed panel
        // has been detached from the window and is released here.
        handler.post { releaseViewsIfDetached() }
    }

    /** Drops all panel view references once the panel is off screen. */
    private fun releaseViewsIfDetached() {
        val mic = micButton
        if (mic != null && mic.isAttachedToWindow) return
        val chip = stateChip
        if (chip != null && chip.isAttachedToWindow) return
        detachViews()
    }

    /**
     * Releases every view reference and stops all animators. Called from
     * [buildPanel] (before a rebuild) and from [stop] once the panel is gone, so
     * a dismissed panel never keeps an animator, a handler callback or a view
     * alive.
     */
    private fun detachViews() {
        stopPulse()
        stopIdleWave()
        stateChip = null
        statusView = null
        partialView = null
        partialCard = null
        micButton = null
        micIcon = null
        haloView = null
        waveform = null
        retryButton = null
        languageBadge = null
    }

    fun onSelectionChanged(selStart: Int, selEnd: Int, composingStart: Int, composingEnd: Int) {
        if (!listening || partial.isEmpty()) return
        if (composingStart >= 0) sawComposing = true
        val movedAway = composingStart >= 0 && (selStart != composingEnd || selEnd != composingEnd)
        // The app cleared the field (e.g. message sent): never re-insert that text.
        val dropped = composingStart < 0 && sawComposing
        if (movedAway || dropped) {
            release()
            commitPartial()
            listen()
        }
    }

    /** A panel key was tapped: freeze the current words, apply the key, keep listening. */
    private fun manualEdit(edit: () -> Unit) {
        val resume = listening
        release()
        commitPartial()
        edit()
        silentRounds = 0
        if (resume) listen()
    }

    private fun commitPartial() {
        if (partial.isNotEmpty()) ime.currentInputConnection?.finishComposingText()
        partial = ""
        sawComposing = false
        ime.composingActive = false
        renderPartial()
    }

    private fun release() {
        generation++
        handler.removeCallbacksAndMessages(null)
        recognizer?.let {
            try {
                it.cancel()
                it.destroy()
            } catch (_: Exception) {
            }
        }
        recognizer = null
        haloView?.alpha = 0f
        waveform?.resetLevels()
    }

    /** Google's service first (best Bengali/Hindi), then the system default, then on-device. */
    private fun availableEngines(): List<Engine> {
        val result = mutableListOf<Engine>()
        val services = ime.packageManager
            .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .mapNotNull { it.serviceInfo }
        for (pkg in listOf("com.google.android.googlequicksearchbox", "com.google.android.tts")) {
            val info = services.firstOrNull { it.packageName == pkg } ?: continue
            val component = ComponentName(info.packageName, info.name)
            result.add(Engine { SpeechRecognizer.createSpeechRecognizer(ime, component) })
        }
        if (SpeechRecognizer.isRecognitionAvailable(ime)) {
            result.add(Engine { SpeechRecognizer.createSpeechRecognizer(ime) })
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(ime)
        ) {
            result.add(Engine { SpeechRecognizer.createOnDeviceSpeechRecognizer(ime) })
        }
        return result
    }

    private fun listen(delayMs: Long = 0L) {
        release()
        listening = true
        renderMic()
        setState(State.PROCESSING, text("Starting…", "শুরু হচ্ছে…", "शुरू हो रहा है…"))
        val session = generation
        handler.postDelayed({
            if (session != generation) return@postDelayed
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                val locale = VoiceDictation.localeFor(ime.languageCode)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ime.packageName)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
                }
            }
            try {
                val created = engines[engineIndex].create()
                recognizer = created
                created.setRecognitionListener(listener(session))
                created.startListening(intent)
                // Some services never call back; move on instead of hanging.
                handler.postDelayed({ handleError(session, SpeechRecognizer.ERROR_CLIENT) }, 6000L)
            } catch (_: Exception) {
                handleError(session, SpeechRecognizer.ERROR_CLIENT)
            }
        }, delayMs)
    }

    private fun handleError(session: Int, error: Int) {
        if (session != generation) return
        commitPartial()
        val next = VoiceDictation.onError(error, engineIndex < engines.lastIndex, silentRounds, retries)
        when (next) {
            VoiceDictation.Action.LISTEN_AGAIN -> {
                silentRounds++
                listen(80L)
            }
            VoiceDictation.Action.RETRY -> {
                retries++
                listen(300L)
            }
            VoiceDictation.Action.NEXT_ENGINE -> {
                engineIndex++
                retries = 0
                listen(150L)
            }
            VoiceDictation.Action.PAUSE -> {
                stop()
                setState(
                    State.PAUSED,
                    text("Tap the mic to speak", "বলতে mic-এ চাপুন", "बोलने के लिए mic दबाएँ"),
                )
            }
            VoiceDictation.Action.FAIL -> {
                stop()
                showError(errorMessage(error)) { start() }
            }
        }
    }

    private fun listener(session: Int) = object : RecognitionListener {
        private fun alive() = session == generation

        override fun onReadyForSpeech(params: Bundle?) {
            if (!alive()) return
            handler.removeCallbacksAndMessages(null)
            setState(
                State.LISTENING,
                text("Listening…", "শুনছি… বলুন", "सुन रहा हूँ… बोलिए"),
            )
        }

        override fun onBeginningOfSpeech() {
            if (!alive()) return
            handler.removeCallbacksAndMessages(null)
            silentRounds = 0
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (!alive()) return
            val level = (rmsdB / 10f).coerceIn(0f, 1f)
            haloView?.apply {
                alpha = 0.12f + level * 0.25f
                scaleX = 1f + level * 0.35f
                scaleY = scaleX
            }
            waveform?.pushLevel(level)
        }

        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            if (!alive()) return
            setState(
                State.PROCESSING,
                text("Processing…", "বুঝছি…", "समझ रहा हूँ…"),
            )
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onError(error: Int) = handleError(session, error)

        override fun onPartialResults(partialResults: Bundle?) {
            if (!alive()) return
            val spoken = first(partialResults) ?: return
            val ic = ime.currentInputConnection ?: return
            val shown = VoiceDictation.join(textBefore(), spoken, ime.languageCode)
            if (shown.isEmpty()) return
            partial = shown
            ime.composingActive = true
            ic.setComposingText(shown, 1)
            renderPartial()
        }

        override fun onResults(results: Bundle?) {
            if (!alive()) return
            val spoken = first(results)
            val ic = ime.currentInputConnection
            if (spoken != null && ic != null) {
                // commitText replaces the composing partial, so nothing is duplicated.
                ic.commitText(VoiceDictation.join(textBefore(), spoken, ime.languageCode), 1)
                partial = ""
                sawComposing = false
                ime.composingActive = false
                silentRounds = 0
                retries = 0
                renderPartial()
            } else {
                commitPartial()
                silentRounds++
            }
            if (silentRounds > VoiceDictation.MAX_SILENT_ROUNDS) stop() else listen(80L)
        }
    }

    private fun first(bundle: Bundle?): String? = bundle
        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        ?.firstOrNull()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    /** Text before the cursor, excluding the composing partial that is about to be replaced. */
    private fun textBefore(): String {
        val before = ime.currentInputConnection
            ?.getTextBeforeCursor(partial.length + 16, 0)?.toString().orEmpty()
        return before.removeSuffix(partial)
    }

    private fun errorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_NETWORK,
        -> text("No internet connection.", "Internet connection নেই।", "Internet connection नहीं है।")
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            text("Allow microphone for the Google app too.",
                "Google app-এর microphone permission চালু করুন।",
                "Google app की microphone permission चालू करें।")
        12, 13 -> text("This language is not available. Add it in Google voice settings.",
            "Google voice settings-এ বাংলা ভাষা যোগ করুন।",
            "Google voice settings में हिन्दी जोड़ें।")
        else -> text("Voice typing failed ($error). Tap the mic to retry.",
            "Voice কাজ করেনি ($error)। আবার mic চাপুন।",
            "Voice विफल ($error)। दोबारा mic दबाएँ।")
    }

    private fun text(en: String, bn: String, hi: String): String = when (ime.languageCode) {
        "bn" -> bn
        "hi" -> hi
        else -> en
    }

    // ------------------------------------------------------------- rendering

    /** Single place that drives the state chip, caption, waveform and retry CTA. */
    private fun setState(next: State, caption: String?) {
        state = next
        if (!ime.isUiReady()) return
        val palette = ime.palette
        if (caption != null) status(caption)
        // Error captions get the readable danger token so the problem reads as
        // a problem (and stays WCAG AA in light mode, where the raw token is not).
        statusView?.setTextColor(
            if (next == State.ERROR) KeyboardTheme.dangerColor(palette) else palette.secondaryText,
        )
        val chip = stateChip
        if (chip != null) {
            val accent = when (next) {
                State.LISTENING -> KeyboardTheme.successColor(palette)
                State.PROCESSING -> palette.aiAccentText
                State.ERROR -> KeyboardTheme.dangerColor(palette)
                else -> palette.secondaryText
            }
            val chipLabel = when (next) {
                State.LISTENING -> text("Listening", "শুনছি", "सुन रहा हूँ")
                State.PROCESSING -> text("Processing", "বুঝছি", "समझ रहा हूँ")
                State.PAUSED -> text("Paused", "থেমে আছে", "रुका है")
                State.ERROR -> text("Error", "সমস্যা", "त्रुटि")
                State.IDLE -> text("Ready", "প্রস্তুত", "तैयार")
            }
            chip.text = chipLabel
            chip.setTextColor(accent)
            chip.background = KeyboardTheme.roundedRect(
                KeyboardTheme.withAlpha(accent, if (palette.isDark) 0x2B else 0x1F),
                ime.dp(11f).toFloat(),
            )
        }
        val retry = retryButton
        if (retry != null) {
            retry.visibility = if (next == State.ERROR) View.VISIBLE else View.GONE
            lastErrorAction = if (next == State.ERROR) lastErrorAction else null
        }
        when (next) {
            State.LISTENING -> {
                startPulse()
                startIdleWave()
            }
            State.PROCESSING -> {
                stopPulse()
                startIdleWave()
            }
            else -> {
                stopPulse()
                stopIdleWave()
                haloView?.alpha = 0f
                waveform?.resetLevels()
            }
        }
        renderMic()
    }

    /** Error state with an actionable retry that re-runs the whole start path. */
    private fun showError(message: String, retry: () -> Unit) {
        lastErrorAction = retry
        setState(State.ERROR, message)
    }

    private fun status(message: String) {
        statusView?.text = message
    }

    /** Live transcript preview so the user can read what is being heard. */
    private fun renderPartial() {
        val card = partialCard ?: return
        val view = partialView ?: return
        val spoken = partial
        if (spoken.isEmpty()) {
            card.visibility = View.GONE
            view.text = ""
            return
        }
        view.text = spoken.trim()
        card.visibility = View.VISIBLE
    }

    private fun renderMic() {
        if (!ime.isUiReady()) return
        val active = listening
        micButton?.alpha = if (active) 1f else 0.62f
        val palette = ime.palette
        val btn = micButton
        if (btn != null) {
            btn.background = KeyboardTheme.roundedRect(
                if (active) palette.aiAccent else palette.chipBg,
                ime.dp(32f).toFloat(),
                if (active) 0 else palette.dividerColor,
                if (active) 0 else max(1, ime.dp(1f)),
            )
        }
        micIcon?.setImageDrawable(
            KeyboardIcons.mic(if (active) palette.enterIconColor else palette.mainText),
        )
        if (!active) haloView?.alpha = 0f
    }

    /** Slow breathing pulse behind the mic while listening (zero allocation per frame). */
    private fun startPulse() {
        val halo = haloView ?: return
        if (pulseAnimator?.isRunning == true) return
        stopPulse()
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = PULSE_DURATION_MS
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener { a ->
                val t = a.animatedValue as Float
                val scale = 1f + t * 0.30f
                halo.scaleX = scale
                halo.scaleY = scale
                // Fade out as it expands: a soft ring that never obscures the mic.
                halo.alpha = (1f - t) * 0.34f
            }
        }
        pulseAnimator = animator
        animator.start()
    }

    private fun stopPulse() {
        pulseAnimator?.let {
            it.cancel()
            it.removeAllUpdateListeners()
        }
        pulseAnimator = null
        haloView?.apply {
            animate().cancel()
            scaleX = 1f
            scaleY = 1f
            alpha = 0f
        }
    }

    /**
     * While listening but silent, gently ripple the waveform bars so the panel
     * visibly lives (Gboard-style). Real RMS data takes over the moment speech
     * starts, because [VoiceWaveformView.pushLevel] raises the levels.
     */
    private fun startIdleWave() {
        val wave = waveform ?: return
        if (idleWaveAnimator?.isRunning == true) return
        stopIdleWave()
        val animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
            duration = IDLE_WAVE_DURATION_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { a -> wave.setIdlePhase(a.animatedValue as Float) }
        }
        idleWaveAnimator = animator
        animator.start()
    }

    private fun stopIdleWave() {
        idleWaveAnimator?.let {
            it.cancel()
            it.removeAllUpdateListeners()
        }
        idleWaveAnimator = null
        waveform?.clearIdlePhase()
    }

    fun buildPanel(): View {
        // A previous panel may still be referenced; drop it before building new
        // views so animators/listeners from the old tree are released.
        detachViews()
        val palette = ime.palette
        val accent = palette.aiAccent
        val root = LinearLayout(ime).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.keyboardBg)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        val languageChip = languageBadge()
        languageBadge = languageChip
        root.addView(ime.panelHeader("Voice typing", trailing = languageChip))

        // State chip + live caption.
        val chip = TextView(ime).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(ime.dp(10f), ime.dp(4f), ime.dp(10f), ime.dp(4f))
            text = text("Ready", "প্রস্তুত", "तैयार")
            setTextColor(palette.secondaryText)
            background = KeyboardTheme.roundedRect(
                KeyboardTheme.withAlpha(palette.secondaryText, if (palette.isDark) 0x2B else 0x1F),
                ime.dp(11f).toFloat(),
            )
        }
        stateChip = chip
        val chipRow = LinearLayout(ime).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(ime.dp(16f), ime.dp(2f), ime.dp(16f), 0)
        }
        chipRow.addView(
            chip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        root.addView(
            chipRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        val status = TextView(ime).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.secondaryText)
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(ime.dp(16f), ime.dp(2f), ime.dp(16f), ime.dp(2f))
            text = text("Tap the mic to speak", "বলতে mic-এ চাপুন", "बोलने के लिए mic दबाएँ")
        }
        statusView = status
        root.addView(
            status,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        // Live transcript card: readable, wraps, and hidden until there is text.
        val transcript = TextView(ime).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(palette.mainText)
            gravity = Gravity.CENTER
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.START
            setPadding(ime.dp(12f), ime.dp(8f), ime.dp(12f), ime.dp(8f))
            text = ""
        }
        partialView = transcript
        val card = LinearLayout(ime).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            background = KeyboardTheme.roundedRect(
                palette.cardBg,
                ime.dp(12f).toFloat(),
                palette.dividerColor,
                max(1, ime.dp(1f)),
            )
            setPadding(ime.dp(4f), 0, ime.dp(4f), 0)
            addView(
                transcript,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        partialCard = card
        root.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = ime.dp(16f)
                marginEnd = ime.dp(16f)
                topMargin = ime.dp(2f)
            },
        )

        // Mic cluster: pulse halo + mic + live waveform beneath.
        val center = FrameLayout(ime)
        val halo = View(ime).apply {
            background = KeyboardTheme.roundedRect(accent, ime.dp(40f).toFloat())
            alpha = 0f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        haloView = halo
        center.addView(halo, FrameLayout.LayoutParams(ime.dp(68f), ime.dp(68f), Gravity.CENTER))

        val mic = FrameLayout(ime).apply {
            contentDescription = "Start or pause voice typing"
            isClickable = true
            isFocusable = false
            isHapticFeedbackEnabled = false
            setOnClickListener {
                ime.feedback(it)
                if (listening) {
                    stop()
                    setState(
                        State.PAUSED,
                        text("Tap the mic to speak", "বলতে mic-এ চাপুন", "बोलने के लिए mic दबाएँ"),
                    )
                } else {
                    start()
                }
            }
        }
        val micGlyph = ImageView(ime).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setImageDrawable(KeyboardIcons.mic(palette.enterIconColor))
        }
        micIcon = micGlyph
        mic.addView(micGlyph, FrameLayout.LayoutParams(ime.dp(30f), ime.dp(30f), Gravity.CENTER))
        micButton = mic
        center.addView(mic, FrameLayout.LayoutParams(ime.dp(64f), ime.dp(64f), Gravity.CENTER))

        val wave = VoiceWaveformView(ime, palette.aiAccentText).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        waveform = wave
        val centerColumn = LinearLayout(ime).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        centerColumn.addView(
            center,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ime.dp(72f),
            ),
        )
        centerColumn.addView(
            wave,
            LinearLayout.LayoutParams(ime.dp(140f), ime.dp(22f)).apply {
                topMargin = ime.dp(4f)
            },
        )
        // Actionable retry, only visible in the error state.
        val retry = TextView(ime).apply {
            text = text("Try again", "আবার চেষ্টা করুন", "फिर कोशिश करें")
            contentDescription = "Retry voice typing"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.enterIconColor)
            gravity = Gravity.CENTER
            includeFontPadding = false
            visibility = View.GONE
            background = KeyboardTheme.statefulRounded(
                palette.aiAccent,
                palette.enterKeyPressedBg,
                ime.dp(12f).toFloat(),
            )
            setPadding(ime.dp(16f), ime.dp(11f), ime.dp(16f), ime.dp(11f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = ime.dp(6f) }
            setOnClickListener {
                ime.feedback(it)
                val action = lastErrorAction
                lastErrorAction = null
                if (action != null) action() else start()
            }
        }
        retryButton = retry
        centerColumn.addView(retry)
        root.addView(centerColumn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val keys = LinearLayout(ime).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ime.dp(4f), ime.dp(2f), ime.dp(4f), ime.dp(6f))
        }
        fun key(label: String, desc: String, weight: Float, onClick: () -> Unit) {
            keys.addView(
                chip(label, desc, onClick),
                LinearLayout.LayoutParams(0, ime.dp(46f), weight).apply {
                    marginStart = ime.dp(3f)
                    marginEnd = ime.dp(3f)
                },
            )
        }
        val stopMark = if (ime.languageCode == "en") "." else "।"
        key("ABC", "Back to keyboard", 1.2f) { ime.showKeyboard() }
        key(",", "Comma", 1f) { manualEdit { ime.currentInputConnection?.commitText(",", 1) } }
        key("␣", "Space", 3f) { manualEdit { ime.currentInputConnection?.commitText(" ", 1) } }
        key(stopMark, "Full stop", 1f) { manualEdit { ime.currentInputConnection?.commitText(stopMark, 1) } }
        key("⌫", "Delete", 1.2f) { manualEdit { ime.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) } }
        key("⏎", "Enter", 1.2f) { manualEdit { ime.commitEnter() } }
        root.addView(keys)
        renderMic()
        renderPartial()
        return root
    }

    /** Language badge in the header: shows the dictation locale and cycles language. */
    private fun languageBadge(): TextView {
        val palette = ime.palette
        val shortLabel = when (ime.languageCode) {
            "bn" -> "বাং"
            "hi" -> "हिं"
            else -> "EN"
        }
        return TextView(ime).apply {
            text = shortLabel
            contentDescription = "Change voice language (${VoiceDictation.localeFor(ime.languageCode)})"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.aiAccentText)
            includeFontPadding = false
            // >=44dp touch target with a compact drawn pill.
            minWidth = ime.dp(52f)
            minHeight = ime.dp(44f)
            setPadding(ime.dp(12f), ime.dp(6f), ime.dp(12f), ime.dp(6f))
            background = KeyboardTheme.statefulRounded(
                palette.aiTintBg,
                palette.aiTintPressedBg,
                ime.dp(12f).toFloat(),
            )
            setOnClickListener {
                ime.feedback(it)
                stop()
                ime.cycleLanguage()
                ime.showPanel(buildPanel(), PanelKind.VOICE, animate = false)
                start()
            }
        }
    }

    private fun chip(label: String, desc: String, onClick: () -> Unit): TextView = TextView(ime).apply {
        text = label
        contentDescription = desc
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(ime.palette.mainText)
        includeFontPadding = false
        background = KeyboardTheme.statefulRounded(
            ime.palette.chipBg,
            ime.palette.chipPressedBg,
            ime.dp(11f).toFloat(),
        )
        setPadding(ime.dp(10f), ime.dp(4f), ime.dp(10f), ime.dp(4f))
        isHapticFeedbackEnabled = false
        setOnClickListener {
            ime.feedback(it)
            onClick()
        }
    }

    private companion object {
        const val PULSE_DURATION_MS = 1100L
        const val IDLE_WAVE_DURATION_MS = 1600L
    }
}

/**
 * Lightweight voice level meter drawn directly on a [Canvas].
 *
 * [pushLevel] is driven by `RecognitionListener.onRmsChanged` and only writes
 * into a fixed `FloatArray` — no allocation, no layout, no invalidation storm
 * (repaints are coalesced through a single `postInvalidateOnAnimation`). When
 * no RMS data arrives, [setIdlePhase] draws a gentle travelling ripple instead,
 * so "listening" always reads as alive.
 */
internal class VoiceWaveformView(
    context: Context,
    private val barColor: Int,
) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = barColor
    }
    private val levels = FloatArray(BAR_COUNT)
    private var idlePhase = Float.NaN
    private var hasSignal = false

    /** Called from the recognizer callback. Cheap: array write + one invalidate. */
    fun pushLevel(level: Float) {
        val v = level.coerceIn(0f, 1f)
        // Shift left: newest sample enters from the right.
        System.arraycopy(levels, 1, levels, 0, BAR_COUNT - 1)
        levels[BAR_COUNT - 1] = v
        hasSignal = true
        idlePhase = Float.NaN
        postInvalidateOnAnimation()
    }

    /** Idle ripple phase in radians; used while listening with no speech yet. */
    fun setIdlePhase(phase: Float) {
        if (hasSignal) return
        idlePhase = phase
        postInvalidateOnAnimation()
    }

    fun clearIdlePhase() {
        idlePhase = Float.NaN
        postInvalidateOnAnimation()
    }

    fun resetLevels() {
        levels.fill(0f)
        hasSignal = false
        idlePhase = Float.NaN
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val gap = w * 0.012f
        val barW = (w - gap * (BAR_COUNT - 1)) / BAR_COUNT
        if (barW <= 0f) return
        val midY = h / 2f
        val minBarH = h * 0.14f
        var x = 0f
        var i = 0
        while (i < BAR_COUNT) {
            val amplitude = if (!idlePhase.isNaN()) {
                // Gentle sine ripple, strongest in the middle.
                val center = 1f - (kotlin.math.abs(i - (BAR_COUNT - 1) / 2f) / ((BAR_COUNT - 1) / 2f))
                val wave = (kotlin.math.sin((idlePhase + i * 0.55f).toDouble()).toFloat() + 1f) / 2f
                0.10f + 0.30f * wave * (0.45f + 0.55f * center)
            } else {
                // Fall back to a low resting bar when there is no signal yet.
                max(levels[i], 0.10f)
            }
            val barH = max(minBarH, amplitude * h)
            val top = midY - barH / 2f
            val prevAlpha = paint.alpha
            // Older samples fade slightly, so the meter has direction.
            val age = 0.45f + 0.55f * (i.toFloat() / (BAR_COUNT - 1))
            paint.alpha = (255f * (0.55f + 0.45f * amplitude) * age).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(x, top, x + barW, top + barH, barW / 2f, barW / 2f, paint)
            paint.alpha = prevAlpha
            x += barW + gap
            i++
        }
    }

    private companion object {
        const val BAR_COUNT = 15
    }
}

