package com.keshabstudios.typegenius

import kotlin.math.abs

/** Detected app / field context used to tailor suggestions, autocorrect, and smart actions. */
enum class AppContext(val badge: String) {
    GENERAL("General"),
    MESSAGING("Chat"),
    EMAIL("Email"),
    CODE("Code"),
    URL_SEARCH("Search"),
}

enum class EntityKind { URL, EMAIL, PHONE }

data class SmartEntity(
    val kind: EntityKind,
    val value: String,
    val chipLabel: String,
    val actionLabel: String,
)

data class BilingualHint(
    val nativeWord: String,
    val targetLanguage: String,
)

/**
 * Pure-Kotlin on-device habit learner, context detector, entity recognizer,
 * bilingual Banglish/Hinglish switcher, and adaptive layout calculator.
 *
 * Privacy contract:
 * - Zero network calls; everything stays strictly in memory & app-private prefs.
 * - Callers must NOT feed keystrokes from password / noPersonalizedLearning fields.
 */
class SmartHabitEngine {
    private val wordFreq = LinkedHashMap<String, Int>()
    private val bigramFreq = LinkedHashMap<String, LinkedHashMap<String, Int>>()
    private val phraseFreq = LinkedHashMap<String, Int>()
    private val emojiFreq = LinkedHashMap<String, Int>()
    private var speedEmaMs: Float = 260f
    private var keySamples: Int = 0
    private var spaceMissCount: Int = 0

    val learnedWordCount: Int
        get() = wordFreq.size

    val learnedPhraseCount: Int
        get() = phraseFreq.size

    @Synchronized
    fun reset() {
        wordFreq.clear()
        bigramFreq.clear()
        phraseFreq.clear()
        emojiFreq.clear()
        speedEmaMs = 260f
        keySamples = 0
        spaceMissCount = 0
    }

    /** Records a committed word and its preceding word to learn real-time habits. */
    @Synchronized
    fun recordWord(word: String, previousWord: String = "") {
        val clean = word.trim()
        if (clean.length !in 2..32 || clean.any { it.isWhitespace() } || clean.none { it.isLetter() }) return
        val key = clean
        wordFreq[key] = increment(wordFreq[key])
        trimMap(wordFreq, MAX_WORDS)

        val prev = previousWord.trim().lowercase()
        if (prev.length in 2..24 && prev.any { it.isLetter() } && prev.none { it.isWhitespace() }) {
            val nexts = bigramFreq.getOrPut(prev) { LinkedHashMap() }
            nexts[key] = increment(nexts[key])
            trimMap(nexts, MAX_NEXT_PER_WORD)
            trimOuterMap(bigramFreq, MAX_BIGRAM_LEADS)

            val phrase = "${previousWord.trim()} $clean"
            if (phrase.length in 5..40) {
                phraseFreq[phrase] = increment(phraseFreq[phrase])
                trimMap(phraseFreq, MAX_PHRASES)
            }
        }
    }

    /** Records a tapped emoji so favorite emojis auto-promote to the shortcut strip. */
    @Synchronized
    fun recordEmoji(emoji: String) {
        if (emoji.isBlank() || emoji.length > 8) return
        emojiFreq[emoji] = increment(emojiFreq[emoji])
        trimMap(emojiFreq, MAX_EMOJIS)
    }

    /** Updates rolling inter-key cadence for subtle adaptive Space-bar sizing. */
    @Synchronized
    fun recordKeyInterval(deltaMs: Long) {
        if (deltaMs !in 35L..1500L) return
        val alpha = if (keySamples < 10) 0.35f else 0.12f
        speedEmaMs = speedEmaMs * (1f - alpha) + deltaMs.toFloat() * alpha
        keySamples = increment(keySamples)
    }

    /** Gently grows the Space bar when the user deletes near-Space typos repeatedly. */
    @Synchronized
    fun recordSpaceMiss() {
        spaceMissCount = (spaceMissCount + 1).coerceAtMost(24)
    }

    /**
     * Returns a capped weight boost (`0f..0.16f`) for the Space bar based on
     * typing speed and Space-miss habits — never shrinks letter keys below
     * comfortable touch targets.
     */
    @Synchronized
    fun adaptiveSpaceBoost(): Float {
        val speedBoost = if (keySamples >= 20 && speedEmaMs < 190f) {
            ((190f - speedEmaMs) / 140f).coerceIn(0f, 1f) * 0.08f
        } else {
            0f
        }
        val missBoost = (spaceMissCount / 24f) * 0.08f
        return (speedBoost + missBoost).coerceIn(0f, 0.16f)
    }

    /** Top learned words matching [prefix], ordered by frequency. */
    @Synchronized
    fun learnedCompletions(prefix: String, limit: Int = 3): List<String> {
        if (prefix.isEmpty()) return emptyList()
        val lower = prefix.lowercase()
        return wordFreq.entries
            .asSequence()
            .filter { (w, _) ->
                !w.equals(prefix, ignoreCase = true) && w.lowercase().startsWith(lower)
            }
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
            .toList()
    }

    /** Top learned next-word predictions following [previousWord]. */
    @Synchronized
    fun learnedNextWords(previousWord: String, limit: Int = 3): List<String> {
        val key = previousWord.trim().lowercase()
        if (key.isEmpty()) return emptyList()
        val nexts = bigramFreq[key] ?: return emptyList()
        return nexts.entries
            .asSequence()
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
            .toList()
    }

    /** Auto-promoted frequent phrases (used >= 2 times) + top learned emojis. */
    @Synchronized
    fun topShortcuts(language: String, context: AppContext): List<String> {
        val out = mutableListOf<String>()
        phraseFreq.entries
            .asSequence()
            .filter { it.value >= 2 }
            .sortedByDescending { it.value }
            .take(4)
            .forEach { out.add(it.key) }

        if (context != AppContext.CODE && context != AppContext.EMAIL) {
            emojiFreq.entries
                .asSequence()
                .sortedByDescending { it.value }
                .take(4)
                .forEach { if (it.key !in out) out.add(it.key) }
        }

        if (out.size < 4) {
            for (starter in starterSnippets(language, context)) {
                if (starter !in out) out.add(starter)
                if (out.size >= 6) break
            }
        }
        return out
    }

    /**
     * Detects Banglish/Hinglish words even while typing on the English keyboard
     * so bilingual users get instant native-script suggestions without switching first.
     */
    fun detectBilingualHint(word: String, activeLanguage: String): BilingualHint? {
        if (activeLanguage != "en" || word.length < 3 || word.any { !it.isLetter() || it !in 'A'..'Z' && it !in 'a'..'z' }) return null
        val lower = word.lowercase()
        if (lower in BANGLISH_TRIGGERS) {
            return BilingualHint(Transliteration.convert(lower, "bn"), "bn")
        }
        if (lower in HINGLISH_TRIGGERS) {
            return BilingualHint(Transliteration.convert(lower, "hi"), "hi")
        }
        return null
    }

    /**
     * Full smart ranking pipeline combining:
     * 1. Learned user bigrams & word frequency (habit-learning!)
     * 2. Bilingual Banglish/Hinglish detection
     * 3. App-context completions (Email, Code, URL/Search, Messaging)
     * 4. Built-in corpus, bigrams, emoji discovery & context-aware autocorrect
     */
    fun rankActiveWord(
        word: String,
        activeLanguage: String,
        context: AppContext,
        includeAutocorrect: Boolean,
        recentWords: List<String>,
        dictionary: FrequencyDictionary? = null,
    ): List<String> {
        val out = mutableListOf<String>()
        fun add(item: String) {
            if (item.isNotBlank() && item != word && item !in out) out.add(item)
        }

        // 1. Transliteration first when actively composing in BN or HI.
        if (activeLanguage != "en" && word.isNotEmpty() && word.all { it.code < 128 }) {
            add(Transliteration.convert(word, activeLanguage))
        }

        // 2. Bilingual native suggestion when user types Banglish/Hinglish on EN.
        detectBilingualHint(word, activeLanguage)?.let { add(it.nativeWord) }

        // 3. Learned personal frequency completions (adapts after the very first session!).
        for (learned in learnedCompletions(word, limit = 2)) add(learned)

        // 4. Context-specific completions (Gmail domains, Code tokens, URL TLDs).
        for (ctx in contextCompletions(word, context)) add(ctx)

        // 5. Built-in corpus + bigrams + emoji discovery + safe autocorrect (off in Code!).
        val allowAutocorrect = includeAutocorrect && context != AppContext.CODE && context != AppContext.URL_SEARCH
        val base = SuggestionCorpus.suggest(
            word = word,
            language = activeLanguage,
            recentWords = recentWords,
            includeAutocorrect = allowAutocorrect,
            dictionary = dictionary,
        )
        for (item in base) {
            // Avoid unsolicited emoji suggestions inside Email/Code/URL inputs.
            if ((context == AppContext.EMAIL || context == AppContext.CODE || context == AppContext.URL_SEARCH) &&
                SuggestionCorpus.isEmojiCandidate(item)
            ) {
                continue
            }
            add(item)
        }

        if (out.isEmpty()) {
            return idleSuggestions("", activeLanguage, context)
        }
        return out.take(3)
    }

    /** Right after Space or on an empty field: learned next-words + context starters. */
    fun idleSuggestions(
        previousWord: String,
        activeLanguage: String,
        context: AppContext,
    ): List<String> {
        val out = mutableListOf<String>()
        fun add(item: String) {
            if (item.isNotBlank() && item !in out) out.add(item)
        }

        // 1. User's own learned next-word transitions rank FIRST.
        for (next in learnedNextWords(previousWord, limit = 3)) add(next)

        // 2. Context-aware built-in next-word discovery.
        if (previousWord.isNotBlank()) {
            for (next in SuggestionCorpus.predictNext(previousWord, activeLanguage)) {
                if ((context == AppContext.EMAIL || context == AppContext.CODE || context == AppContext.URL_SEARCH) &&
                    SuggestionCorpus.isEmojiCandidate(next)
                ) {
                    continue
                }
                add(next)
            }
        }

        // 3. Context starters when still empty.
        if (out.size < 3) {
            val starters = when (context) {
                AppContext.EMAIL -> listOf("Please", "Regards,", "Thanks,")
                AppContext.CODE -> listOf("return", "const", "fun")
                AppContext.URL_SEARCH -> listOf(".com", "https://", ".in")
                AppContext.MESSAGING, AppContext.GENERAL -> SuggestionCorpus.starters(activeLanguage)
            }
            starters.forEach { add(it) }
        }
        return out.take(3)
    }

    /** Compact line-based persistence (zero Android/JSON dependency, crash-safe). */
    @Synchronized
    fun serialize(): String {
        val sb = StringBuilder()
        sb.append("v1\t").append(speedEmaMs).append('\t').append(keySamples).append('\t').append(spaceMissCount).append('\n')
        for ((k, v) in wordFreq) sb.append("W\t").append(esc(k)).append('\t').append(v).append('\n')
        for ((lead, map) in bigramFreq) {
            for ((next, count) in map) {
                sb.append("B\t").append(esc(lead)).append('\t').append(esc(next)).append('\t').append(count).append('\n')
            }
        }
        for ((k, v) in phraseFreq) sb.append("P\t").append(esc(k)).append('\t').append(v).append('\n')
        for ((k, v) in emojiFreq) sb.append("E\t").append(esc(k)).append('\t').append(v).append('\n')
        return sb.toString()
    }

    @Synchronized
    fun restore(raw: String) {
        reset()
        if (raw.isBlank()) return
        for (line in raw.take(MAX_SERIALIZED_CHARS).lineSequence().take(MAX_RESTORE_LINES)) {
            val parts = line.split('\t')
            if (parts.isEmpty()) continue
            try {
                when (parts[0]) {
                    "v1" -> if (parts.size >= 4) {
                        speedEmaMs = parts[1].toFloat().takeIf { it.isFinite() }?.coerceIn(50f, 1500f) ?: 260f
                        keySamples = parts[2].toInt().coerceAtLeast(0)
                        spaceMissCount = parts[3].toInt().coerceIn(0, 24)
                    }
                    "W" -> if (parts.size == 3) {
                        val key = unesc(parts[1])
                        if (key.length in 2..32 && key.none { it.isWhitespace() } && key.any { it.isLetter() })
                            wordFreq[key] = parts[2].toInt().coerceAtLeast(1)
                    }
                    "B" -> if (parts.size == 4) {
                        val lead = unesc(parts[1])
                        val next = unesc(parts[2])
                        if (lead.length in 2..24 && lead.any { it.isLetter() } && lead.none { it.isWhitespace() } &&
                            next.length in 2..32 && next.any { it.isLetter() } && next.none { it.isWhitespace() }) {
                            val entries = bigramFreq.getOrPut(lead) { LinkedHashMap() }
                            entries[next] = parts[3].toInt().coerceAtLeast(1)
                            trimMap(entries, MAX_NEXT_PER_WORD)
                        }
                    }
                    "P" -> if (parts.size == 3) {
                        val phrase = unesc(parts[1])
                        if (phrase.length in 5..40 && phrase.any { it.isLetter() })
                            phraseFreq[phrase] = parts[2].toInt().coerceAtLeast(1)
                    }
                    "E" -> if (parts.size == 3) {
                        val emoji = unesc(parts[1])
                        if (emoji.isNotBlank() && emoji.length <= 8) emojiFreq[emoji] = parts[2].toInt().coerceAtLeast(1)
                    }
                }
            } catch (_: Exception) {
                // Skip any malformed line cleanly.
            }
        }
        trimMap(wordFreq, MAX_WORDS)
        trimMap(phraseFreq, MAX_PHRASES)
        trimMap(emojiFreq, MAX_EMOJIS)
        trimOuterMap(bigramFreq, MAX_BIGRAM_LEADS)
    }

    private fun increment(value: Int?): Int = if (value == null) 1 else if (value == Int.MAX_VALUE) value else value + 1

    private fun esc(s: String): String =
        s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")

    private fun unesc(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                out.append(
                    when (s[i + 1]) {
                        't' -> '\t'
                        'n' -> '\n'
                        'r' -> '\r'
                        else -> s[i + 1]
                    },
                )
                i += 2
            } else {
                out.append(s[i])
                i++
            }
        }
        return out.toString()
    }

    private fun trimMap(map: LinkedHashMap<String, Int>, cap: Int) {
        if (map.size <= cap) return
        val dropKeys = map.entries.sortedBy { it.value }.take(map.size - cap).map { it.key }
        dropKeys.forEach { map.remove(it) }
    }

    private fun trimOuterMap(map: LinkedHashMap<String, LinkedHashMap<String, Int>>, cap: Int) {
        if (map.size <= cap) return
        val dropKeys = map.entries.sortedBy { (_, v) -> v.values.sumOf { it.toLong() } }.take(map.size - cap).map { it.key }
        dropKeys.forEach { map.remove(it) }
    }

    companion object {
        private const val MAX_SERIALIZED_CHARS = 120_000
        private const val MAX_RESTORE_LINES = 2_000
        private const val MAX_WORDS = 250
        private const val MAX_BIGRAM_LEADS = 80
        private const val MAX_NEXT_PER_WORD = 5
        private const val MAX_PHRASES = 40
        private const val MAX_EMOJIS = 24

        // Android InputType constants replicated cleanly so this file stays pure Kotlin.
        private const val TYPE_MASK_CLASS = 0x0000000F
        private const val TYPE_MASK_VARIATION = 0x00000FF0
        private const val TYPE_CLASS_TEXT = 0x00000001
        private const val VARIATION_URI = 0x00000010
        private const val VARIATION_EMAIL_ADDRESS = 0x00000020
        private const val VARIATION_EMAIL_SUBJECT = 0x00000030
        private const val VARIATION_WEB_EMAIL_ADDRESS = 0x000000D0
        private const val IME_ACTION_SEARCH = 3

        private val MESSAGING_PACKAGES = setOf(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger",
            "org.thoughtcrime.securesms", "com.facebook.orca", "com.instagram.android",
            "com.google.android.apps.messaging", "com.discord", "com.Slack", "com.snapchat.android",
        )
        private val EMAIL_PACKAGES = setOf(
            "com.google.android.gm", "com.microsoft.office.outlook",
            "com.yahoo.mobile.client.android.mail", "ch.protonmail.android", "com.readdle.spark",
        )
        private val CODE_PACKAGES = setOf(
            "com.termux", "com.foxdebug.acodefree", "com.foxdebug.acode",
            "com.github.android", "com.rhmsoft.code", "ru.iiec.pydroid3", "io.spck",
        )

        private val EMAIL_WORDS = listOf(
            "Regards,", "Sincerely,", "Attached", "attached", "Please", "Following",
            "meeting", "schedule", "invoice", "update", "confirm", "thanks", "Thank",
            "@gmail.com", "@outlook.com", "@yahoo.com",
        )
        private val CODE_WORDS = listOf(
            "const", "return", "function", "import", "export", "class", "async",
            "await", "println", "print", "override", "private", "public", "final",
            "true", "false", "null", "lambda", "def", "elif", "while", "switch",
        )
        private val URL_TOKENS = listOf("https://", "www.", ".com", ".in", ".org", ".io", ".dev", "@gmail.com")

        private val URL_REGEX = Regex("""(https?://[^\s]+|www\.[^\s]+|[a-zA-Z0-9-]+\.(com|in|org|net|io|dev|app|co)(/[^\s]*)?)""")
        private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
        private val PHONE_REGEX = Regex("""(?<!\d)(\+?\d[\d\s\-]{6,14}\d)(?!\d)""")

        private val BANGLISH_TRIGGERS = setOf(
            "ami", "tumi", "apni", "amra", "bhalo", "valo", "kemon", "achi", "achhi",
            "aajke", "ekhon", "jabo", "jabe", "dhonnobad", "kolkata", "dhaka", "bari",
            "bhat", "khabar", "bondhu", "sokal", "dupur", "bikel", "aschi", "jacchi",
            "jacchu", "khabo", "korbo", "hobe", "valobashi", "porashona",
        )
        private val HINGLISH_TRIGGERS = setOf(
            "main", "hum", "kaise", "theek", "achha", "accha", "bahut", "abhi",
            "nahi", "nahin", "jaunga", "jaungi", "ghar", "khana", "dhanyavaad",
            "shukriya", "haan", "kripya", "dost", "subah", "shaam", "kaam", "padhai",
            "kya", "kyun", "kahan", "karunga", "karenge", "sakte",
        )

        /** Detects the active app context without reading sensitive content. */
        fun detectContext(packageName: String?, inputType: Int, imeOptions: Int): AppContext {
            val pkg = packageName?.lowercase().orEmpty()
            val cls = inputType and TYPE_MASK_CLASS
            val variation = inputType and TYPE_MASK_VARIATION
            val action = imeOptions and 0x000000FF

            if (pkg in CODE_PACKAGES || pkg.contains("terminal") || pkg.contains("editor") || pkg.contains("ide")) {
                return AppContext.CODE
            }
            if (cls == TYPE_CLASS_TEXT && (variation == VARIATION_URI || action == IME_ACTION_SEARCH)) {
                return AppContext.URL_SEARCH
            }
            if (cls == TYPE_CLASS_TEXT &&
                (variation == VARIATION_EMAIL_ADDRESS || variation == VARIATION_EMAIL_SUBJECT || variation == VARIATION_WEB_EMAIL_ADDRESS)
            ) {
                return AppContext.EMAIL
            }
            if (pkg in EMAIL_PACKAGES || pkg.contains("mail")) return AppContext.EMAIL
            if (pkg in MESSAGING_PACKAGES || pkg.contains("chat") || pkg.contains("messenger")) {
                return AppContext.MESSAGING
            }
            if (pkg.contains("chrome") || pkg.contains("browser") || pkg.contains("firefox")) {
                return AppContext.URL_SEARCH
            }
            return AppContext.GENERAL
        }

        /** Recognizes the email address, URL, or phone number closest to the cursor/selection. */
        fun detectEntity(textBefore: String, selectedText: String): SmartEntity? {
            val haystack = if (selectedText.isNotBlank()) selectedText.trim() else textBefore.takeLast(80)
            if (haystack.isBlank()) return null

            val emailMatches = EMAIL_REGEX.findAll(haystack).toList()
            val candidates = mutableListOf<Pair<Int, SmartEntity>>()

            emailMatches.lastOrNull()?.let { m ->
                val email = m.value
                candidates.add(m.range.last to SmartEntity(EntityKind.EMAIL, email, email.take(18), "Email"))
            }
            URL_REGEX.findAll(haystack)
                .filterNot { u -> emailMatches.any { e -> u.range.first >= e.range.first && u.range.last <= e.range.last } }
                .lastOrNull()?.let { m ->
                    val clean = m.value.trimEnd('.', ',', ';', ')', ']')
                    if (clean.length >= 6) {
                        val full = if (clean.startsWith("http")) clean else "https://$clean"
                        candidates.add(m.range.last to SmartEntity(EntityKind.URL, full, clean.take(18), "Open URL"))
                    }
                }
            PHONE_REGEX.findAll(haystack).lastOrNull()?.let { m ->
                val raw = m.value
                val digits = raw.filter { it.isDigit() }
                if (digits.length in 7..15 && abs(haystack.length - (m.range.last + 1)) <= 12) {
                    candidates.add(m.range.last to SmartEntity(EntityKind.PHONE, raw.trim(), raw.trim().take(16), "Call"))
                }
            }
            return candidates.maxByOrNull { it.first }?.second
        }

        fun contextCompletions(word: String, context: AppContext): List<String> {
            if (word.isEmpty()) return emptyList()
            val lower = word.lowercase()
            val source = when (context) {
                AppContext.EMAIL -> EMAIL_WORDS
                AppContext.CODE -> CODE_WORDS
                AppContext.URL_SEARCH -> URL_TOKENS
                AppContext.MESSAGING, AppContext.GENERAL -> return emptyList()
            }
            return source.filter { it.lowercase().startsWith(lower) && !it.equals(word, ignoreCase = false) }.take(2)
        }

        fun starterSnippets(language: String, context: AppContext): List<String> = when {
            context == AppContext.EMAIL -> listOf(
                "Please find attached.",
                "Best regards,",
                "Thank you for your reply.",
            )
            language == "bn" -> listOf(
                "আমি এখন ব্যস্ত, পরে কথা বলব।",
                "কেমন আছো?",
                "ধন্যবাদ 🙏",
            )
            language == "hi" -> listOf(
                "मैं अभी व्यस्त हूँ, बाद में बात करूँगा।",
                "कैसे हो?",
                "धन्यवाद 🙏",
            )
            else -> listOf(
                "On my way!",
                "Call you in 5 mins.",
                "Sounds good 👍",
            )
        }
    }
}
