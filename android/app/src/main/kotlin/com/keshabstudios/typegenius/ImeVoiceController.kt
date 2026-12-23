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

internal fun TypeGeniusIME.startVoice() {
    val ime = this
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
            Toast.makeText(ime, "🎤 Listening… speak now", Toast.LENGTH_SHORT).show()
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
            Toast.makeText(ime, message, Toast.LENGTH_LONG).show()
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

