package com.keshabstudios.typegenius

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast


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

    private var engines: List<Engine> = emptyList()
    private var engineIndex = 0
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var generation = 0
    private var silentRounds = 0
    private var retries = 0
    private var partial = ""
    private var sawComposing = false
    private var statusView: TextView? = null
    private var micButton: View? = null
    private var haloView: View? = null
    private val handler = Handler(Looper.getMainLooper())

    fun start() {
        engines = availableEngines()
        engineIndex = 0
        silentRounds = 0
        retries = 0
        if (engines.isEmpty()) {
            status(text("Speech service not found. Install/enable the Google app.",
                "Speech service নেই। Google app install/enable করুন।",
                "Speech service नहीं मिली। Google app चालू करें।"))
            return
        }
        listen()
    }

    /** Ends the session, keeping whatever is already visible in the text field. */
    fun stop() {
        listening = false
        release()
        commitPartial()
        renderMic()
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
                status(text("Tap the mic to speak", "বলতে mic-এ চাপুন", "बोलने के लिए mic दबाएँ"))
            }
            VoiceDictation.Action.FAIL -> {
                stop()
                status(errorMessage(error))
            }
        }
    }

    private fun listener(session: Int) = object : RecognitionListener {
        private fun alive() = session == generation

        override fun onReadyForSpeech(params: Bundle?) {
            if (!alive()) return
            handler.removeCallbacksAndMessages(null)
            status(text("Listening…", "শুনছি… বলুন", "सुन रहा हूँ… बोलिए"))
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
        }

        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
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

    private fun status(message: String) {
        statusView?.text = message
    }

    private fun renderMic() {
        micButton?.alpha = if (listening) 1f else 0.55f
        if (!listening) haloView?.alpha = 0f
    }

    fun buildPanel(): View {
        val palette = ime.palette
        val root = LinearLayout(ime).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.keyboardBg)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        val languageChip = chip(VoiceDictation.localeFor(ime.languageCode), "Change voice language") {
            stop()
            ime.cycleLanguage()
            ime.showPanel(buildPanel(), PanelKind.VOICE, animate = false)
            start()
        }
        root.addView(ime.panelHeader("Voice typing", trailing = languageChip))

        val status = TextView(ime).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.secondaryText)
            gravity = Gravity.CENTER
            maxLines = 2
            setPadding(ime.dp(16f), 0, ime.dp(16f), 0)
        }
        statusView = status
        root.addView(status, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ime.dp(38f)))

        val center = FrameLayout(ime)
        val halo = View(ime).apply {
            background = KeyboardTheme.roundedRect(palette.aiAccent, ime.dp(40f).toFloat())
            alpha = 0f
        }
        haloView = halo
        center.addView(halo, FrameLayout.LayoutParams(ime.dp(68f), ime.dp(68f), Gravity.CENTER))
        val mic = FrameLayout(ime).apply {
            contentDescription = "Start or pause voice typing"
            background = KeyboardTheme.roundedRect(palette.aiAccent, ime.dp(32f).toFloat())
            isClickable = true
            setOnClickListener {
                ime.feedback(it)
                if (listening) {
                    stop()
                    status(text("Tap the mic to speak", "বলতে mic-এ চাপুন", "बोलने के लिए mic दबाएँ"))
                } else {
                    start()
                }
            }
            addView(
                ImageView(ime).apply { setImageDrawable(KeyboardIcons.mic(palette.enterIconColor)) },
                FrameLayout.LayoutParams(ime.dp(30f), ime.dp(30f), Gravity.CENTER),
            )
        }
        micButton = mic
        center.addView(mic, FrameLayout.LayoutParams(ime.dp(64f), ime.dp(64f), Gravity.CENTER))
        root.addView(center, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val keys = LinearLayout(ime).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(ime.dp(4f), ime.dp(2f), ime.dp(4f), ime.dp(6f))
        }
        fun key(label: String, desc: String, weight: Float, onClick: () -> Unit) {
            keys.addView(
                chip(label, desc, onClick),
                LinearLayout.LayoutParams(0, ime.dp(42f), weight).apply {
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
        return root
    }

    private fun chip(label: String, desc: String, onClick: () -> Unit): TextView = TextView(ime).apply {
        text = label
        contentDescription = desc
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(ime.palette.mainText)
        background = KeyboardTheme.roundedRect(ime.palette.chipBg, ime.dp(10f).toFloat())
        setPadding(ime.dp(10f), ime.dp(4f), ime.dp(10f), ime.dp(4f))
        setOnClickListener {
            ime.feedback(it)
            onClick()
        }
    }
}
