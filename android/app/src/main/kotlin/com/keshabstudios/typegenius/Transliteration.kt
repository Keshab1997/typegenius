package com.keshabstudios.typegenius

/**
 * Romanised typing -> native script for Bengali and Hindi, mirroring
 * `lib/core/input/transliteration.dart`: common-word dictionary first,
 * then a syllable-wise phonetic fallback. Full-sentence translation
 * (e.g. "ami aj office jabo na" -> "আমি আজ অফিসে যেতে পারব না।") is the
 * AI Magic Translate action's job via AI Key Hub — not this file's.
 */
object Transliteration {

    fun convert(word: String, language: String): String {
        val lower = word.lowercase()
        return when (language) {
            "bn" -> bengaliWords[lower] ?: phonetic(lower, BN_CONS, BN_VOWELS, BN_INDEP)
            "hi" -> hindiWords[lower] ?: phonetic(lower, HI_CONS, HI_VOWELS, HI_INDEP)
            else -> word
        }
    }

    private fun phonetic(
        word: String,
        consonants: Map<String, String>,
        vowelSigns: Map<String, String>,
        independent: Map<String, String>,
    ): String {
        val consKeys = consonants.keys.sortedByDescending { it.length }
        val vowelKeys = vowelSigns.keys.sortedByDescending { it.length }
        fun match(rest: String, keys: List<String>): String? =
            keys.firstOrNull { rest.startsWith(it) }

        val out = StringBuilder()
        var i = 0
        var emitted = false
        while (i < word.length) {
            val rest = word.substring(i)
            val vKey = match(rest, vowelKeys)
            val cKey = match(rest, consKeys)
            if (!emitted && vKey != null && (cKey == null || vKey.length > cKey.length)) {
                out.append(independent[vKey] ?: "")
                i += vKey.length
                emitted = true
                continue
            }
            if (cKey != null) {
                out.append(consonants[cKey])
                i += cKey.length
                val sign = match(word.substring(i), vowelKeys)
                if (sign != null) {
                    out.append(vowelSigns[sign])
                    i += sign.length
                }
                emitted = true
                continue
            }
            if (vKey != null) {
                out.append(vowelSigns[vKey])
                i += vKey.length
                emitted = true
                continue
            }
            out.append(word[i])
            i++
        }
        return out.toString()
    }

    private val BN_CONS = mapOf(
        "kh" to "খ", "gh" to "ঘ", "ng" to "ঙ", "ch" to "চ", "jh" to "ঝ",
        "th" to "থ", "dh" to "ধ", "ph" to "ফ", "bh" to "ভ", "sh" to "শ",
        "k" to "ক", "g" to "গ", "j" to "জ", "t" to "ত", "d" to "দ",
        "n" to "ন", "p" to "প", "b" to "ব", "m" to "ম", "y" to "ইয়",
        "r" to "র", "l" to "ল", "s" to "স", "h" to "হ", "w" to "ওয়",
        "f" to "ফ", "z" to "জ", "v" to "ভ",
    )
    private val BN_VOWELS = mapOf(
        "aa" to "া", "ai" to "ৈ", "ou" to "ৌ", "ee" to "ী", "oo" to "ূ",
        "a" to "", "i" to "ি", "u" to "ু", "e" to "ে", "o" to "ো",
    )
    private val BN_INDEP = mapOf(
        "aa" to "আ", "ai" to "ঐ", "ou" to "ঔ", "ee" to "ঈ", "oo" to "উ",
        "a" to "আ", "i" to "ই", "u" to "উ", "e" to "এ", "o" to "ও",
    )
    private val bengaliWords = mapOf(
        "ami" to "আমি", "tumi" to "তুমি", "apni" to "আপনি", "se" to "সে",
        "amra" to "আমরা", "bhalo" to "ভালো", "valo" to "ভালো",
        "kemon" to "কেমন", "achi" to "আছি", "achhi" to "আছি",
        "aj" to "আজ", "aajke" to "আজকে", "kal" to "কাল", "kalker" to "কালকের",
        "ekhon" to "এখন", "office" to "অফিস",
        "jabo" to "যাব", "jabe" to "যাবে", "jav" to "যাব",
        "na" to "না", "naa" to "না", "ha" to "হ্যাঁ", "hyan" to "হ্যাঁ", "hmm" to "হুম",
        "dhonnobad" to "ধন্যবাদ", "thank" to "ধন্যবাদ", "please" to "অনুগ্রহ করে",
        "dhaka" to "ঢাকা", "kolkata" to "কলকাতা", "bari" to "বাড়ি", "ghar" to "ঘর",
        "bhat" to "ভাত", "khabar" to "খাবার", "pani" to "পানি", "khela" to "খেলা",
        "kaj" to "কাজ", "porashona" to "পড়াশোনা", "school" to "স্কুল",
        "bondhu" to "বন্ধু", "maa" to "মা", "baba" to "বাবা", "bhai" to "ভাই",
        "bon" to "বোন", "sokal" to "সকাল", "dupur" to "দুপুর", "bikel" to "বিকেল",
        "rat" to "রাত", "agami" to "আগামী", "pore" to "পরে", "age" to "আগে",
        "ek" to "এক", "dui" to "দুই", "tin" to "তিন", "char" to "চার",
        "aschi" to "আসছি", "jacchi" to "যাচ্ছি", "jacchu" to "যাচ্ছি", "khabo" to "খাবো",
        "korbo" to "করবো", "hobe" to "হবে", "holo" to "হলো",
        "mone" to "মনে", "hoy" to "হয়", "joto" to "যত", "toto" to "তত",
        "chinta" to "চিন্তা", "valobashi" to "ভালোবাসি", "sustho" to "সুস্থ",
        "osukh" to "অসুখ",
    )

    private val HI_CONS = mapOf(
        "kh" to "ख", "gh" to "घ", "ng" to "ङ", "ch" to "च", "jh" to "झ",
        "th" to "थ", "dh" to "ध", "ph" to "फ", "bh" to "भ", "sh" to "श",
        "k" to "क", "g" to "ग", "j" to "ज", "t" to "त", "d" to "द",
        "n" to "न", "p" to "प", "b" to "ब", "m" to "म", "y" to "य",
        "r" to "र", "l" to "ल", "s" to "स", "h" to "ह", "w" to "व",
        "f" to "फ", "z" to "ज", "v" to "व", "x" to "क्स",
    )
    private val HI_VOWELS = mapOf(
        "aa" to "ा", "ai" to "ै", "ou" to "ौ", "ee" to "ी", "oo" to "ू",
        "a" to "", "i" to "ि", "u" to "ु", "e" to "े", "o" to "ो",
    )
    private val HI_INDEP = mapOf(
        "aa" to "आ", "ai" to "ऐ", "ou" to "औ", "ee" to "ई", "oo" to "ऊ",
        "a" to "अ", "i" to "इ", "u" to "उ", "e" to "ए", "o" to "ओ",
    )
    private val hindiWords = mapOf(
        "main" to "मैं", "mai" to "मैं", "tum" to "तुम", "aap" to "आप",
        "woh" to "वह", "hum" to "हम", "kaise" to "कैसे", "ho" to "हो",
        "hun" to "हूँ", "hu" to "हूँ", "hoon" to "हूँ", "theek" to "ठीक",
        "achha" to "अच्छा", "accha" to "अच्छा", "bahut" to "बहुत",
        "aaj" to "आज", "kal" to "कल", "abhi" to "अभी", "office" to "ऑफ़िस",
        "nahi" to "नहीं", "nahin" to "नहीं",
        "jaunga" to "जाऊँगा", "jaungi" to "जाऊँगी", "jaaunga" to "जाऊँगा",
        "ghar" to "घर", "khana" to "खाना", "pani" to "पानी", "paani" to "पानी",
        "dhanyavaad" to "धन्यवाद", "shukriya" to "शुक्रिया",
        "haan" to "हाँ", "han" to "हाँ", "kripya" to "कृपया", "dost" to "दोस्त",
        "maa" to "माँ", "papa" to "पापा", "bhai" to "भाई",
        "subah" to "सुबह", "shaam" to "शाम", "raat" to "रात",
        "school" to "स्कूल", "kaam" to "काम", "padhai" to "पढ़ाई", "khel" to "खेल",
        "kya" to "क्या", "kyun" to "क्यों", "kab" to "कब", "kahan" to "कहाँ",
        "liye" to "लिए", "mein" to "में", "se" to "से", "ko" to "को",
        "aaya" to "आया", "aayi" to "आई", "gaya" to "गया", "gayi" to "गई",
        "karunga" to "करूँगा", "karenge" to "करेंगे", "sakte" to "सकते",
        "ek" to "एक", "do" to "दो", "teen" to "तीन", "chaar" to "चार",
    )
}

/** On-device corpus for prefix completion, next-word discovery, emoji discovery & Levenshtein autocorrect. */
object SuggestionCorpus {
    private val EN = listOf(
        "the", "be", "to", "of", "and", "in", "that", "it", "was", "for",
        "on", "are", "with", "they", "at", "this", "have", "from", "one",
        "but", "not", "what", "all", "were", "when", "your", "can", "there",
        "how", "their", "will", "about", "out", "many", "then", "them",
        "these", "some", "would", "make", "like", "into", "time", "has",
        "look", "two", "more", "go", "see", "no", "way", "could", "people",
        "my", "than", "first", "been", "call", "who", "now", "find", "long",
        "down", "day", "did", "get", "come", "made", "may", "part", "thank",
        "thanks", "you", "hello", "hey", "hi", "please", "sorry", "okay", "ok",
        "yes", "yeah", "nope", "sure", "tomorrow", "today", "tonight", "yesterday",
        "meeting", "office", "work", "working", "home", "later", "soon", "really",
        "good", "great", "awesome", "amazing", "nice", "fine", "well", "better",
        "best", "morning", "afternoon", "evening", "night", "because", "before",
        "after", "again", "always", "never", "maybe", "happy", "love", "miss",
        "need", "want", "know", "think", "feel", "tell", "talk", "text", "send",
        "sent", "check", "update", "project", "file", "link", "video", "photo",
        "image", "phone", "number", "address", "email", "message", "app", "help",
        "done", "ready", "busy", "free", "wait", "waiting", "coming", "going",
        "leaving", "arrived", "here", "where", "why", "which", "who", "whose",
        "much", "very", "just", "only", "also", "still", "already", "almost",
        "food", "lunch", "dinner", "breakfast", "coffee", "tea", "water",
        "friend", "family", "brother", "sister", "mother", "father", "school",
        "college", "money", "price", "buy", "order", "share", "open", "close",
        "start", "stop", "save", "delete", "change", "new", "old", "right",
        "left", "wrong", "true", "false", "funny", "laugh", "haha", "cool",
        "fire", "party", "congrats", "congratulations", "birthday", "welcome",
        "problem", "question", "answer", "reply", "minute", "minutes",
        "hour", "hours", "week", "month", "year", "weather", "rain", "sleep",
    )
    private val BN = listOf(
        "আমি", "তুমি", "আপনি", "আমরা", "তোমরা", "তারা", "সে", "ভালো", "আছি",
        "আছো", "আছেন", "কেমন", "আজ", "আজকে", "কাল", "কালকে", "এখন", "পরে",
        "আগে", "কাজ", "অফিস", "বাড়ি", "ঘর", "খাবার", "ভাত", "পানি", "জল",
        "চা", "কফি", "বন্ধু", "মা", "বাবা", "ভাই", "বোন", "দাদা", "দিদি",
        "সকাল", "দুপুর", "বিকেল", "সন্ধ্যা", "রাত", "ধন্যবাদ", "হ্যাঁ", "না",
        "আসছি", "যাচ্ছি", "খাবো", "করবো", "বলবো", "দেখবো", "হবে", "হয়েছে",
        "হলো", "মনে", "হয়", "স্কুল", "কলেজ", "পড়াশোনা", "খেলা", "আগামী",
        "ভালোবাসি", "শুভ", "রাত্রি", "জন্মদিন", "অভিনন্দন", "দরকার",
        "সময়", "কোথায়", "কবে", "কেন", "কি", "কী", "কথা", "ফোন", "মেসেজ",
        "ঠিক", "আছে", "সুন্দর", "দারুণ", "একটু", "অনেক", "সবাই", "কলকাতা",
        "ঢাকা",
    )
    private val HI = listOf(
        "मैं", "तुम", "आप", "हम", "वह", "वे", "अच्छा", "बढ़िया", "ठीक",
        "कैसे", "हो", "हैं", "हूँ", "आज", "कल", "अभी", "बाद", "पहले", "ऑफ़िस",
        "घर", "खाना", "पानी", "चाय", "कॉफ़ी", "धन्यवाद", "शुक्रिया", "हाँ",
        "नहीं", "दोस्त", "भाई", "बहन", "माँ", "पापा", "काम", "पढ़ाई", "स्कूल",
        "कॉलेज", "सुबह", "दोपहर", "शाम", "रात", "क्या", "क्यों", "कब", "कहाँ",
        "कौन", "लिए", "में", "से", "को", "का", "की", "के", "आया", "आई",
        "गया", "गई", "करूँगा", "करेंगे", "सकते", "बहुत", "थोड़ा", "सब", "शुभ",
        "प्रभात", "रात्रि", "बधाई", "जन्मदिन", "फ़ोन", "मैसेज", "बात", "समय",
        "मदद", "सही", "ज़रूर", "नमस्ते", "प्यार", "खुश",
    )
    private val BIGRAMS = mapOf(
        "i" to listOf("am", "will", "have", "think", "love"),
        "you" to listOf("are", "can", "have", "too"),
        "we" to listOf("are", "will", "can", "have"),
        "how" to listOf("are", "is", "was", "about"),
        "are" to listOf("you", "we", "they"),
        "thank" to listOf("you", "god"),
        "thanks" to listOf("a", "for", "bro"),
        "good" to listOf("morning", "night", "afternoon", "evening"),
        "have" to listOf("a", "you", "to"),
        "can" to listOf("you", "i", "we"),
        "where" to listOf("are", "is", "did"),
        "what" to listOf("is", "are", "about", "time"),
        "please" to listOf("send", "check", "let", "call"),
        "let" to listOf("me", "us", "know"),
        "see" to listOf("you", "tomorrow", "later"),
        "call" to listOf("me", "you", "later"),
        "on" to listOf("my", "the", "time"),
        "my" to listOf("phone", "home", "friend", "work"),
        "i'm" to listOf("coming", "going", "good", "busy"),
        "আমি" to listOf("ভালো", "আজ", "কাল", "এখন"),
        "তুমি" to listOf("কেমন", "কোথায়", "কবে"),
        "আপনি" to listOf("কেমন", "কবে", "কোথায়"),
        "কেমন" to listOf("আছো", "আছেন", "হলো"),
        "আজ" to listOf("কেমন", "সকালে", "অফিস", "রাত"),
        "শুভ" to listOf("সকাল", "রাত্রি", "জন্মদিন"),
        "मैं" to listOf("ठीक", "आज", "कल", "ऑफ़िस"),
        "तुम" to listOf("कैसे", "कब", "कहाँ"),
        "आप" to listOf("कैसे", "कब", "कहाँ"),
        "कैसे" to listOf("हो", "हैं", "हुआ"),
        "शुभ" to listOf("प्रभात", "रात्रि", "दिन"),
    )
    private val EMOJI_TRIGGERS = mapOf(
        "happy" to "😊", "smile" to "😊", "glad" to "😊", "খুশি" to "😊", "खुश" to "😊",
        "love" to "❤️", "heart" to "❤️", "ভালোবাসি" to "❤️", "प्यार" to "❤️",
        "thanks" to "🙏", "thank" to "🙏", "dhonnobad" to "🙏", "ধন্যবাদ" to "🙏",
        "shukriya" to "🙏", "शुक्रिया" to "🙏", "धन्यवाद" to "🙏", "नमस्ते" to "🙏",
        "ok" to "👍", "okay" to "👍", "sure" to "👍", "nice" to "👍", "good" to "👍",
        "great" to "🔥", "awesome" to "🔥", "fire" to "🔥", "দারুণ" to "🔥", "बढ़िया" to "🔥",
        "haha" to "😂", "funny" to "😂", "laugh" to "😂", "lol" to "😂",
        "sorry" to "😔", "sad" to "😔", "miss" to "🥺",
        "morning" to "☀️", "সকাল" to "☀️", "प्रभात" to "☀️",
        "night" to "🌙", "রাত" to "🌙", "রাত্রি" to "🌙", "रात्रि" to "🌙",
        "coffee" to "☕", "tea" to "☕", "cha" to "☕", "চা" to "☕", "चाय" to "☕",
        "call" to "📞", "phone" to "📞", "ফোন" to "📞",
        "party" to "🎉", "congrats" to "🎉", "birthday" to "🎂", "জন্মদিন" to "🎂", "जन्मदिन" to "🎂",
    )

    private val STARTERS_EN = listOf("I", "The", "Hi")
    private val STARTERS_BN = listOf("আমি", "কেমন", "আজ")
    private val STARTERS_HI = listOf("मैं", "कैसे", "आज")

    fun starters(language: String): List<String> = when (language) {
        "bn" -> STARTERS_BN
        "hi" -> STARTERS_HI
        else -> STARTERS_EN
    }

    /** Returns contextual next-word + emoji discoveries right after Space. */
    fun predictNext(previousWord: String, language: String): List<String> {
        val key = previousWord.trim().lowercase()
        if (key.isEmpty()) return starters(language)
        val out = mutableListOf<String>()
        fun add(c: String) {
            if (c.isNotBlank() && c !in out) out.add(c)
        }
        BIGRAMS[key]?.forEach { add(it) }
        EMOJI_TRIGGERS[key]?.let { if (out.size < 3) add(it) }
        if (out.isEmpty()) return starters(language)
        return out.take(3)
    }

    /** Places the primary (#1) candidate in the center slot (Gboard-style). */
    fun arrangeForStrip(candidates: List<String>): List<String?> = when (candidates.size) {
        0 -> listOf(null, null, null)
        1 -> listOf(null, candidates[0], null)
        2 -> listOf(candidates[1], candidates[0], null)
        else -> listOf(candidates[1], candidates[0], candidates[2])
    }

    /** True when a candidate is a standalone emoji discovery (append instead of replace). */
    fun isEmojiCandidate(text: String): Boolean {
        if (text.isEmpty() || text.length > 6) return false
        return text.any { ch ->
            ch.code > 0x2000 && Character.getType(ch) != Character.NON_SPACING_MARK.toInt() &&
                !isIndicLetter(ch)
        }
    }

    private fun isIndicLetter(ch: Char): Boolean {
        val code = ch.code
        return code in 0x0900..0x09FF // Devanagari + Bengali blocks
    }

    fun suggest(
        word: String,
        language: String,
        recentWords: List<String>,
        includeAutocorrect: Boolean = true,
    ): List<String> {
        val out = mutableListOf<String>()
        fun add(candidate: String) {
            if (candidate.isNotBlank() && candidate != word && candidate !in out) {
                out.add(candidate)
            }
        }
        val corpus = when (language) {
            "bn" -> BN
            "hi" -> HI
            else -> EN
        }
        if (word.isNotEmpty()) {
            val lower = word.lowercase()
            for (recent in recentWords) {
                if (recent.startsWith(word, ignoreCase = true)) add(recent)
            }
            // Rank exact next-word bigrams before generic prefix matches.
            BIGRAMS[lower]?.forEach { add(it) }
            // Surface a contextual emoji discovery when word matches a trigger.
            EMOJI_TRIGGERS[lower]?.let { if (out.size < 2) add(it) }
            for (candidate in corpus) {
                if (candidate.startsWith(word, ignoreCase = true)) add(candidate)
            }
            if (includeAutocorrect && out.size < 3 && word.length >= 3) {
                autocorrect(word, corpus)?.let { add(it) }
            }
            EMOJI_TRIGGERS[lower]?.let { if (out.size < 3) add(it) }
        }
        return out.take(3)
    }

    private fun autocorrect(word: String, corpus: List<String>): String? {
        if (corpus.any { it.equals(word, ignoreCase = true) }) return null
        val lower = word.lowercase()
        val threshold = if (word.length <= 4) 1 else 2
        var best: String? = null
        var bestDist = Int.MAX_VALUE
        for (candidate in corpus) {
            val c = candidate.lowercase()
            if (kotlin.math.abs(c.length - lower.length) > threshold) continue
            val d = levenshtein(lower, c)
            if (d < bestDist) {
                bestDist = d
                best = candidate
            }
        }
        return if (bestDist <= threshold) best else null
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val curr = IntArray(b.length + 1)
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost)
            }
            prev = curr
        }
        return prev[b.length]
    }
}
