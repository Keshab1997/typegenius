import com.keshabstudios.typegenius.VoiceDictation
import com.keshabstudios.typegenius.AiReplace
import com.keshabstudios.typegenius.AiText
import com.keshabstudios.typegenius.EmojiCatalog
import com.keshabstudios.typegenius.SpellDiff
import com.keshabstudios.typegenius.FrequencyDictionary
import com.keshabstudios.typegenius.RecentList
import com.keshabstudios.typegenius.SmartUtilitiesEngine
import com.keshabstudios.typegenius.SuggestionCorpus
import com.keshabstudios.typegenius.Transliteration

private fun check(cond: Boolean, msg: String) {
    if (!cond) error("FAIL: $msg")
}

fun main() {
    // 1. Inline calculator
    check(SmartUtilitiesEngine.evaluateInlineCalc("25*4=") == "100", "25*4=")
    check(SmartUtilitiesEngine.evaluateInlineCalc("100/4=") == "25", "100/4=")
    check(SmartUtilitiesEngine.evaluateInlineCalc("12+8*2=") == "28", "precedence 12+8*2=")
    check(SmartUtilitiesEngine.evaluateInlineCalc("(12+8)*2=") == "40", "parens (12+8)*2=")
    check(SmartUtilitiesEngine.evaluateInlineCalc("10/0=") == null, "div by zero must return null")
    check(SmartUtilitiesEngine.evaluateInlineCalc("hello=") == null, "non-math must return null")

    // 2. Date/time shortcuts (EN / BN / HI)
    check(SmartUtilitiesEngine.dateTimeShortcut("today")?.contains("202") == true, "today")
    check(!SmartUtilitiesEngine.dateTimeShortcut("আজ").isNullOrBlank(), "BN আজ")
    check(!SmartUtilitiesEngine.dateTimeShortcut("आज").isNullOrBlank(), "HI आज")
    check(!SmartUtilitiesEngine.dateTimeShortcut("now").isNullOrBlank(), "now")
    check(!SmartUtilitiesEngine.dateTimeShortcut("সময়").isNullOrBlank(), "BN সময়")
    check(!SmartUtilitiesEngine.dateTimeShortcut("समय").isNullOrBlank(), "HI समय")
    check(SmartUtilitiesEngine.dateTimeShortcut("samay") != null, "samay")

    // 3. Transient OTP detector
    check(SmartUtilitiesEngine.detectOtp("Your OTP is 482910. Do not share.") == "482910", "OTP 6-digit")
    check(SmartUtilitiesEngine.detectOtp("G-938421 is your verification code") == "938421", "G-OTP")
    check(SmartUtilitiesEngine.detectOtp("Meet me at 2026 in Bardhaman") == null, "non-OTP year")
    check(SmartUtilitiesEngine.detectOtp("Call 9876543210 tomorrow") == null, "phone != OTP")

    // 4. Smart clipboard tagging & expiry
    check(SmartUtilitiesEngine.classifyClip("https://github.com/Keshab1997") == SmartUtilitiesEngine.ClipTag.URL, "URL")
    check(SmartUtilitiesEngine.classifyClip("hello@example.com") == SmartUtilitiesEngine.ClipTag.EMAIL, "EMAIL")
    check(SmartUtilitiesEngine.classifyClip("keshab@okaxis") == SmartUtilitiesEngine.ClipTag.UPI, "UPI")
    check(SmartUtilitiesEngine.classifyClip("+91 9876543210") == SmartUtilitiesEngine.ClipTag.PHONE, "PHONE")
    check(SmartUtilitiesEngine.classifyClip("Random note") == SmartUtilitiesEngine.ClipTag.TEXT, "TEXT")
    val kept = SmartUtilitiesEngine.pruneExpiredClips(
        clips = listOf("fresh", "old", "pinned-old"),
        timestamps = mapOf("fresh" to 10_000_000L, "old" to 1_000L, "pinned-old" to 1_000L),
        pinned = setOf("pinned-old"),
        expiryHours = 1,
        nowMs = 10_000_000L + 60_000L,
    )
    check(kept == listOf("fresh", "pinned-old"), "expiry pruned old only: $kept")

    // 5. Voice punctuation commands (EN / BN / HI)
    check(SmartUtilitiesEngine.applyVoicePunctuation("hello comma how are you question mark") == "hello, how are you?", "EN voice punct")
    check(SmartUtilitiesEngine.applyVoicePunctuation("আমি ভালো আছি দাড়ি") == "আমি ভালো আছি।", "BN voice dari")
    check(SmartUtilitiesEngine.applyVoicePunctuation("मैं ठीक हूँ पूर्णविराम") == "मैं ठीक हूँ।", "HI voice purnaviram")

    // 6. Emoji & Kaomoji catalog + EN/BN/HI search
    check(EmojiCatalog.KAOMOJI.isNotEmpty(), "kaomoji present")
    check(EmojiCatalog.search("চা").contains("☕"), "BN চা")
    check(EmojiCatalog.search("ধন্যবাদ").contains("🙏"), "BN ধন্যবাদ")
    check(EmojiCatalog.search("खुश").isNotEmpty(), "HI खुश")

    // 7. Transliteration & Hindi bigrams
    check(Transliteration.convert("namaste", "hi") == "नमस्ते", "HI namaste")
    check(Transliteration.convert("chai", "hi") == "चाय", "HI chai")
    val hiNext = SuggestionCorpus.suggest("मैं", "hi", emptyList())
    check(hiNext.contains("ठीक"), "HI bigram मैं -> ठीक: $hiNext")
    val hiCands = Transliteration.candidates("nam", "hi")
    check(hiCands.size >= 2, "HI candidates: $hiCands")

    // 8. Voice dictation: spacing and recovery
    check(VoiceDictation.join("", "hello", "en") == "Hello", "voice capital")
    check(VoiceDictation.join("আমি", "ভালো আছি", "bn") == " ভালো আছি", "voice spacing")
    check(VoiceDictation.join("আছি", "দাড়ি", "bn") == "।", "voice dari attaches")
    check(VoiceDictation.onError(7, true, 0, 0) == VoiceDictation.Action.LISTEN_AGAIN, "silence restarts")
    check(VoiceDictation.onError(7, true, 2, 0) == VoiceDictation.Action.PAUSE, "long silence pauses")
    check(VoiceDictation.onError(12, true, 0, 0) == VoiceDictation.Action.NEXT_ENGINE, "language falls back")
    check(VoiceDictation.onError(2, false, 0, 0) == VoiceDictation.Action.FAIL, "network fails")

    // 9. Offline dictionary and ordered recents
    val dict = FrequencyDictionary(listOf("the", "this", "that", "there", "thank", "আমি", "আমার"))
    check(dict.complete("th", 2) == listOf("the", "this"), "dict rank: ${dict.complete("th", 2)}")
    check(dict.complete("Tha", 1) == listOf("That"), "dict case")
    check(dict.complete("আম", 2) == listOf("আমি", "আমার"), "dict bn")
    check(dict.corrections("thier").isEmpty(), "two edits ignored")
    check(dict.corrections("thsi") == listOf("this"), "adjacent swap")
    check(dict.corrections("that").isEmpty(), "known word untouched")
    val recents = RecentList.push(listOf("b", "a"), "a", 2)
    check(RecentList.parse(RecentList.serialize(recents)) == listOf("a", "b"), "recent order: $recents")

    // 10. Spoken Bengali / Hindi punctuation, whole words only
    fun punct(text: String) = SmartUtilitiesEngine.applyVoicePunctuation(text)
    check(punct("হ্যাঁ কমা আমি আসছি দাঁড়ি") == "হ্যাঁ, আমি আসছি।", "BN comma: ${punct("হ্যাঁ কমা আমি আসছি দাঁড়ি")}")
    check(punct("কেমন আছো প্রশ্নবোধক চিহ্ন") == "কেমন আছো?", "BN question")
    check(punct("বাহ বিস্ময়সূচক চিহ্ন") == "বাহ!", "BN exclamation")
    check(punct("এক নতুন লাইন দুই") == "এক\nদুই", "BN newline")
    check(punct("দাম কমান") == "দাম কমান", "partial word untouched")
    check(punct("क्या प्रश्नवाचक चिह्न") == "क्या?", "HI question")

    // 11. Spelling diff
    val before = "আমি আজ বারি জাব না, কারন"
    val after = "আমি আজ বাড়ি যাব না, কারণ।"
    val parts = SpellDiff.diff(before, after)
    val changes = parts.filter { it.changed }.map { it.old to it.new }
    check(changes == listOf("বারি" to "বাড়ি", "জাব" to "যাব", "কারন" to "কারণ।"), "spell changes: $changes")
    check(SpellDiff.result(parts, emptySet()) == after, "spell apply")
    check(SpellDiff.result(parts, parts.indices.toSet()) == before, "spell reject all")
    check(SpellDiff.diff("করে ছি", "করেছি").filter { it.changed }.size == 1, "joined word is one change")
    check(SpellDiff.diff("ঠিক আছে", "ঠিক আছে").none { it.changed }, "no change")

    // 12. AI Insert replaces the sent line
    check(AiReplace.tail("hi\nami kal asbo  ", "ami kal asbo") == "ami kal asbo  ", "ai tail")
    check(AiReplace.tail("ami kal asbo na", "ami kal asbo") == null, "ai changed text")
    check(AiReplace.tail("abc", "") == null, "ai empty source")

    // 13. AI answer handling
    check(AiText.maxTokens(10) == 512 && AiText.maxTokens(2000) == 4096, "ai tokens")
    check(AiText.clean("\"ভালো আছি\"", "ভালো আছি") == "ভালো আছি", "ai quotes")
    check(AiText.clean("```\nhello\n```", "x") == "hello", "ai fence")
    check(AiText.clean("\"a\" and \"b\"", "x") == "\"a\" and \"b\"", "ai inner quotes kept")
    check(AiText.replies("1. হ্যাঁ\n\n২) না\n- পরে\nextra") == listOf("হ্যাঁ", "না", "পরে"), "ai replies")

    println("PURE_IME_CHECK=OK")
}
