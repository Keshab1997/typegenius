package com.keshabstudios.typegenius

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin typing-experience engine (zero Android framework imports so all
 * mechanics are directly unit-testable on the JVM).
 *
 * Houses:
 * - Smart punctuation spacing & double-space -> period/dari (।)
 * - Auto-capitalization rules (disabled automatically in Indic Avro phonetic mode)
 * - Undo records for autocorrect/transliteration revert & swipe-delete restore
 * - User-defined text expander / shortcode macros (`omw`, `dhn`, `addr`, ...)
 * - Per-app language + Bengali mode memory
 * - On-device contextual quick-reply generator (zero network calls)
 * - Next-letter proximity bias (smart hitbox edge correction)
 * - Lightweight geometric Glide / gesture-typing decoder (Latin & Romanized Banglish)
 */
enum class OneHandedMode(val label: String) {
    OFF("Full"),
    LEFT("Left"),
    RIGHT("Right");

    companion object {
        fun fromName(name: String?): OneHandedMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: OFF
    }
}

data class TextMacro(val trigger: String, val expansion: String)

data class AppLanguageChoice(
    val languageCode: String,
    val bnInputMode: String,
    val hiInputMode: String = "phonetic",
)

data class UndoRecord(
    val kind: Kind,
    val original: String,
    val replacedWith: String,
    val createdAtMs: Long,
) {
    enum class Kind { AUTOCORRECT_REVERT, BULK_DELETE }
}

data class KeyPoint(val key: Char, val x: Float, val y: Float)

object TypingExperienceEngine {

    private val NO_SPACE_BEFORE_PUNCT = setOf(",", ".", "।", "?", "!", ";", ":")
    private val NO_SPACE_BEFORE_PUNCT_CHARS = setOf(',', '.', '।', '?', '!', ';', ':')

    // --------------------------------------------------------- punctuation & case

    /**
     * Returns true when a trailing space immediately before `punct` should be trimmed
     * (e.g., after tapping a suggestion `"ভালো "` and then tapping `"।"` -> `"ভালো।"`).
     */
    fun shouldTrimSpaceBeforePunct(textBefore: String, punct: String): Boolean {
        if (punct !in NO_SPACE_BEFORE_PUNCT) return false
        if (textBefore.length < 2 || !textBefore.endsWith(' ')) return false
        val prev = textBefore[textBefore.length - 2]
        return !prev.isWhitespace() && prev !in NO_SPACE_BEFORE_PUNCT_CHARS && prev != '(' && prev != '[' &&
            !(punct == "." && prev.isDigit() && textBefore.dropLast(1).takeLastWhile { it.isDigit() }.isNotEmpty())
    }

    /**
     * Double-space shortcut: returns replacement punctuation (". " or "। ") when
     * Space is tapped twice quickly right after a word.
     */
    fun doubleSpaceReplacement(
        textBefore: String,
        elapsedMs: Long,
        languageCode: String,
        bnNative: Boolean,
        enabled: Boolean,
    ): String? {
        if (!enabled || elapsedMs !in 1L..420L) return null
        if (textBefore.length < 2 || !textBefore.endsWith(' ')) return null
        val prev = textBefore[textBefore.length - 2]
        if (prev.isWhitespace() || prev in NO_SPACE_BEFORE_PUNCT_CHARS ||
            textBefore.dropLast(1).endsWith("..")) return null
        val isIndicWord = prev.code in 0x0980..0x09FF
        if (!prev.isLetterOrDigit() && !isIndicWord) return null
        return if (languageCode == "bn" || bnNative || languageCode == "hi") "। " else ". "
    }

    /**
     * Auto-capitalization for English only (keeps Avro case-sensitive Bengali phonetic
     * safe so typing after a sentence never turns `i`/`o`/`t` into `ঈ`/`ও`/`ট`).
     */
    fun shouldAutoCapitalize(
        textBefore: String,
        languageCode: String,
        enabled: Boolean,
        isCodeOrUrl: Boolean,
    ): Boolean {
        if (!enabled || languageCode != "en" || isCodeOrUrl) return false
        if (textBefore.isEmpty()) return true
        val trimmed = textBefore.trimEnd(' ', '\t')
        if (trimmed.isEmpty()) return true
        if (textBefore.endsWith('\n')) return true
        val last = trimmed.last()
        return last == '.' || last == '?' || last == '!' || last == '।'
    }

    // --------------------------------------------------------- smart hitbox bias

    private val NEXT_CHAR_HINTS: Map<String, Set<Char>> = mapOf(
        "t" to setOf('h', 'o', 'a', 'i', 'e', 'r'),
        "th" to setOf('e', 'a', 'i', 'o', 'u', 'y'),
        "q" to setOf('u'),
        "qu" to setOf('e', 'i', 'a', 'o'),
        "i" to setOf('n', 's', 't', 'c', 'm', 'l'),
        "in" to setOf('g', 't', 'e', 'd', 's', 'f'),
        "h" to setOf('e', 'a', 'i', 'o', 'u'),
        "s" to setOf('h', 't', 'e', 'o', 'a', 'u', 'i'),
        "c" to setOf('h', 'o', 'a', 'e', 'l', 'r'),
        "e" to setOf('r', 's', 'd', 'n', 'a', 't', 'l'),
        "o" to setOf('u', 'n', 'r', 'f', 'm', 'w'),
        "a" to setOf('n', 't', 'r', 'l', 's', 'm', 'i'),
        "an" to setOf('d', 'y', 't', 's', 'g'),
    )

    /**
     * Gentle invisible edge-tap typo correction:
     * When a user taps inside the outer 22% of a keycap, checks if the adjacent neighbor
     * is strongly expected by the active English prefix (while current key is not).
     */
    fun resolveEdgeBias(
        currentWord: String,
        tappedChar: Char,
        neighborChar: Char?,
        languageCode: String,
    ): Char {
        if (languageCode != "en" || neighborChar == null || currentWord.isEmpty()) return tappedChar
        val lowCur = currentWord.lowercase()
        val tail2 = if (lowCur.length >= 2) lowCur.takeLast(2) else lowCur
        val tail1 = lowCur.takeLast(1)
        val expected = NEXT_CHAR_HINTS[tail2] ?: NEXT_CHAR_HINTS[tail1] ?: return tappedChar
        val tLow = tappedChar.lowercaseChar()
        val nLow = neighborChar.lowercaseChar()
        return if (nLow in expected && tLow !in expected) neighborChar else tappedChar
    }

    // --------------------------------------------------------- shortcode macros

    val DEFAULT_MACROS: List<TextMacro> = listOf(
        TextMacro("omw", "On my way!"),
        TextMacro("ty", "Thank you!"),
        TextMacro("brb", "Be right back!"),
        TextMacro("dhn", "ধন্যবাদ ভাই!"),
        TextMacro("kmn", "কেমন আছো?"),
        TextMacro("bzy", "এখন একটু ব্যস্ত, পরে কথা বলব।"),
    )

    fun matchMacro(word: String, customMacros: List<TextMacro>, includeDefaults: Boolean = true): TextMacro? {
        if (word.length !in 2..16 || word != word.trim() || word.any { it.isWhitespace() }) return null
        val key = word.lowercase()
        customMacros.firstOrNull { it.trigger.isNotBlank() && it.trigger == it.trigger.trim() && it.expansion.isNotBlank() && it.trigger.lowercase() == key }?.let { return it }
        if (includeDefaults) {
            return DEFAULT_MACROS.firstOrNull { it.trigger.lowercase() == key }
        }
        return null
    }

    fun serializeMacros(macros: List<TextMacro>): String {
        val sb = StringBuilder()
        for (m in macros) {
            val t = m.trigger.replace("\t", " ").replace("\n", " ").trim()
            val e = m.expansion.replace("\t", " ").replace("\n", "\\n").trim()
            if (t.isNotEmpty() && e.isNotEmpty()) {
                sb.append(t).append('\t').append(e).append('\n')
            }
        }
        return sb.toString()
    }

    fun restoreMacros(raw: String): MutableList<TextMacro> {
        val out = mutableListOf<TextMacro>()
        if (raw.isBlank()) return out
        for (line in raw.lineSequence()) {
            val parts = line.split('\t', limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                out.add(TextMacro(parts[0].trim(), parts[1].replace("\\n", "\n").trim()))
            }
        }
        return out
    }

    // --------------------------------------------------------- per-app language memory

    fun serializePerAppLangs(map: Map<String, AppLanguageChoice>): String {
        val sb = StringBuilder()
        for ((pkg, choice) in map) {
            if (pkg.isNotBlank()) {
                sb.append(pkg.replace("\t", "")).append('\t')
                    .append(choice.languageCode).append('\t')
                    .append(choice.bnInputMode).append('\t')
                    .append(choice.hiInputMode).append('\n')
            }
        }
        return sb.toString()
    }

    fun restorePerAppLangs(raw: String): MutableMap<String, AppLanguageChoice> {
        val out = LinkedHashMap<String, AppLanguageChoice>()
        if (raw.isBlank()) return out
        for (line in raw.lineSequence()) {
            val parts = line.split('\t')
            if (parts.size >= 3 && parts[0].isNotBlank() && parts[1] in setOf("en", "bn", "hi")) {
                val bnMode = if (parts[2] == "native") "native" else "phonetic"
                val hiMode = if (parts.size >= 4 && parts[3] == "native") "native" else "phonetic"
                out[parts[0]] = AppLanguageChoice(parts[1], bnMode, hiMode)
            }
        }
        return out
    }

    // --------------------------------------------------------- contextual quick replies

    /**
     * 100% on-device contextual quick-reply chips inferred from the latest copied message
     * (English, Bengali & Hindi — zero external network calls).
     */
    fun contextualReplies(incomingText: String, languageCode: String): List<String> {
        val low = incomingText.trim().lowercase()
        if (low.isEmpty()) return defaultReplies(languageCode)

        val hasBnScript = incomingText.any { it.code in 0x0980..0x09FF }
        val hasHiScript = incomingText.any { it.code in 0x0900..0x097F }
        val isHi = hasHiScript || (!hasBnScript && listOf("kaise", "kahan", "kab ", "shukriya", "dhanyavaad").any { low.contains(it) })
        val isBn = hasBnScript || (!isHi && listOf("kemon", "kothay", "kobe", "dhonnobad", "ami ", "tumi ", "accho", "acho").any { low.contains(it) })

        return when {
            isBn -> when {
                low.contains("কেমন") || low.contains("kemon") -> listOf("ভালো আছি! তুমি?", "এইতো চলছে 😊", "ব্যস্ত আছি, পরে বলি")
                low.contains("কোথায়") || low.contains("kothay") -> listOf("বাড়িতে আছি", "রাস্তায় আছি", "৫ মিনিটে পৌঁছাব")
                low.contains("কবে") || low.contains("kobe") -> listOf("আজকে", "কালকে", "পরে জানাচ্ছি")
                low.contains("ধন্যবাদ") || low.contains("dhonnobad") -> listOf("কোনো ব্যাপার না! 🙏", "স্বাগতম 😊", "ঠিক আছে ভাই")
                low.contains("?") || low.contains("কি ") || low.contains("কী ") -> listOf("হ্যাঁ", "না", "পরে জানাচ্ছি")
                else -> listOf("ঠিক আছে 👍", "পরে কথা বলব", "ধন্যবাদ 🙏")
            }
            isHi -> when {
                low.contains("कैसे") || low.contains("kaise") -> listOf("मैं ठीक हूँ, आप?", "सब बढ़िया 😊", "बाद में बात करते हैं")
                low.contains("कहाँ") || low.contains("kahan") -> listOf("घर पर हूँ", "रास्ते में हूँ", "5 मिनट में पहुँच रहा हूँ")
                low.contains("धन्यवाद") || low.contains("शुक्रिया") || low.contains("shukriya") ->
                    listOf("कोई बात नहीं 🙏", "आपका स्वागत है 😊", "ठीक है")
                else -> listOf("ठीक है 👍", "बाद में कॉल करता हूँ", "शुक्रिया 🙏")
            }
            else -> when {
                low.contains("how are") || low.contains("what's up") || low.contains("wyd") ->
                    listOf("Doing great! You?", "All good 😊", "A bit busy, text soon")
                low.contains("where") -> listOf("On my way!", "At home", "Almost there")
                low.contains("when") || low.contains("what time") -> listOf("Today", "Tomorrow", "Let me check")
                low.contains("thank") -> listOf("You're welcome! 😊", "Anytime! 🙏", "No problem")
                low.contains("sorry") -> listOf("No worries!", "All good 👍", "It's okay")
                low.contains("?") -> listOf("Yes!", "No, sorry", "Let me get back to you")
                else -> listOf("Sounds good 👍", "Got it!", "Talk soon")
            }
        }
    }

    private fun defaultReplies(languageCode: String): List<String> = when (languageCode) {
        "bn" -> listOf("ঠিক আছে 👍", "পরে কথা বলব", "ভালো আছি")
        "hi" -> listOf("ठीक है 👍", "बाद में बात करते हैं", "मैं ठीक हूँ")
        else -> listOf("Sounds good 👍", "On my way!", "Talk soon")
    }

    // --------------------------------------------------------- Glide / gesture typing

    private val GLIDE_LEXICON_HINGLISH = listOf(
        "namaste", "kaise", "kaisa", "kahan", "kab", "kyun", "kya", "mein", "main", "tum",
        "aap", "mera", "meri", "aapka", "aapki", "theek", "thik", "hoon", "hain", "hai",
        "nahi", "haan", "achha", "accha", "bahut", "badhiya", "sundar", "dost", "bhai", "behen",
        "didi", "ghar", "kaam", "samay", "aaj", "kal", "parso", "abhi", "phir", "chalo",
        "ruko", "dekho", "suno", "bolo", "batao", "karo", "bhejo", "aao", "jao",
        "shukriya", "dhanyavaad", "madad", "pyaar", "khush", "chai", "coffee", "paani",
        "khana", "subah", "raat", "duniya", "bharat", "hindi", "zaroor", "baat", "sahi",
    )

    private val GLIDE_LEXICON_EN = listOf(
        "the", "and", "for", "that", "this", "with", "you", "your", "have", "from",
        "they", "will", "would", "there", "their", "what", "about", "which", "when",
        "make", "like", "time", "just", "know", "take", "people", "into", "year",
        "good", "great", "some", "could", "them", "other", "than", "then", "now",
        "look", "only", "come", "over", "think", "also", "back", "after", "work",
        "first", "well", "even", "want", "because", "give", "most", "hello", "hey",
        "thanks", "thank", "please", "sorry", "okay", "yeah", "sure", "today",
        "tomorrow", "tonight", "meeting", "office", "home", "later", "soon", "really",
        "awesome", "amazing", "nice", "fine", "better", "best", "morning", "evening",
        "night", "happy", "love", "miss", "need", "feel", "tell", "talk", "text",
        "send", "check", "update", "project", "file", "link", "video", "photo",
        "phone", "number", "email", "message", "help", "done", "ready", "busy",
        "free", "wait", "coming", "going", "here", "where", "very", "food", "lunch",
        "dinner", "coffee", "tea", "water", "friend", "family", "school", "call",
        "share", "open", "save", "right", "wrong", "cool", "fire", "party", "welcome",
    )

    private val GLIDE_LEXICON_BANGLISH = listOf(
        "ami", "tumi", "apni", "amar", "tomar", "apnar", "bhalo", "valo", "kemon",
        "achi", "achho", "achen", "ache", "kotha", "kothay", "keno", "kobe", "kintu",
        "koro", "korbo", "kore", "jabo", "jabe", "asbo", "aschi", "khabo", "bolbo",
        "dekhbo", "parbo", "hobe", "holo", "hoye", "ajke", "kal", "ekhon", "pore",
        "sokal", "dupur", "rat", "bhai", "didi", "dada", "bondhu", "bari", "ghor",
        "office", "kaj", "taka", "shob", "shobai", "onek", "ektu", "kichu", "thik",
        "dhonnobad", "bangla", "bangladesh", "kolkata", "dhaka", "bardhaman", "valobashi",
        "sundor", "darun", "prothom", "proyojon", "somossya", "somoy", "chinta",
    )

    /**
     * Decodes a finger glide path across letter key centers into up to 3 candidate words.
     * Scores start key, end key, ordered subsequence match & geometric distance to each key center.
     * Designed for English & Romanized Banglish (`ABC->বাংলা`); Native Indic conjuncts require a neural model.
     */
    fun decodeGlide(
        path: List<Pair<Float, Float>>,
        keyCenters: Map<Char, Pair<Float, Float>>,
        languageCode: String,
        extraWords: Collection<String> = emptyList(),
    ): List<String> {
        if (path.size < 2 || keyCenters.isEmpty() ||
            path.any { !it.first.isFinite() || !it.second.isFinite() } ||
            keyCenters.values.any { !it.first.isFinite() || !it.second.isFinite() }) return emptyList()
        val start = path.first()
        val end = path.last()
        val startKey = nearestKey(start.first, start.second, keyCenters) ?: return emptyList()
        val endKey = nearestKey(end.first, end.second, keyCenters) ?: return emptyList()

        // Measure total path length so tiny accidental wiggles are rejected cleanly.
        var pathLen = 0f
        for (i in 1 until path.size) {
            pathLen += hypot(path[i].first - path[i - 1].first, path[i].second - path[i - 1].second)
        }
        val keyWidthApprox = estimateKeySpacing(keyCenters)
        if (!pathLen.isFinite() || pathLen < keyWidthApprox * 0.7f) return emptyList()

        // Collapse path into ordered touched keys.
        val sequence = mutableListOf<Char>()
        for ((px, py) in path) {
            val k = nearestKey(px, py, keyCenters) ?: continue
            if (sequence.isEmpty() || sequence.last() != k) sequence.add(k)
        }
        if (sequence.size < 2) return emptyList()

        val vocab = buildSet {
            addAll(
                when (languageCode) {
                    "bn" -> GLIDE_LEXICON_BANGLISH
                    "hi" -> GLIDE_LEXICON_HINGLISH
                    else -> GLIDE_LEXICON_EN
                },
            )
            for (w in extraWords) {
                val low = w.lowercase()
                if (low.length in 2..14 && low.all { it in 'a'..'z' }) add(low)
            }
        }

        val scored = mutableListOf<Pair<String, Float>>()
        for (word in vocab) {
            if (word.length < 2) continue
            val wFirst = word.first()
            val wLast = word.last()
            val startDist = dist(start, keyCenters[wFirst])
            val endDist = dist(end, keyCenters[wLast])
            // Must start & end reasonably close to the word's endpoints.
            if (startDist > keyWidthApprox * 1.45f || endDist > keyWidthApprox * 1.45f) continue

            // Subsequence coverage: how much of `word` appears in order in the swiped sequence.
            val matched = orderedMatches(word, sequence)
            val coverage = matched.toFloat() / word.length.toFloat()
            if (coverage < 0.55f) continue

            // Average distance from each word letter to the closest sampled path point.
            var totalPointDist = 0f
            for (ch in word) {
                val center = keyCenters[ch] ?: continue
                var bestD = Float.MAX_VALUE
                for (pt in path) {
                    val d = hypot(pt.first - center.first, pt.second - center.second)
                    if (d < bestD) bestD = d
                }
                totalPointDist += bestD
            }
            val avgDistNorm = (totalPointDist / max(1, word.length)) / max(1f, keyWidthApprox)

            // Higher score = better match.
            val exactStartBonus = if (wFirst == startKey) 0.55f else 0f
            val exactEndBonus = if (wLast == endKey) 0.55f else 0f
            val lenPenalty = abs(word.length - sequence.size) * 0.08f
            val score = (coverage * 2.2f) + exactStartBonus + exactEndBonus - (avgDistNorm * 0.9f) - lenPenalty
            scored.add(word to score)
        }
        return scored.sortedByDescending { it.second }.map { it.first }.take(3)
    }

    private fun orderedMatches(word: String, seq: List<Char>): Int {
        var idx = 0
        var matched = 0
        for (ch in word) {
            for (j in idx until seq.size) {
                if (seq[j] == ch) {
                    matched++
                    idx = min(j + 1, seq.size)
                    break
                }
            }
        }
        return matched
    }

    private fun nearestKey(x: Float, y: Float, centers: Map<Char, Pair<Float, Float>>): Char? {
        var bestK: Char? = null
        var bestD = Float.MAX_VALUE
        for ((k, c) in centers) {
            val d = hypot(x - c.first, y - c.second)
            if (d < bestD) {
                bestD = d
                bestK = k
            }
        }
        return bestK
    }

    private fun dist(a: Pair<Float, Float>, b: Pair<Float, Float>?): Float {
        if (b == null) return Float.MAX_VALUE
        return hypot(a.first - b.first, a.second - b.second)
    }

    private fun estimateKeySpacing(centers: Map<Char, Pair<Float, Float>>): Float {
        val q = centers['q']
        val w = centers['w']
        if (q != null && w != null) return max(12f, hypot(w.first - q.first, w.second - q.second))
        return 60f
    }
}
