package com.keshabstudios.typegenius

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.keshabstudios.tinyasrkit.TinyasrJni
import org.json.JSONArray

/** Entry point: called from startVoice() when the offline engine is selected. */
internal fun TypeGeniusIME.startOfflineVoice() {
    if (sensitive) {
        Toast.makeText(this, "Voice typing is off in password fields.", Toast.LENGTH_SHORT).show()
        return
    }
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        startActivity(
            Intent().setClass(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_REQUEST_MIC, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return
    }
    flushTransliteration()
    currentInputConnection?.finishComposingText()
    composingActive = false
    currentWord.clear()
    showPanel(offlineVoice.buildPanel(), PanelKind.VOICE)
    offlineVoice.start()
}

/**
 * On-device dictation with tinyasr (no network, no Google). Audio is captured
 * with AudioRecord (16 kHz mono PCM), streamed to a tinyasr session, and the
 * returned words are shown as composing text; finishing commits them.
 * Main thread only, like VoiceController.
 */
internal class OfflineVoiceController(private val ime: TypeGeniusIME) {

    private enum class State { IDLE, LISTENING, PAUSED, PROCESSING, ERROR }

    private var recorder: AudioRecord? = null
    private var worker: Thread? = null

    /** Set on the recording thread; read from the UI thread. */
    @Volatile
    private var recording = false

    private var models = 0L
    private var session = 0L
    private val finalText = StringBuilder()
    private var partial = ""
    private var state = State.IDLE

    // ---- Panel views (owned by the panel; cleared on teardown).
    private var stateChip: TextView? = null
    private var partialView: TextView? = null
    private var micButton: View? = null
    private var micIcon: ImageView? = null
    private var waveform: VoiceWaveformView? = null
    private val handler = Handler(Looper.getMainLooper())

    // ------------------------------------------------------------ lifecycle

    fun start() {
        releaseNative()
        finalText.setLength(0)
        partial = ""
        val lang = ime.languageCode
        val resolved = OfflineModels.resolve(ime, lang)
        if (resolved == null) {
            showModelMissing()
            return
        }
        models = TinyasrJni.nativeLoad(resolved.speechModel.absolutePath, resolved.vad.absolutePath)
        if (models == 0L) {
            showError(
                text("The offline voice model could not load.", "অফলাইন ভয়েস মডেল লোড হয়নি।", "ऑफ़लाइन वॉइस मॉडल नहीं खुला।") +
                    "\n" + TinyasrJni.lastError(),
            ) { start() }
            return
        }
        TinyasrJni.nativeSetThreads(models, 2)
        session = TinyasrJni.nativeSessionNew(models, lang, /* beam = */ 0, /* lowCpu = */ false)
        if (session == 0L) {
            val reason = TinyasrJni.lastError()
            releaseNative()
            showError(
                text("The offline voice session could not start.", "অফলাইন সেশন শুরু হয়নি।", "ऑफ़लाइन सेशन नहीं शुरू हुआ।") +
                    if (reason.isNotEmpty()) "\n$reason" else "",
            ) { start() }
            return
        }
        startRecording()
        setState(State.LISTENING, null)
    }

    /** Ends the session, keeps whatever text was recognized, tears down. */
    fun stop() {
        recording = false
        worker?.join(400)
        worker = null
        try {
            recorder?.stop()
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        finishSession(commit = true)
        releaseNative()
        if (state != State.ERROR) setState(State.IDLE, null)
        handler.removeCallbacksAndMessages(null)
        handler.post { releaseViewsIfDetached() }
    }

    /** User tapped Done: finish the session and return to the keyboard. */
    fun finish() {
        stop()
        ime.showKeyboard()
    }

    private fun finishSession(commit: Boolean) {
        val s = session
        if (s != 0L) {
            val json = TinyasrJni.nativeSessionFinish(s)
            if (json != null) handleEvents(json)
            TinyasrJni.nativeSessionFree(s)
            session = 0L
        }
        if (commit) {
            ime.currentInputConnection?.finishComposingText()
        }
        finalText.setLength(0)
        partial = ""
    }

    private fun releaseNative() {
        if (session != 0L) {
            try {
                TinyasrJni.nativeSessionFree(session)
            } catch (_: Exception) {
            }
            session = 0L
        }
        if (models != 0L) {
            try {
                TinyasrJni.nativeFree(models)
            } catch (_: Exception) {
            }
            models = 0L
        }
    }

    private fun startRecording() {
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) {
            showError(text("Microphone is not available.", "মাইক্রোফোন পাওয়া যায়নি।", "माइक्रोफ़ोन उपलब्ध नहीं है।")) { start() }
            return
        }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, CHUNK_SHORTS * 2 * 2),
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            showError(text("Microphone is not available.", "মাইক্রোফোন পাওয়া যায়নি।", "माइक्रोफ़ोन उपलब्ध नहीं है।")) { start() }
            return
        }
        this.recorder = recorder
        recording = true
        recorder.startRecording()
        worker = Thread { readLoop(recorder) }.apply {
            isDaemon = true
            name = "tinyasr-audio"
            start()
        }
    }

    private fun readLoop(recorder: AudioRecord) {
        val shorts = ShortArray(CHUNK_SHORTS)
        while (recording) {
            val read = try {
                recorder.read(shorts, 0, shorts.size)
            } catch (_: Exception) {
                break
            }
            if (read <= 0) continue
            var energy = 0.0
            val floats = FloatArray(read)
            for (i in 0 until read) {
                val v = shorts[i] / 32768.0f
                floats[i] = v
                energy += (v * v).toDouble()
            }
            val level = kotlin.math.sqrt(energy / read).toFloat() * 4f
            ime.mainHandler.post { waveform?.pushLevel(level.coerceIn(0f, 1f)) }
            val json = try {
                TinyasrJni.nativeSessionPush(session, floats)
            } catch (_: Exception) {
                null
            }
            if (json != null) {
                ime.mainHandler.post { handleEvents(json) }
            }
        }
    }

    // ------------------------------------------------------------- events

    private fun handleEvents(json: String) {
        val events = try {
            JSONArray(json)
        } catch (_: Exception) {
            return
        }
        var changed = false
        for (i in 0 until events.length()) {
            val event = events.optJSONObject(i) ?: continue
            when (event.optString("type")) {
                "commit" -> {
                    appendWithSpace(renderWords(event.optJSONArray("words")))
                    changed = true
                }
                "partial" -> {
                    val open = renderWords(event.optJSONArray("open"))
                    val tail = renderWords(event.optJSONArray("tail"))
                    partial = listOf(open, tail).filter { it.isNotEmpty() }.joinToString(" ").trim()
                    changed = true
                }
                "replace" -> {
                    finalText.setLength(0)
                    finalText.append(renderWords(event.optJSONArray("words")))
                    changed = true
                }
                "eou" -> Unit // end-of-turn hint; the user decides when to stop
            }
        }
        if (changed) render()
    }

    private fun renderWords(words: JSONArray?): String {
        if (words == null) return ""
        val sb = StringBuilder()
        for (i in 0 until words.length()) {
            val word = words.optJSONObject(i) ?: continue
            val value = word.optString("text")
            val join = word.optBoolean("join", false)
            if (sb.isNotEmpty() && !join) sb.append(' ')
            sb.append(value)
        }
        return sb.toString()
    }

    private fun appendWithSpace(chunk: String) {
        if (chunk.isEmpty()) return
        if (finalText.isNotEmpty() && !finalText.endsWith(' ')) finalText.append(' ')
        finalText.append(chunk)
    }

    private fun displayedText(): String =
        listOf(finalText.toString().trim(), partial).filter { it.isNotEmpty() }.joinToString(" ")

    private fun render() {
        val text = displayedText()
        ime.currentInputConnection?.setComposingText(text, 1)
        partialView?.text = text.ifEmpty {
            text("Listening…", "শুনছি…", "सुन रहा है…")
        }
    }

    // ------------------------------------------------------------- panel

    private fun text(en: String, bn: String, hi: String): String = when (ime.languageCode) {
        "bn" -> bn
        "hi" -> hi
        else -> en
    }

    fun buildPanel(): View {
        detachViews()
        val palette = ime.palette
        val root = LinearLayout(ime).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setBackgroundColor(palette.keyboardBg)
        }

        // Header: title + language badge
        val header = LinearLayout(ime).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ime.dp(14f), ime.dp(4f), ime.dp(8f), ime.dp(2f))
        }
        header.addView(
            TextView(ime).apply {
                text = text("Offline voice", "অফলাইন ভয়েস", "ऑफ़लाइन वॉइस")
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL))
                setTextColor(palette.secondaryText)
                includeFontPadding = false
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        val shortLabel = when (ime.languageCode) {
            "bn" -> "বাং"
            "hi" -> "हिं"
            else -> "EN"
        }
        header.addView(TextView(ime).apply {
            text = shortLabel
            gravity = Gravity.CENTER
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.aiAccentText)
            includeFontPadding = false
            minWidth = ime.dp(44f)
            minHeight = ime.dp(36f)
            setPadding(ime.dp(10f), ime.dp(4f), ime.dp(10f), ime.dp(4f))
            setOnClickListener {
                ime.feedback(it)
                stop()
                ime.cycleLanguage()
                ime.showPanel(buildPanel(), PanelKind.VOICE, animate = false)
                start()
            }
        })
        root.addView(header)

        // Body
        val body = LinearLayout(ime).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ime.dp(16f), 0, ime.dp(16f), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }
        val chip = TextView(ime).apply {
            gravity = Gravity.CENTER
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL))
            setTextColor(palette.secondaryText)
            includeFontPadding = false
            text = text("TAP MIC TO SPEAK", "বলতে মাইক চাপুন", "बोलने के लिए माइक दबाएँ")
        }
        stateChip = chip
        body.addView(chip)

        val partialText = TextView(ime).apply {
            gravity = Gravity.CENTER
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20f)
            setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
            setTextColor(palette.mainText)
            maxLines = 6
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, ime.dp(8f), 0, ime.dp(8f))
            text = ""
        }
        partialView = partialText
        body.addView(
            partialText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ),
        )

        val wave = VoiceWaveformView(ime, palette.aiAccentText).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        waveform = wave
        body.addView(wave, LinearLayout.LayoutParams(ime.dp(160f), ime.dp(24f)))
        root.addView(body)

        // Buttons row: keyboard back, mic toggle, done
        val keys = LinearLayout(ime).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ime.dp(4f), ime.dp(2f), ime.dp(4f), ime.dp(6f))
        }
        fun key(label: String, desc: String, weight: Float, onClick: () -> Unit) {
            keys.addView(
                TextView(ime).apply {
                    text = label
                    contentDescription = desc
                    gravity = Gravity.CENTER
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
                    setTextColor(palette.mainText)
                    includeFontPadding = false
                    background = KeyboardTheme.statefulRounded(
                        palette.chipBg,
                        palette.chipPressedBg,
                        ime.dp(11f).toFloat(),
                    )
                    setPadding(ime.dp(10f), ime.dp(4f), ime.dp(10f), ime.dp(4f))
                    setOnClickListener { ime.feedback(this); onClick() }
                },
                LinearLayout.LayoutParams(0, ime.dp(46f), weight).apply {
                    marginStart = ime.dp(3f)
                    marginEnd = ime.dp(3f)
                },
            )
        }
        key("ABC", "Back to keyboard", 1.4f) { stop(); ime.showKeyboard() }

        val mic = FrameLayout(ime).apply {
            contentDescription = "Start or pause voice typing"
            isClickable = true
            setOnClickListener {
                ime.feedback(this)
                onMicTapped()
            }
        }
        val micGlyph = ImageView(ime).apply {
            setImageDrawable(KeyboardIcons.mic(palette.enterIconColor))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        micIcon = micGlyph
        mic.addView(micGlyph, FrameLayout.LayoutParams(ime.dp(34f), ime.dp(34f), Gravity.CENTER))
        micButton = mic
        keys.addView(mic, LinearLayout.LayoutParams(0, ime.dp(52f), 1f))

        key("✓", "Done — insert text", 1.4f) { finish() }
        root.addView(keys)
        return root
    }

    private fun onMicTapped() {
        when (state) {
            State.LISTENING -> {
                // Commit whatever was dictated so far (like the Google engine's
                // pause), then wait for the user to resume.
                stop()
                setState(State.PAUSED, text("Tap the mic to speak", "বলতে মাইক-এ চাপুন", "बोलने के लिए माइक दबाएँ"))
            }
            State.PAUSED, State.IDLE, State.ERROR -> start()
            State.PROCESSING -> Unit
        }
    }

    private fun setState(next: State, caption: String?) {
        state = next
        val palette = ime.palette
        stateChip?.text = caption ?: when (next) {
            State.LISTENING -> text("LISTENING…", "শুনছি…", "सुन रहे हैं…")
            State.PAUSED -> text("PAUSED", "বিরতি", "विराम")
            State.IDLE -> text("TAP MIC TO SPEAK", "বলতে মাইক চাপুন", "बोलने के लिए माइक दबाएँ")
            State.PROCESSING -> text("PROCESSING…", "প্রক্রিয়া হচ্ছে…", "प्रोसेस हो रहा है…")
            State.ERROR -> text("SOMETHING WENT WRONG", "কিছু একটা সমস্যা হয়েছে", "कुछ गड़बड़ हुई")
        }
        stateChip?.setTextColor(if (next == State.ERROR) KeyboardTheme.dangerColor(palette) else palette.secondaryText)
        micButton?.alpha = if (next == State.LISTENING) 1f else 0.75f
    }

    private fun showModelMissing() {
        setState(State.ERROR, null)
        partialView?.text = text(
            "Offline voice models are not downloaded yet.\nOpen TypeGenius → Settings → Voice typing to download them.",
            "অফলাইন ভয়েস মডেল ডাউনলোড করা হয়নি।\nTypeGenius → Settings → Voice typing থেকে ডাউনলোড করুন।",
            "ऑफ़लाइन वॉइस मॉडल डाउनलोड नहीं हैं।\nTypeGenius → Settings → Voice typing से डाउनलोड करें।",
        )
        ime.currentInputConnection?.finishComposingText()
    }

    private fun showError(message: String, retry: (() -> Unit)? = null) {
        setState(State.ERROR, null)
        partialView?.text = message
        retry?.let { action ->
            handler.postDelayed({ partialView?.setOnClickListener { ime.feedback(it); action() } }, 0)
        }
    }

    /** Drops panel view references once the panel is off screen. */
    private fun releaseViewsIfDetached() {
        if (micButton?.isAttachedToWindow == true) return
        if (partialView?.isAttachedToWindow == true) return
        detachViews()
    }

    private fun detachViews() {
        stateChip = null
        partialView = null
        micButton = null
        micIcon = null
        waveform = null
    }

    private companion object {
        const val SAMPLE_RATE = 16000

        /** 100 ms of 16 kHz mono audio. */
        const val CHUNK_SHORTS = 1600
    }
}
