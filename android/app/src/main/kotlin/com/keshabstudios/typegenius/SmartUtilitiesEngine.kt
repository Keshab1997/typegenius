package com.keshabstudios.typegenius

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

/**
 * Pure Kotlin utility engine for Batch 8 (zero Android framework imports):
 * - Safe recursive-descent inline calculator (`25*4=` -> `100`, `(12+8)/5=` -> `4`)
 * - Offline date & time shortcuts (`today`, `আজ`, `now`, `সময়`)
 * - Transient OTP code detector (surfaces 4–6 digit OTP without saving to clipboard history)
 * - Expanded EN / BN / HI emoji catalog + keyword search
 * - Safe `parseMacrosJson` / `serializeMacros` sync helpers
 */
object SmartUtilitiesEngine {

    // --------------------------------------------------------- Inline Calculator

    /**
     * Evaluates arithmetic expressions ending with `=` (e.g. `25*4=`, `120+80=`, `(2+3)*4=`).
     * Uses a bounded recursive-descent parser — never invokes `eval` or any scripting engine.
     */
    fun evaluateInlineCalc(raw: String): String? {
        if (!raw.endsWith('=') || raw.length < 4 || raw.length > 48) return null
        val expr = raw.dropLast(1).replace('×', '*').replace('÷', '/').replace(" ", "")
        if (!expr.any { it in "+-*/^" } || expr.count { it == '^' } > 3) return null
        if (!expr.all { it.isDigit() || it in ".+-*/^()" }) return null
        return try {
            val value = CalcParser(expr).parse()
            if (value.isNaN() || value.isInfinite() || abs(value) > 1e15) return null
            if (value == value.toLong().toDouble() && abs(value) < 1e15) {
                value.toLong().toString()
            } else {
                String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
            }
        } catch (_: Exception) {
            null
        }
    }

    private class CalcParser(private val s: String) {
        private var pos = 0

        fun parse(): Double {
            val v = parseExpr()
            if (pos != s.length) throw IllegalArgumentException("Unexpected trailing token")
            return v
        }

        private fun parseExpr(): Double {
            var v = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> { pos++; v += parseTerm() }
                    '-' -> { pos++; v -= parseTerm() }
                    else -> return v
                }
            }
            return v
        }

        private fun parseTerm(): Double {
            var v = parsePower()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> { pos++; v *= parsePower() }
                    '/' -> {
                        pos++
                        val d = parsePower()
                        if (d == 0.0) throw ArithmeticException("Divide by zero")
                        v /= d
                    }
                    else -> return v
                }
            }
            return v
        }

        private fun parsePower(): Double {
            val base = parseFactor()
            if (pos < s.length && s[pos] == '^') {
                pos++
                val exp = parsePower()
                if (abs(exp) > 100.0) throw ArithmeticException("Exponent too large")
                return base.pow(exp)
            }
            return base
        }

        private fun parseFactor(): Double {
            if (pos >= s.length) throw IllegalArgumentException("Unexpected EOF")
            if (s[pos] == '+') { pos++; return parseFactor() }
            if (s[pos] == '-') { pos++; return -parseFactor() }
            if (s[pos] == '(') {
                pos++
                val v = parseExpr()
                if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("Missing )")
                pos++
                return v
            }
            val start = pos
            var dotSeen = false
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) {
                if (s[pos] == '.') {
                    if (dotSeen) throw IllegalArgumentException("Double dot")
                    dotSeen = true
                }
                pos++
            }
            if (start == pos) throw IllegalArgumentException("Expected number")
            return s.substring(start, pos).toDouble()
        }
    }

    // --------------------------------------------------------- Date / Time Shortcuts

    fun dateTimeShortcut(word: String, epochMs: Long = System.currentTimeMillis()): String? {
        val key = word.trim().lowercase()
        return when (key) {
            "today", "tarikh", "আজ", "आज", "date" ->
                SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(epochMs))
            "now", "time", "samay", "সময়", "সময়", "समय" ->
                SimpleDateFormat("h:mm a", Locale.US).format(Date(epochMs))
            else -> null
        }
    }

    // --------------------------------------------------------- Transient OTP Detection

    private val OTP_CONTEXT = listOf("otp", "code", "verification", "verify", "pin", "passcode", "কোড", "ওটিপি", "ओटीपी", "कोड")
    private val OTP_DIGITS_REGEX = Regex("""\b(\d{4,6})\b""")

    /**
     * Detects a 4–6 digit OTP code in clipboard text so the IME can offer a 1-tap
     * transient paste chip WITHOUT saving the code into persistent clipboard history.
     */
    fun detectOtp(clipText: String): String? {
        val trimmed = clipText.trim()
        if (trimmed.isEmpty() || trimmed.length > 220) return null
        if (trimmed.matches(Regex("""^\d{4,6}$"""))) return trimmed
        val low = trimmed.lowercase()
        if (OTP_CONTEXT.none { low.contains(it) }) return null
        return OTP_DIGITS_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    }

    // --------------------------------------------------------- Smart Clipboard Tagging & Expiry

    enum class ClipTag(val label: String) {
        ALL("All"),
        URL("Links"),
        EMAIL("Email"),
        PHONE("Phone"),
        UPI("UPI"),
        TEXT("Text"),
    }

    private val URL_RE = Regex("""^(https?://|www\.)\S+""", RegexOption.IGNORE_CASE)
    private val EMAIL_RE = Regex("""^[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}$""")
    private val UPI_RE = Regex("""^[A-Za-z0-9._\-]{2,}@[A-Za-z]{2,}$""")
    private val PHONE_RE = Regex("""^\+?[0-9][0-9\s\-]{7,15}$""")

    fun classifyClip(text: String): ClipTag {
        val t = text.trim()
        if (t.length > 2048) return ClipTag.TEXT
        return when {
            URL_RE.containsMatchIn(t) -> ClipTag.URL
            EMAIL_RE.matches(t) -> ClipTag.EMAIL
            UPI_RE.matches(t) -> ClipTag.UPI
            PHONE_RE.matches(t) -> ClipTag.PHONE
            else -> ClipTag.TEXT
        }
    }

    fun filterClipsByTag(clips: List<String>, tag: ClipTag): List<String> =
        if (tag == ClipTag.ALL) clips else clips.filter { classifyClip(it) == tag }

    fun pruneExpiredClips(
        clips: List<String>,
        timestamps: Map<String, Long>,
        pinned: Set<String>,
        expiryHours: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): List<String> {
        if (expiryHours <= 0) return clips
        val ttlMs = expiryHours.toLong().coerceAtMost(24L * 365 * 10) * 3600_000L
        return clips.filter { clip ->
            clip in pinned || run {
                val ts = timestamps[clip] ?: return@run true
                ts >= nowMs || nowMs - ts <= ttlMs
            }
        }
    }

    // --------------------------------------------------------- Voice Punctuation Commands

    /** Whole-word match that also works for Bengali and Devanagari vowel signs. */
    private fun spoken(words: String) =
        Regex("""\s*(?<![\p{L}\p{M}])(?:$words)(?![\p{L}\p{M}])""", RegexOption.IGNORE_CASE)

    private val VOICE_PUNCT_RULES = listOf(
        spoken("""full stop|period""") to ".",
        spoken("""question mark|প্রশ্নবোধক(?: চিহ্ন)?|प्रश्नवाचक(?: चिह्न| चिन्ह)?""") to "?",
        spoken(
            """exclamation (?:mark|point)|বিস্ম(?:\u09DF|\u09AF\u09BC)(?:সূচক|বোধক)(?: চিহ্ন)?|विस्मयादिबोधक(?: चिह्न| चिन्ह)?""",
        ) to "!",
        spoken("""comma|কমা|कॉमा|अल्पविराम""") to ",",
        spoken("""দা\u0981?(?:\u09DC|\u09A1\u09BC)ি|dari|पूर्णविराम|पूर्ण विराम|purnaviram""") to "।",
        // New line also swallows the space that follows it.
        Regex("""\s*(?<![\p{L}\p{M}])(?:new ?line|নতুন লাইন|নিউ লাইন|नई लाइन|नयी लाइन)(?![\p{L}\p{M}]) *""", RegexOption.IGNORE_CASE) to "\n",
    )

    fun applyVoicePunctuation(rawTranscript: String): String {
        if (rawTranscript.length > 4096) return rawTranscript
        var out = rawTranscript
        for ((pattern, repl) in VOICE_PUNCT_RULES) {
            out = pattern.replace(out, repl)
        }
        return out
    }
}

/** Pure decision logic for continuous (Gboard-style) voice typing. */
object VoiceDictation {
    enum class Action { LISTEN_AGAIN, PAUSE, RETRY, NEXT_ENGINE, FAIL }

    const val MAX_SILENT_ROUNDS = 2
    const val MAX_RETRIES = 2

    fun localeFor(languageCode: String): String = when (languageCode) {
        "bn" -> "bn-IN"
        "hi" -> "hi-IN"
        else -> "en-IN"
    }

    /** [error] is an android.speech.SpeechRecognizer.ERROR_* value. */
    fun onError(error: Int, hasNextEngine: Boolean, silentRounds: Int, retries: Int): Action {
        val fallback = if (hasNextEngine) Action.NEXT_ENGINE else Action.FAIL
        return when (error) {
            // Speech timeout / no match: the user is just quiet.
            6, 7 -> if (silentRounds < MAX_SILENT_ROUNDS) Action.LISTEN_AGAIN else Action.PAUSE
            // Client / busy / server disconnected: usually transient.
            5, 8, 11 -> if (retries < MAX_RETRIES) Action.RETRY else fallback
            // Audio capture failure / too many requests.
            3, 10 -> Action.FAIL
            // Network, server, permission, unsupported language: another engine may work.
            else -> fallback
        }
    }

    /** Spaces (and, for English, capitalises) a transcript against the text before the cursor. */
    fun join(textBefore: String, transcript: String, languageCode: String): String {
        var out = SmartUtilitiesEngine.applyVoicePunctuation(transcript).trim(' ')
        if (out.isEmpty()) return ""
        val previous = textBefore.trimEnd(' ')
        val sentenceStart = previous.isEmpty() || previous.last() in ".!?\n"
        if (languageCode == "en" && sentenceStart) out = out.replaceFirstChar { it.uppercaseChar() }
        val needsSpace = textBefore.isNotEmpty() &&
            !textBefore.last().isWhitespace() &&
            textBefore.last() !in "([{\u201C\u2018" &&
            out.first() !in ".,?!;:।\n)]}"
        return if (needsSpace) " $out" else out
    }
}

/** Word-level comparison of the user's text with its proofread version. */
object SpellDiff {
    data class Part(val old: String, val new: String) {
        val changed: Boolean get() = old != new
    }

    private val TOKEN = Regex("""\s+|[\p{L}\p{M}\p{N}\u200C\u200D]+|[^\s]""")

    fun diff(original: String, corrected: String): List<Part> {
        val a = TOKEN.findAll(original).map { it.value }.toList()
        val b = TOKEN.findAll(corrected).map { it.value }.toList()
        // Longest common subsequence, filled from the end.
        val common = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) {
            for (j in b.indices.reversed()) {
                common[i][j] = if (a[i] == b[j]) common[i + 1][j + 1] + 1 else maxOf(common[i + 1][j], common[i][j + 1])
            }
        }
        val parts = mutableListOf<Part>()
        val old = StringBuilder()
        val new = StringBuilder()
        fun flush() {
            if (old.isNotEmpty() || new.isNotEmpty()) parts.add(Part(old.toString(), new.toString()))
            old.clear()
            new.clear()
        }
        var i = 0
        var j = 0
        while (i < a.size || j < b.size) {
            if (i < a.size && j < b.size && a[i] == b[j]) {
                flush()
                parts.add(Part(a[i], b[j]))
                i++
                j++
            } else if (j >= b.size || (i < a.size && common[i + 1][j] >= common[i][j + 1])) {
                old.append(a[i++])
            } else {
                new.append(b[j++])
            }
        }
        flush()
        return parts
    }

    /** Corrected text, keeping the original wording for every [rejected] part. */
    fun result(parts: List<Part>, rejected: Set<Int>): String =
        parts.indices.joinToString("") { if (it in rejected) parts[it].old else parts[it].new }
}

/** Finds the text an AI result has to replace when nothing was selected. */
object AiReplace {
    /** [source] plus any whitespace after it, or null if it is no longer right before the cursor. */
    fun tail(textBefore: String, source: String): String? {
        if (source.isEmpty()) return null
        val trimmed = textBefore.trimEnd()
        if (!trimmed.endsWith(source)) return null
        return source + textBefore.substring(trimmed.length)
    }
}

/** Pure helpers around AI requests and answers. */
object AiText {
    /** Room for the answer grows with the input, so long text is not cut off. */
    fun maxTokens(inputLength: Int): Int = (inputLength * 3 + 300).coerceIn(512, 4096)

    /** Removes wrappers models sometimes add around the answer. */
    fun clean(output: String, source: String): String {
        var out = output.trim()
        if (out.startsWith("```") && out.endsWith("```") && out.length > 6) {
            out = out.removeSurrounding("```").substringAfter('\n').trim()
        }
        out = out.removeSurrounding("<text>", "</text>").trim()
        for ((open, close) in listOf("\"" to "\"", "\u201C" to "\u201D")) {
            if (!source.trim().startsWith(open) && out.length > 1 && out.startsWith(open) && out.endsWith(close) &&
                out.indexOf(open, 1).let { it < 0 || it == out.length - 1 }
            ) {
                out = out.substring(1, out.length - 1).trim()
            }
        }
        return out
    }

    private val LIST_MARKER = Regex("""^\s*(?:[-*•]|[0-9\u09E6-\u09EF]{1,2}[.)])\s*""")

    /** One reply per line, without numbering or bullets. */
    fun replies(output: String, limit: Int = 3): List<String> = output.lines()
        .map { it.replace(LIST_MARKER, "").trim().removeSurrounding("\"") }
        .filter { it.isNotEmpty() && !it.startsWith("```") }
        .take(limit)
}

/** Offline word list in most-frequent-first order with fast prefix and typo lookup. */
class FrequencyDictionary(words: List<String>) {
    private val byRank: List<String> = words.filter { it.isNotBlank() }.distinct()
    private val sorted: List<String> = byRank.sorted()
    private val rank: Map<String, Int> = HashMap<String, Int>(byRank.size * 2).also { map ->
        byRank.forEachIndexed { index, word -> map[word] = index }
    }

    val size: Int get() = byRank.size

    fun contains(word: String): Boolean = word in rank || word.lowercase() in rank

    /** Most frequent words that start with [prefix] (excluding the prefix itself). */
    fun complete(prefix: String, limit: Int = 3): List<String> {
        val key = prefix.lowercase()
        if (key.isEmpty() || limit <= 0) return emptyList()
        var index = sorted.binarySearch(key).let { if (it >= 0) it + 1 else -it - 1 }
        val best = ArrayList<String>(limit + 1)
        while (index < sorted.size && sorted[index].startsWith(key)) {
            keepBest(best, sorted[index], limit)
            index++
        }
        return best.map { matchCase(prefix, it) }
    }

    /** Frequent words one edit away from an unknown [word] (suggested, never auto-applied). */
    fun corrections(word: String, limit: Int = 2): List<String> {
        val key = word.lowercase()
        if (key.length < 3 || contains(key)) return emptyList()
        val out = ArrayList<String>(limit)
        for (candidate in byRank) {
            if (isOneEdit(key, candidate)) out.add(matchCase(word, candidate))
            if (out.size >= limit) break
        }
        return out
    }

    private fun keepBest(best: MutableList<String>, word: String, limit: Int) {
        val r = rank.getValue(word)
        var at = best.indexOfFirst { rank.getValue(it) > r }
        if (at < 0) at = best.size
        if (at < limit) {
            best.add(at, word)
            if (best.size > limit) best.removeAt(best.lastIndex)
        }
    }

    /** True for one insertion, deletion, substitution or adjacent swap. */
    private fun isOneEdit(a: String, b: String): Boolean {
        val diff = a.length - b.length
        if (diff > 1 || diff < -1 || a == b) return false
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        return when (diff) {
            1 -> a.regionMatches(i + 1, b, i, b.length - i)
            -1 -> a.regionMatches(i, b, i + 1, a.length - i)
            else -> a.regionMatches(i + 1, b, i + 1, a.length - i - 1) ||
                (i + 1 < a.length && a[i] == b[i + 1] && a[i + 1] == b[i] &&
                    a.regionMatches(i + 2, b, i + 2, a.length - i - 2))
        }
    }

    private fun matchCase(typed: String, word: String): String =
        if (typed.isNotEmpty() && typed[0].isUpperCase()) word.replaceFirstChar { it.uppercaseChar() } else word
}

/** Newest-first recent list stored as one string, so order survives restarts. */
object RecentList {
    fun push(current: List<String>, item: String, max: Int): List<String> =
        (listOf(item) + current).distinct().take(max)

    fun serialize(items: List<String>): String = items.joinToString("\n")

    fun parse(raw: String): List<String> = raw.split('\n').filter { it.isNotBlank() }
}

/** Expanded multi-language emoji catalog with EN / BN / HI keyword search. */
object EmojiCatalog {
    data class Entry(val emoji: String, val keywords: String)

    val SMILEYS = listOf(
        "😀", "😁", "😂", "🤣", "😊", "😇", "🙂", "😉",
        "😍", "🥰", "😘", "😋", "😎", "🤩", "🥳", "🤗",
        "🤔", "😅", "😌", "😬", "🤫", "🤭", "😏", "😔",
        "😢", "😭", "😡", "🤬", "🥺", "😳", "🤯", "😱",
        "😴", "🥱", "😷", "🤒", "🤕", "🤢", "😇", "🤠",
    )
    val HANDS = listOf(
        "👍", "👎", "👏", "🙏", "🙌", "🤝", "👋", "✌️",
        "🤞", "👌", "🤌", "💪", "☝️", "👉", "👈", "🫶",
        "✍️", "🤟", "🤙", "👊", "✊", "🫡", "🤗", "🙋",
        "💅", "🤲", "🫶", "👆", "👇", "🖐️", "✋", "👏",
    )
    val HEARTS = listOf(
        "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
        "💔", "❤️‍🔥", "💕", "💖", "💗", "💯", "✨", "⭐",
        "🔥", "🎉", "🎊", "🎂", "🌹", "🌸", "🌺", "🦋",
        "☀️", "🌙", "🌈", "⚡", "💥", "💫", "👑", "💎",
    )
    val FOOD = listOf(
        "☕", "🍵", "🥤", "🧃", "🍕", "🍔", "🍟", "🌭",
        "🍛", "🍚", "🍜", "🍝", "🍲", "🥗", "🥪", "🍰",
        "🧁", "🍫", "🍪", "🍩", "🍦", "🍎", "🥭", "🍌",
        "🍇", "🍓", "🍉", "🥑", "🍋", "🌶️", "🧂", "🍯",
    )
    val OBJECTS = listOf(
        "📱", "💻", "⌨️", "🖥️", "📚", "📝", "💰", "💳",
        "⏰", "📅", "📞", "📧", "🔒", "🔑", "📷", "🎥",
        "🎵", "🎧", "🎮", "⚽", "🏏", "🏆", "🎯", "🎁",
        "🚗", "🚕", "🚆", "✈️", "🏠", "🏢", "🏥", "🌧️",
        "✅", "❌", "⚠️", "🚀", "💡", "🛠️", "📌", "🔔",
    )
    val KAOMOJI = listOf(
        "¯\\_(ツ)_/¯", "(╯°□°）╯", "(•‿•)", "(≧▽≦)",
        "(¬‿¬)", "(づ｡◕‿‿◕｡)づ", "ಥ_ಥ", "(☞ﾟヮﾟ)☞",
        "( ͡° ͜ʖ ͡°)", "ʕ•ᴥ•ʔ", "(T_T)", "(^_~)",
        "(*^‿^*)", "(>_<)", "(o_o)", "(-_-)",
        "৳", "₹", "€", "£", "¥", "→", "←", "↑", "↓",
        "★", "☆", "✓", "✗", "°", "±", "×", "÷", "∞", "≈", "•", "—",
    )

    private val SEARCH_INDEX = listOf(
        Entry("😀", "happy smile grinning laugh হাসি খুশি खुश"),
        Entry("😂", "laugh funny lol haha cry হাসি মজা हंसी"),
        Entry("🤣", "rofl laugh funny haha হাসি"),
        Entry("😊", "happy smile cute warm খুশি ভালো खुश"),
        Entry("😍", "love heart eyes crush ভালোবাসা प्यार"),
        Entry("🥰", "love cute hearts ভালোবাসা"),
        Entry("😎", "cool sunglasses swag স্টাইল"),
        Entry("🥳", "party celebrate birthday congrats উৎসব অভিনন্দন बधाई"),
        Entry("🤔", "think hmm question ভাবা চিন্তা"),
        Entry("😅", "nervous sweat laugh"),
        Entry("😢", "sad cry tear দুঃখ কান্না दुख"),
        Entry("😭", "cry sob sad কান্না"),
        Entry("😡", "angry mad রাগ गुस्सा"),
        Entry("🥺", "please cute miss puppy"),
        Entry("😴", "sleep tired night ঘুম नींद"),
        Entry("😷", "sick mask covid অসুস্থ"),
        Entry("👍", "ok okay good yes done thumbs up ঠিক ভালো अच्छा"),
        Entry("👎", "no bad thumbs down খারাপ"),
        Entry("👏", "clap congrats applause তালি"),
        Entry("🙏", "thanks thank please namaste pray ধন্যবাদ নমস্কার धन्यवाद शुक्रिया नमस्ते"),
        Entry("🤝", "handshake deal agree"),
        Entry("👋", "hi hello bye wave"),
        Entry("✌️", "peace victory"),
        Entry("💪", "strong power gym শক্তি"),
        Entry("🫶", "love heart hands ভালোবাসা"),
        Entry("❤️", "love heart red ভালোবাসি ভালোবাসা प्यार"),
        Entry("💔", "broken heart sad"),
        Entry("💯", "100 perfect hundred"),
        Entry("✨", "sparkle shine magic glow"),
        Entry("⭐", "star best"),
        Entry("🔥", "fire hot awesome great দারুণ আগুন बढ़िया"),
        Entry("🎉", "party congrats celebrate অভিনন্দন बधाई"),
        Entry("🎂", "cake birthday জন্মদিন जन्मदिन"),
        Entry("🌹", "rose flower love ফুল গোলাপ"),
        Entry("☀️", "sun morning bright সকাল রোদ सुबह"),
        Entry("🌙", "moon night রাত রাত্রি चांद रात"),
        Entry("⚡", "fast power lightning"),
        Entry("☕", "coffee tea chai morning কফি চা चाय"),
        Entry("🍵", "tea green chai চা चाय"),
        Entry("🍕", "pizza food খাবার"),
        Entry("🍔", "burger food খাবার"),
        Entry("🍛", "curry rice biryani food ভাত খাবার खाना"),
        Entry("🍚", "rice bhat food ভাত"),
        Entry("🍰", "cake sweet dessert মিষ্টি"),
        Entry("🥭", "mango fruit আম आम"),
        Entry("📱", "phone mobile call ফোন মোবাইল फोन"),
        Entry("💻", "laptop code work office ল্যাপটপ কাজ"),
        Entry("⌨️", "keyboard typing কিবোর্ড"),
        Entry("📚", "book study school বই পড়াশোনা"),
        Entry("💰", "money taka rupee cash টাকা পয়সা पैसा"),
        Entry("⏰", "alarm time clock সময়"),
        Entry("📞", "call phone ring ফোন কল"),
        Entry("📷", "camera photo pic ছবি ফটো"),
        Entry("🎵", "music song গান"),
        Entry("🏏", "cricket game sport খেলা ক্রিকেট"),
        Entry("⚽", "football game sport খেলা"),
        Entry("🚗", "car drive travel গাড়ি"),
        Entry("🚆", "train travel ট্রেন"),
        Entry("✈️", "flight plane travel বিমান"),
        Entry("🏠", "home house বাড়ি ঘর घर"),
        Entry("🌧️", "rain weather বৃষ্টি बारिश"),
        Entry("✅", "done yes check ok ঠিক"),
        Entry("❌", "no wrong cancel না"),
        Entry("🚀", "rocket launch fast"),
        Entry("💡", "idea light tip"),
        Entry("📌", "pin important note"),
        Entry("🔔", "bell alert notify"),
    )

    fun search(query: String): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return SMILEYS.distinct().take(40)
        return SEARCH_INDEX.filter { it.keywords.lowercase().contains(q) || it.emoji == q }
            .map { it.emoji }
            .distinct()
    }
}
