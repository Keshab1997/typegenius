package com.keshabstudios.typegenius

/**
 * Gboard / Avro-grade Romanised transliteration -> native script for Bengali and Hindi,
 * mirroring `lib/core/input/transliteration.dart` with richer Bengali phonetic rules:
 * - Case-sensitive Avro retroflex/nasal/sibilant/vowel consonants (`T`->ট, `D`->ড, `N`->ণ, `S`->ষ, `R`->ড়, `O`->ও, `I`->ঈ, `U`->ঊ, `Z`->্য)
 * - Automatic conjuncts (যুক্তাক্ষর): `ksh`/`x`->ক্ষ, `gy`/`gg`->জ্ঞ, `r`+C->র্ (ref), C+`r`->্র (ra-phala), C+`Z`/`y`->্য (ja-phala), `t``->ৎ
 * - Multi-variant candidate list (`candidates()`) for Gboard-style 3-slot suggestion bar
 * - Expanded everyday West Bengal + Bangladesh Bengali lexicon & next-word bigrams
 */
object Transliteration {

    fun convert(word: String, language: String): String {
        if (word.isEmpty()) return word
        return when (language) {
            "bn" -> {
                val exact = bengaliVariants[word] ?: bengaliVariants[word.lowercase()]
                exact?.firstOrNull() ?: phoneticBengali(word)
            }
            "hi" -> hindiWords[word.lowercase()] ?: phonetic(word.lowercase(), HI_CONS, HI_VOWELS, HI_INDEP)
            else -> word
        }
    }

    /**
     * Returns ranked native-script candidates for the Gboard-style suggestion bar.
     * Index 0 is the primary conversion (center highlighted pill).
     */
    fun candidates(word: String, language: String): List<String> {
        if (word.isEmpty()) return emptyList()
        if (language == "hi") {
            val out = mutableListOf<String>()
            fun add(s: String) { if (s.isNotBlank() && s !in out) out.add(s) }
            add(convert(word, "hi"))
            val low = word.lowercase()
            if (out.size < 3 && low.length >= 2) {
                for ((roman, dev) in hindiWords) {
                    if (roman.startsWith(low) && roman != low) {
                        add(dev)
                        if (out.size >= 3) break
                    }
                }
            }
            if (out.size < 3) add(word)
            return out.take(3)
        }
        if (language != "bn") return listOf(word)

        val out = mutableListOf<String>()
        fun add(item: String) {
            if (item.isNotBlank() && item !in out) out.add(item)
        }

        val lower = word.lowercase()
        bengaliVariants[word]?.forEach(::add)
        bengaliVariants[lower]?.forEach(::add)

        // Always compute the live phonetic rule output as a fallback or variant.
        val ruleBased = phoneticBengali(word)
        add(ruleBased)

        // Soft alternate: strip trailing inherent `ো` if rule ended in `ো` (e.g. `করবো` <-> `করব`).
        if (ruleBased.endsWith("ো") && ruleBased.length >= 3) {
            add(ruleBased.dropLast(1))
        } else if (lower.endsWith("o") && lower.length >= 3 && !ruleBased.endsWith("ো")) {
            add(ruleBased + "ো")
        }

        // Prefix matches from common Bengali dictionary (when typing partial word e.g. `dhon` -> `ধন্যবাদ`).
        if (out.size < 3 && lower.length >= 2) {
            for ((roman, variants) in bengaliVariants) {
                if (roman.startsWith(lower) && roman != lower) {
                    add(variants.first())
                    if (out.size >= 3) break
                }
            }
        }
        return out.take(3)
    }

    /**
     * Avro-inspired syllable & conjunct phonetic converter for Bengali.
     * Preserves uppercase retroflex/vowel keys (`T`, `D`, `N`, `S`, `R`, `O`, `I`, `U`, `Z`, `G`, `Y`).
     */
    private fun phoneticBengali(raw: String): String {
        val word = raw.replace("`", "\u200D") // marker for khanda ta (t`)
        val out = StringBuilder()
        var i = 0
        var prevWasConsonant = false

        fun peek(offset: Int): Char = if (i + offset < word.length) word[i + offset] else '\u0000'
        fun starts(token: String): Boolean = word.startsWith(token, i)
        fun startsCI(token: String): Boolean = word.regionMatches(i, token, 0, token.length, ignoreCase = true)

        while (i < word.length) {
            val ch = word[i]

            // Punctuation / Bengali special marks
            when {
                ch == ':' -> {
                    out.append("ঃ")
                    prevWasConsonant = false
                    i++
                    continue
                }
                ch == '^' -> {
                    out.append("ঁ")
                    prevWasConsonant = false
                    i++
                    continue
                }
                ch == '~' -> {
                    out.append("্")
                    prevWasConsonant = false
                    i++
                    continue
                }
                starts("t\u200D") -> {
                    out.append("ৎ")
                    prevWasConsonant = false
                    i += 2
                    continue
                }
                starts("t`") -> {
                    out.append("ৎ")
                    prevWasConsonant = false
                    i += 2
                    continue
                }
                starts("rri") -> {
                    out.append(if (prevWasConsonant) "ৃ" else "ঋ")
                    prevWasConsonant = false
                    i += 3
                    continue
                }
                starts("ng") || starts("NG") -> {
                    val next = peek(2)
                    val isVowelNext = next.lowercaseChar() in VOWEL_CHARS
                    if (isVowelNext) {
                        out.append("ঙ")
                        prevWasConsonant = true
                    } else if (prevWasConsonant || out.isEmpty()) {
                        out.append("ঙ")
                        prevWasConsonant = true
                    } else {
                        out.append("ং")
                        prevWasConsonant = false
                    }
                    i += 2
                    continue
                }
                starts("Ng") -> {
                    out.append("ং")
                    prevWasConsonant = false
                    i += 2
                    continue
                }
                starts("ksh") || starts("Ksh") || starts("x") -> {
                    if (prevWasConsonant) out.append("্")
                    out.append("ক্ষ")
                    prevWasConsonant = true
                    i += if (ch == 'x') 1 else 3
                    continue
                }
                starts("chh") || starts("Chh") -> {
                    if (prevWasConsonant) out.append("্")
                    out.append("ছ")
                    prevWasConsonant = true
                    i += 3
                    continue
                }
                starts("Rh") -> {
                    if (prevWasConsonant) out.append("্")
                    out.append("ঢ়")
                    prevWasConsonant = true
                    i += 2
                    continue
                }
                starts("gy") -> {
                    if (prevWasConsonant) out.append("্")
                    out.append("জ্ঞ")
                    prevWasConsonant = true
                    i += 2
                    continue
                }
                starts("OI") || starts("oi") || starts("ai") -> {
                    out.append(if (prevWasConsonant) "ৈ" else "ঐ")
                    prevWasConsonant = false
                    i += 2
                    continue
                }
                starts("OU") || starts("ou") || starts("au") -> {
                    out.append(if (prevWasConsonant) "ৌ" else "ঔ")
                    prevWasConsonant = false
                    i += 2
                    continue
                }
                starts("ee") || starts("ii") -> {
                    out.append(if (prevWasConsonant) "ী" else "ঈ")
                    prevWasConsonant = false
                    i += 2
                    continue
                }
                starts("oo") || starts("uu") -> {
                    out.append(if (prevWasConsonant) "ূ" else "ঊ")
                    prevWasConsonant = false
                    i += 2
                    continue
                }
                starts("aa") -> {
                    out.append(if (prevWasConsonant) "া" else "আ")
                    prevWasConsonant = false
                    i += 2
                    continue
                }
            }

            // Two-letter consonants (case-sensitive first, then lowercase)
            val c2Exact = BN_CONS_2_CASE[word.substring(i, minOf(i + 2, word.length))]
            if (c2Exact != null) {
                if (prevWasConsonant && word.substring(i, i + 2) != "NG") out.append("্")
                out.append(c2Exact)
                prevWasConsonant = true
                i += 2
                continue
            }
            val c2Lower = if (i + 2 <= word.length) BN_CONS_2_LOWER[word.substring(i, i + 2).lowercase()] else null
            if (c2Lower != null) {
                if (prevWasConsonant) out.append("্")
                out.append(c2Lower)
                prevWasConsonant = true
                i += 2
                continue
            }

            // Explicit ja-phala (`Z`)
            if (ch == 'Z') {
                if (prevWasConsonant) out.append("্য") else out.append("য")
                prevWasConsonant = true
                i++
                continue
            }

            // Single case-sensitive consonants (Avro: T=ট, D=ড, N=ণ, S=ষ, R=ড়, G=ঙ, Y=য়, C=ছ)
            val c1Exact = BN_CONS_1_CASE[ch]
            if (c1Exact != null) {
                if (prevWasConsonant) out.append("্")
                out.append(c1Exact)
                prevWasConsonant = true
                i++
                continue
            }

            // Single lowercase consonants
            val c1Lower = BN_CONS_1_LOWER[ch.lowercaseChar()]
            if (c1Lower != null) {
                if (prevWasConsonant) {
                    // Natural ja-phala (`ky` -> `ক্য`, `by` -> `ব্য`, `sy` -> `স্য`) vs ref/ra-phala (`kr` -> `ক্র`, `rk` -> `র্ক`).
                    if (ch.lowercaseChar() == 'y') {
                        out.append("্য")
                        prevWasConsonant = true
                        i++
                        continue
                    }
                    if (ch.lowercaseChar() == 'w') {
                        out.append("্ব")
                        prevWasConsonant = true
                        i++
                        continue
                    }
                    out.append("্")
                }
                out.append(c1Lower)
                prevWasConsonant = true
                i++
                continue
            }

            // Case-sensitive vowels (Avro: I=ঈ, U=ঊ, O=ও)
            val vExact = BN_VOWELS_CASE[ch]
            if (vExact != null) {
                out.append(if (prevWasConsonant) vExact.first else vExact.second)
                prevWasConsonant = false
                i++
                continue
            }

            // Single lowercase vowels
            val lowCh = ch.lowercaseChar()
            if (lowCh in VOWEL_CHARS) {
                when (lowCh) {
                    'a' -> {
                        if (prevWasConsonant) {
                            // Medial 'a' in modern Bengali phonetic maps to `া` (aa-kar), except word-initial `অ`/`আ`.
                            out.append("া")
                        } else {
                            out.append(if (i == 0) "আ" else "আ")
                        }
                    }
                    'i' -> out.append(if (prevWasConsonant) "ি" else "ই")
                    'u' -> out.append(if (prevWasConsonant) "ু" else "উ")
                    'e' -> out.append(if (prevWasConsonant) "ে" else "এ")
                    'o' -> {
                        if (prevWasConsonant) {
                            // Word-final `o` becomes `ো` (e.g. `bhalo`->ভালো, `koro`->করো); medial `o` is inherent (e.g. `kemon`->কেমন).
                            val isWordEnd = (i == word.lastIndex)
                            if (isWordEnd) out.append("ো")
                        } else {
                            out.append("অ")
                        }
                    }
                }
                prevWasConsonant = false
                i++
                continue
            }

            // Bengali digits shortcut if typed with ASCII unchanged (user requested en_num by default).
            if (ch == '\u200D') {
                i++
                continue
            }
            out.append(ch)
            prevWasConsonant = false
            i++
        }
        return out.toString()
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

    private val VOWEL_CHARS = setOf('a', 'e', 'i', 'o', 'u')

    private val BN_CONS_2_CASE = mapOf(
        "Th" to "ঠ",
        "Dh" to "ঢ",
        "Sh" to "ষ",
        "Ch" to "ছ",
        "Kh" to "খ",
        "Gh" to "ঘ",
        "Jh" to "ঝ",
        "Ph" to "ফ",
        "Bh" to "ভ",
    )

    private val BN_CONS_2_LOWER = mapOf(
        "kh" to "খ", "gh" to "ঘ", "ch" to "চ", "jh" to "ঝ",
        "th" to "থ", "dh" to "ধ", "ph" to "ফ", "bh" to "ভ",
        "sh" to "শ",
    )

    private val BN_CONS_1_CASE = mapOf(
        'T' to "ট", 'D' to "ড", 'N' to "ণ", 'S' to "ষ",
        'R' to "ড়", 'G' to "ঙ", 'Y' to "য়", 'C' to "ছ",
    )

    private val BN_CONS_1_LOWER = mapOf(
        'k' to "ক", 'g' to "গ", 'c' to "চ", 'j' to "জ",
        't' to "ত", 'd' to "দ", 'n' to "ন", 'p' to "প",
        'b' to "ব", 'm' to "ম", 'y' to "ইয়", 'r' to "র",
        'l' to "ল", 's' to "স", 'h' to "হ", 'w' to "ও",
        'f' to "ফ", 'z' to "জ", 'v' to "ভ", 'q' to "ক",
    )

    private val BN_VOWELS_CASE = mapOf(
        'I' to ("ী" to "ঈ"),
        'U' to ("ূ" to "ঊ"),
        'O' to ("ো" to "ও"),
    )

    /** Curated everyday West Bengal + Bangladesh Bengali lexicon with ranked alternate spellings. */
    private val bengaliVariants: LinkedHashMap<String, List<String>> = linkedMapOf(
        // Pronouns
        "ami" to listOf("আমি"),
        "amar" to listOf("আমার", "আমাদের"),
        "amake" to listOf("আমাকে"),
        "amra" to listOf("আমরা"),
        "amader" to listOf("আমাদের"),
        "tumi" to listOf("তুমি"),
        "tomar" to listOf("তোমার", "তোমাদের"),
        "tomake" to listOf("তোমাকে"),
        "tomra" to listOf("তোমরা"),
        "tomader" to listOf("তোমাদের"),
        "tui" to listOf("তুই"),
        "tor" to listOf("তোর"),
        "toke" to listOf("তোকে"),
        "apni" to listOf("আপনি"),
        "apnar" to listOf("আপনার"),
        "apnake" to listOf("আপনাকে"),
        "apnara" to listOf("আপনারা"),
        "apnader" to listOf("আপনাদের"),
        "se" to listOf("সে", "সেই"),
        "she" to listOf("সে"),
        "shei" to listOf("সেই"),
        "tar" to listOf("তার", "তারা"),
        "take" to listOf("তাকে"),
        "tara" to listOf("তারা"),
        "tader" to listOf("তাদের"),
        "tini" to listOf("তিনি"),
        "e" to listOf("এ", "এই"),
        "ei" to listOf("এই"),
        "eta" to listOf("এটা", "এটি"),
        "ota" to listOf("ওটা", "ওটি"),
        "oi" to listOf("ওই"),
        "ora" to listOf("ওরা"),
        "oder" to listOf("ওদের"),
        "ke" to listOf("কে"),
        "kar" to listOf("কার"),
        "kake" to listOf("কাকে"),
        "keu" to listOf("কেউ"),
        "kauke" to listOf("কাউকে"),
        "nije" to listOf("নিজে"),
        "nijer" to listOf("নিজের"),
        // Core verbs & states
        "achi" to listOf("আছি"),
        "achhi" to listOf("আছি"),
        "acho" to listOf("আছো", "আছ"),
        "achho" to listOf("আছো", "আছ"),
        "achen" to listOf("আছেন"),
        "ache" to listOf("আছে"),
        "achhe" to listOf("আছে"),
        "chilo" to listOf("ছিল", "ছিলো"),
        "chhilo" to listOf("ছিল", "ছিলো"),
        "chilam" to listOf("ছিলাম"),
        "chilen" to listOf("ছিলেন"),
        "thaki" to listOf("থাকি"),
        "thako" to listOf("থাকো", "থাক"),
        "thakbe" to listOf("থাকবে"),
        "thakbo" to listOf("থাকবো", "থাকব"),
        "thake" to listOf("থাকে"),
        "koro" to listOf("করো", "কর", "করে"),
        "kor" to listOf("কর"),
        "kore" to listOf("করে"),
        "koreche" to listOf("করেছে"),
        "korechi" to listOf("করেছি"),
        "korecho" to listOf("করেছো", "করেছ"),
        "koren" to listOf("করেন"),
        "korbo" to listOf("করব", "করবো"),
        "korbe" to listOf("করবে"),
        "kori" to listOf("করি"),
        "korchi" to listOf("করছি"),
        "korcho" to listOf("করছো", "করছ"),
        "korche" to listOf("করছে"),
        "korte" to listOf("করতে"),
        "korle" to listOf("করলে"),
        "korlam" to listOf("করলাম"),
        "jabo" to listOf("যাব", "যাবো"),
        "jav" to listOf("যাব"),
        "jabe" to listOf("যাবে"),
        "jachi" to listOf("যাচ্ছি"),
        "jacchi" to listOf("যাচ্ছি"),
        "jacchu" to listOf("যাচ্ছি"),
        "jaccho" to listOf("যাচ্ছো", "যাচ্ছ"),
        "jacche" to listOf("যাচ্ছে"),
        "jete" to listOf("যেতে"),
        "gechi" to listOf("গেছি"),
        "geche" to listOf("গেছে"),
        "gelo" to listOf("গেল", "গেলো"),
        "gelam" to listOf("গেলাম"),
        "asbo" to listOf("আসব", "আসবো"),
        "asbe" to listOf("আসবে"),
        "aschi" to listOf("আসছি"),
        "asche" to listOf("আসছে"),
        "ashe" to listOf("আসে"),
        "eso" to listOf("এসো"),
        "aay" to listOf("আয়"),
        "elo" to listOf("এল", "এলো"),
        "eseche" to listOf("এসেছে"),
        "esechi" to listOf("এসেছি"),
        "aste" to listOf("আসতে"),
        "khabo" to listOf("খাব", "খাবো"),
        "khabe" to listOf("খাবে"),
        "khacchi" to listOf("খাচ্ছি"),
        "kheyecho" to listOf("খেয়েছো", "খেয়েছ"),
        "kheyechi" to listOf("খেয়েছি"),
        "khete" to listOf("খেতে"),
        "khelam" to listOf("খেলাম"),
        "bolbo" to listOf("বলব", "বলবো"),
        "bolbe" to listOf("বলবে"),
        "bolchi" to listOf("বলছি"),
        "bolcho" to listOf("বলছো"),
        "bolche" to listOf("বলছে"),
        "bolo" to listOf("বলো", "বল"),
        "bole" to listOf("বলে"),
        "boleche" to listOf("বলেছে"),
        "bolechi" to listOf("বলেছি"),
        "bolte" to listOf("বলতে"),
        "bollam" to listOf("বললাম"),
        "dekhbo" to listOf("দেখব", "দেখবো"),
        "dekhbe" to listOf("দেখবে"),
        "dekho" to listOf("দেখো", "দেখ"),
        "dekhi" to listOf("দেখি"),
        "dekhe" to listOf("দেখে"),
        "dekhechi" to listOf("দেখেছি"),
        "dekhte" to listOf("দেখতে"),
        "shuno" to listOf("শোনো", "শুনো"),
        "shun" to listOf("শোন"),
        "shune" to listOf("শুনে"),
        "shunte" to listOf("শুনতে"),
        "paro" to listOf("পারো", "পার"),
        "parbo" to listOf("পারব", "পারবো"),
        "parbe" to listOf("পারবে"),
        "pari" to listOf("পারি"),
        "pare" to listOf("পারে"),
        "parte" to listOf("পারতে"),
        "chai" to listOf("চাই"),
        "chao" to listOf("চাও"),
        "chay" to listOf("চায়"),
        "dao" to listOf("দাও"),
        "debo" to listOf("দেব", "দেবো"),
        "dibo" to listOf("দিব", "দেব"),
        "debe" to listOf("দেবে"),
        "dibe" to listOf("দিবে"),
        "dite" to listOf("দিতে"),
        "diye" to listOf("দিয়ে"),
        "di" to listOf("দিই"),
        "nao" to listOf("নাও"),
        "nebo" to listOf("নেব", "নেবো"),
        "nibo" to listOf("নিব", "নেব"),
        "niye" to listOf("নিয়ে"),
        "nite" to listOf("নিতে"),
        "jani" to listOf("জানি"),
        "jano" to listOf("জানো", "জান"),
        "jan" to listOf("জান"),
        "jane" to listOf("জানে"),
        "janina" to listOf("জানিনা", "জানি না"),
        "bujhi" to listOf("বুঝি"),
        "bujhe" to listOf("বুঝে"),
        "bujhechi" to listOf("বুঝেছি"),
        "bujhlam" to listOf("বুঝলাম"),
        "bujhte" to listOf("বুঝতে"),
        "hobe" to listOf("হবে"),
        "holo" to listOf("হলো", "হল"),
        "hoye" to listOf("হয়ে"),
        "hoyeche" to listOf("হয়েছে"),
        "hoyechi" to listOf("হয়েছি"),
        "hoy" to listOf("হয়"),
        "hoyto" to listOf("হয়তো"),
        "lagbe" to listOf("লাগবে"),
        "lagche" to listOf("লাগছে"),
        "lage" to listOf("লাগে"),
        "pabo" to listOf("পাব", "পাবো"),
        "pabe" to listOf("পাবে"),
        "peyechi" to listOf("পেয়েছি"),
        "pathiye" to listOf("পাঠিয়ে"),
        "pathao" to listOf("পাঠাও"),
        "pathabo" to listOf("পাঠাবো", "পাঠাব"),
        "likhchi" to listOf("লিখছি"),
        "likhe" to listOf("লিখে"),
        "likho" to listOf("লিখো"),
        "porchi" to listOf("পড়ছি"),
        "porte" to listOf("পড়তে"),
        "bhabchi" to listOf("ভাবছি"),
        "bhebe" to listOf("ভেবে"),
        // Everyday expressions & connectors
        "bhalo" to listOf("ভালো", "ভাল"),
        "valo" to listOf("ভালো", "ভাল"),
        "kharap" to listOf("খারাপ"),
        "kemon" to listOf("কেমন"),
        "keno" to listOf("কেন"),
        "kobe" to listOf("কবে"),
        "kothay" to listOf("কোথায়"),
        "kotha" to listOf("কথা"),
        "koto" to listOf("কত"),
        "karon" to listOf("কারণ"),
        "ki" to listOf("কি", "কী"),
        "kee" to listOf("কী"),
        "kichu" to listOf("কিছু"),
        "kintu" to listOf("কিন্তু"),
        "kono" to listOf("কোনো", "কোন"),
        "kon" to listOf("কোন"),
        "shob" to listOf("সব"),
        "sob" to listOf("সব"),
        "shobai" to listOf("সবাই"),
        "sobai" to listOf("সবাই"),
        "onek" to listOf("অনেক"),
        "ektu" to listOf("একটু"),
        "ekta" to listOf("একটা"),
        "ekhon" to listOf("এখন"),
        "akhon" to listOf("এখন"),
        "ekhono" to listOf("এখনো", "এখনও"),
        "tokhon" to listOf("তখন"),
        "jokhon" to listOf("যখন"),
        "tahole" to listOf("তাহলে"),
        "tarpor" to listOf("তারপর"),
        "pore" to listOf("পরে"),
        "age" to listOf("আগে"),
        "aage" to listOf("আগে"),
        "jodi" to listOf("যদি"),
        "tobu" to listOf("তবু"),
        "ar" to listOf("আর"),
        "aar" to listOf("আর"),
        "o" to listOf("ও"),
        "ebong" to listOf("এবং"),
        "ba" to listOf("বা"),
        "na" to listOf("না"),
        "naa" to listOf("না"),
        "ha" to listOf("হ্যাঁ"),
        "haa" to listOf("হ্যাঁ"),
        "haan" to listOf("হ্যাঁ"),
        "hyan" to listOf("হ্যাঁ"),
        "hum" to listOf("হুম"),
        "hmm" to listOf("হুম"),
        "to" to listOf("তো"),
        "tai" to listOf("তাই"),
        "thik" to listOf("ঠিক"),
        "sathe" to listOf("সাথে"),
        "shathe" to listOf("সাথে"),
        "sathei" to listOf("সাথেই"),
        "jonyo" to listOf("জন্য"),
        "jonno" to listOf("জন্য"),
        "janno" to listOf("জন্য"),
        "theke" to listOf("থেকে"),
        "moddhe" to listOf("মধ্যে"),
        "upore" to listOf("উপরে"),
        "niche" to listOf("নিচে"),
        "kache" to listOf("কাছে"),
        "dure" to listOf("দূরে"),
        "shudhu" to listOf("শুধু"),
        "sudhu" to listOf("শুধু"),
        "shotti" to listOf("সত্যি"),
        "sotti" to listOf("সত্যি"),
        "mone" to listOf("মনে"),
        "chinta" to listOf("চিন্তা"),
        "bhabna" to listOf("ভাবনা"),
        "priyo" to listOf("প্রিয়"),
        "sundor" to listOf("সুন্দর"),
        "shundor" to listOf("সুন্দর"),
        "darun" to listOf("দারুণ"),
        "khub" to listOf("খুব"),
        "besh" to listOf("বেশ"),
        "beshi" to listOf("বেশি"),
        "kom" to listOf("কম"),
        "notun" to listOf("নতুন"),
        "purono" to listOf("পুরনো", "পুরোনো"),
        "boro" to listOf("বড়"),
        "choto" to listOf("ছোট"),
        "chhoto" to listOf("ছোট"),
        "sohoj" to listOf("সহজ"),
        "kothin" to listOf("কঠিন"),
        "prothom" to listOf("প্রথম"),
        "shesh" to listOf("শেষ"),
        "sesh" to listOf("শেষ"),
        "proyojon" to listOf("প্রয়োজন"),
        "dorkar" to listOf("দরকার"),
        "somossya" to listOf("সমস্যা"),
        "shomossya" to listOf("সমস্যা"),
        "somoy" to listOf("সময়"),
        "shomoy" to listOf("সময়"),
        "shomporke" to listOf("সম্পর্কে"),
        "bishoy" to listOf("বিষয়"),
        "shokti" to listOf("শক্তি"),
        "prithibi" to listOf("পৃথিবী"),
        "sukh" to listOf("সুখ"),
        "dukkho" to listOf("দুঃখ"),
        "khushi" to listOf("খুশি"),
        "raag" to listOf("রাগ"),
        "bhoy" to listOf("ভয়"),
        "valobashi" to listOf("ভালোবাসি"),
        "bhalobashi" to listOf("ভালোবাসি"),
        "bhalobasha" to listOf("ভালোবাসা"),
        "sustho" to listOf("সুস্থ"),
        "osukh" to listOf("অসুখ"),
        "bysto" to listOf("ব্যস্ত"),
        "byasto" to listOf("ব্যস্ত"),
        "ekla" to listOf("একা"),
        "shanti" to listOf("শান্তি"),
        "asha" to listOf("আশা"),
        "bishwas" to listOf("বিশ্বাস"),
        "dhonnobad" to listOf("ধন্যবাদ"),
        "thank" to listOf("ধন্যবাদ"),
        "thanks" to listOf("ধন্যবাদ"),
        "shagoto" to listOf("স্বাগত"),
        "swagatam" to listOf("স্বাগতম"),
        "shubho" to listOf("শুভ"),
        "shuvo" to listOf("শুভ"),
        "nomoskar" to listOf("নমস্কার"),
        "salam" to listOf("সালাম"),
        "please" to listOf("অনুগ্রহ করে", "দয়া করে"),
        "sorry" to listOf("দুঃখিত"),
        "jonmodin" to listOf("জন্মদিন"),
        "obhinondon" to listOf("অভিনন্দন"),
        // Time & days
        "aj" to listOf("আজ"),
        "aaj" to listOf("আজ"),
        "ajke" to listOf("আজকে"),
        "aajke" to listOf("আজকে"),
        "kal" to listOf("কাল"),
        "kalke" to listOf("কালকে"),
        "kalker" to listOf("কালকের"),
        "gotokal" to listOf("গতকাল"),
        "agami" to listOf("আগামী"),
        "agamikal" to listOf("আগামীকাল"),
        "porshu" to listOf("পরশু"),
        "sokal" to listOf("সকাল"),
        "shokal" to listOf("সকাল"),
        "sokale" to listOf("সকালে"),
        "dupur" to listOf("দুপুর"),
        "bikel" to listOf("বিকেল"),
        "sondhya" to listOf("সন্ধ্যা"),
        "shondha" to listOf("সন্ধ্যা"),
        "rat" to listOf("রাত"),
        "raat" to listOf("রাত"),
        "ratri" to listOf("রাত্রি"),
        "din" to listOf("দিন"),
        "soptaho" to listOf("সপ্তাহ"),
        "mash" to listOf("মাস"),
        "bochor" to listOf("বছর"),
        "ghonta" to listOf("ঘণ্টা"),
        "minute" to listOf("মিনিট"),
        "tarikh" to listOf("তারিখ"),
        // People, family & places
        "maa" to listOf("মা"),
        "ma" to listOf("মা"),
        "baba" to listOf("বাবা"),
        "bhai" to listOf("ভাই"),
        "vai" to listOf("ভাই"),
        "bon" to listOf("বোন"),
        "dada" to listOf("দাদা"),
        "didi" to listOf("দিদি"),
        "apu" to listOf("আপু"),
        "bondhu" to listOf("বন্ধু"),
        "poribar" to listOf("পরিবার"),
        "chele" to listOf("ছেলে"),
        "chhele" to listOf("ছেলে"),
        "meye" to listOf("মেয়ে"),
        "manush" to listOf("মানুষ"),
        "lok" to listOf("লোক"),
        "bari" to listOf("বাড়ি"),
        "basa" to listOf("বাসা"),
        "ghar" to listOf("ঘর"),
        "ghor" to listOf("ঘর"),
        "bazaar" to listOf("বাজার"),
        "dokan" to listOf("দোকান"),
        "rasta" to listOf("রাস্তা"),
        "desh" to listOf("দেশ"),
        "bangla" to listOf("বাংলা"),
        "bengali" to listOf("বাংলা"),
        "bangladesh" to listOf("বাংলাদেশ"),
        "bharat" to listOf("ভারত"),
        "india" to listOf("ভারত"),
        "kolkata" to listOf("কলকাতা"),
        "dhaka" to listOf("ঢাকা"),
        "bardhaman" to listOf("বর্ধমান"),
        "burdwan" to listOf("বর্ধমান"),
        "poschimbongo" to listOf("পশ্চিমবঙ্গ"),
        // Food, daily life, work & study
        "bhat" to listOf("ভাত"),
        "khabar" to listOf("খাবার"),
        "pani" to listOf("পানি"),
        "jol" to listOf("জল"),
        "cha" to listOf("চা"),
        "coffee" to listOf("কফি"),
        "ruti" to listOf("রুটি"),
        "mach" to listOf("মাছ"),
        "mangsho" to listOf("মাংস"),
        "mishti" to listOf("মিষ্টি"),
        "kaj" to listOf("কাজ"),
        "kaaj" to listOf("কাজ"),
        "khela" to listOf("খেলা"),
        "gaan" to listOf("গান"),
        "boi" to listOf("বই"),
        "kagoj" to listOf("কাগজ"),
        "taka" to listOf("টাকা"),
        "poisa" to listOf("পয়সা"),
        "dam" to listOf("দাম"),
        "porashona" to listOf("পড়াশোনা"),
        "porikkha" to listOf("পরীক্ষা"),
        "school" to listOf("স্কুল"),
        "biddaloy" to listOf("বিদ্যালয়"),
        "college" to listOf("কলেজ"),
        "university" to listOf("বিশ্ববিদ্যালয়"),
        "office" to listOf("অফিস"),
        "chakri" to listOf("চাকরি"),
        "bebsha" to listOf("ব্যবসা"),
        "hospital" to listOf("হাসপাতাল"),
        "daktar" to listOf("ডাক্তার"),
        "doctor" to listOf("ডাক্তার"),
        "oshudh" to listOf("ওষুধ"),
        "police" to listOf("পুলিশ"),
        "train" to listOf("ট্রেন"),
        "bus" to listOf("বাস"),
        "gari" to listOf("গাড়ি"),
        "biman" to listOf("বিমান"),
        "bank" to listOf("ব্যাংক"),
        // Tech & modern loanwords
        "phone" to listOf("ফোন"),
        "mobile" to listOf("মোবাইল"),
        "message" to listOf("মেসেজ"),
        "internet" to listOf("ইন্টারনেট"),
        "video" to listOf("ভিডিও"),
        "photo" to listOf("ফটো"),
        "chobi" to listOf("ছবি"),
        "chhobi" to listOf("ছবি"),
        "email" to listOf("ইমেইল"),
        "password" to listOf("পাসওয়ার্ড"),
        "keyboard" to listOf("কিবোর্ড"),
        "app" to listOf("অ্যাপ"),
        "website" to listOf("ওয়েবসাইট"),
        "link" to listOf("লিংক"),
        "whatsapp" to listOf("হোয়াটসঅ্যাপ"),
        "facebook" to listOf("ফেসবুক"),
        "youtube" to listOf("ইউটিউব"),
        "google" to listOf("গুগল"),
        "typing" to listOf("টাইপিং"),
        "number" to listOf("নম্বর"),
        "update" to listOf("আপডেট"),
        "file" to listOf("ফাইল"),
        "settings" to listOf("সেটিংস"),
        "problem" to listOf("সমস্যা"),
        "help" to listOf("সাহায্য"),
        "shahajyo" to listOf("সাহায্য"),
        "naam" to listOf("নাম"),
        "nam" to listOf("নাম"),
        // Numbers
        "ek" to listOf("এক"),
        "dui" to listOf("দুই"),
        "tin" to listOf("তিন"),
        "char" to listOf("চার"),
        "pach" to listOf("পাঁচ"),
        "choy" to listOf("ছয়"),
        "sat" to listOf("সাত"),
        "aat" to listOf("আট"),
        "noy" to listOf("নয়"),
        "dosh" to listOf("দশ"),
        "hajar" to listOf("হাজার"),
        "lakh" to listOf("লাখ"),
        "sonar" to listOf("সোনার"),
        "shona" to listOf("সোনা"),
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
        "paanch" to "पाँच", "bharat" to "भारत", "india" to "भारत", "hindi" to "हिन्दी",
        "namaste" to "नमस्ते", "samay" to "समय", "samasya" to "समस्या", "zaroor" to "ज़रूर",
        "madad" to "मदद", "pyaar" to "प्यार", "pyar" to "प्यार", "khush" to "खुश",
        "khushi" to "खुशी", "chai" to "चाय", "coffee" to "कॉफ़ी", "badhiya" to "बढ़िया",
        "sundar" to "सुंदर", "duniya" to "दुनिया", "naam" to "नाम",
        "baat" to "बात", "sahi" to "सही", "galat" to "गलत", "sab" to "सब",
        "sabhi" to "सभी", "log" to "लोग", "shehar" to "शहर", "gaon" to "गाँव",
        "parivaar" to "परिवार", "behen" to "बहन", "dada" to "दादा", "didi" to "दीदी",
        "parso" to "परसों", "hafta" to "हफ़्ता", "mahina" to "महीना",
        "saal" to "साल", "samachar" to "समाचार", "video" to "वीडियो", "photo" to "फ़ोटो",
        "mobile" to "मोबाइल", "phone" to "फ़ोन", "message" to "मैसेज", "internet" to "इंटरनेट",
        "bhejo" to "भेजो", "bheja" to "भेजा", "dekho" to "देखो", "suno" to "सुनो",
        "bolo" to "बोलो", "batao" to "बताओ", "chalo" to "चलो", "ruko" to "रुको",
        "aao" to "आओ", "jao" to "जाओ", "karo" to "करो", "milega" to "मिलेगा",
        "milte" to "मिलते", "shuru" to "शुरू", "khatam" to "खत्म", "taiyar" to "तैयार",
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
        "আমি", "আমার", "আমাকে", "আমরা", "আমাদের", "তুমি", "তোমার", "তোমাকে", "তোমরা", "তোমাদের",
        "আপনি", "আপনার", "আপনাকে", "আপনারা", "সে", "সেই", "তার", "তাকে", "তারা", "তাদের", "তিনি",
        "এটা", "ওটা", "এই", "ওই", "কেউ", "নিজে", "নিজের", "ভালো", "ভাল", "খারাপ", "আছি", "আছো",
        "আছেন", "আছে", "ছিল", "ছিলাম", "ছিলেন", "থাকি", "থাকো", "থাকবে", "থাকবো", "কেমন", "কেন",
        "কবে", "কোথায়", "কথা", "কত", "কারণ", "কি", "কী", "কিছু", "কিন্তু", "কোনো", "সব", "সবাই",
        "অনেক", "একটু", "একটা", "এখন", "এখনো", "তখন", "যখন", "তাহলে", "তারপর", "পরে", "আগে", "যদি",
        "আর", "এবং", "বা", "না", "হ্যাঁ", "হুম", "তো", "তাই", "ঠিক", "সাথে", "জন্য", "থেকে", "মধ্যে",
        "উপরে", "নিচে", "কাছে", "দূরে", "শুধু", "সত্যি", "মনে", "হয়", "হবে", "হয়েছে", "হয়ে", "হলো",
        "আজ", "আজকে", "কাল", "কালকে", "গতকাল", "আগামী", "আগামীকাল", "সকাল", "দুপুর", "বিকেল",
        "সন্ধ্যা", "রাত", "রাত্রি", "দিন", "সপ্তাহ", "মাস", "বছর", "ঘণ্টা", "মিনিট", "কাজ", "অফিস",
        "বাড়ি", "বাসা", "ঘর", "খাবার", "ভাত", "পানি", "জল", "চা", "কফি", "মাছ", "মিষ্টি", "বন্ধু",
        "পরিবার", "মা", "বাবা", "ভাই", "বোন", "দাদা", "দিদি", "আপু", "ছেলে", "মেয়ে", "মানুষ",
        "ধন্যবাদ", "স্বাগতম", "শুভ", "নমস্কার", "সালাম", "দুঃখিত", "জন্মদিন", "অভিনন্দন",
        "করো", "করে", "করেছি", "করেছো", "করেছে", "করব", "করবো", "করবে", "করছি", "করছে", "করতে",
        "যাব", "যাবো", "যাবে", "যাচ্ছি", "যাচ্ছে", "যেতে", "গেছি", "গেছে", "আসব", "আসবো", "আসবে",
        "আসছি", "আসছে", "আসতে", "খাব", "খাবো", "খাচ্ছি", "খেয়েছো", "খেতে", "বলব", "বলবো", "বলছি",
        "বলো", "বলে", "বলতে", "দেখব", "দেখবো", "দেখো", "দেখে", "দেখতে", "শোনো", "শুনে", "পারো",
        "পারব", "পারবো", "পারি", "পারে", "চাই", "দাও", "দেব", "দিতে", "দিয়ে", "নাও", "নেব", "নিয়ে",
        "জানি", "জানো", "জানে", "বুঝি", "বুঝেছি", "লাগবে", "লাগছে", "পাঠাও", "পাঠিয়ে", "লিখছি",
        "স্কুল", "বিদ্যালয়", "কলেজ", "বিশ্ববিদ্যালয়", "পড়াশোনা", "পরীক্ষা", "খেলা", "গান", "বই",
        "টাকা", "দাম", "দরকার", "প্রয়োজন", "সমস্যা", "সময়", "সম্পর্কে", "বিষয়", "সুন্দর", "দারুণ",
        "প্রিয়", "প্রথম", "শেষ", "নতুন", "পুরনো", "বড়", "ছোট", "খুব", "বেশি", "কম", "সহজ", "কঠিন",
        "ভালোবাসি", "ভালোবাসা", "সুস্থ", "ব্যস্ত", "খুশি", "শান্তি", "আশা", "বিশ্বাস", "সাহায্য",
        "ফোন", "মোবাইল", "মেসেজ", "ইন্টারনেট", "ভিডিও", "ফটো", "ছবি", "ইমেইল", "কিবোর্ড", "অ্যাপ",
        "বাংলা", "বাংলাদেশ", "ভারত", "কলকাতা", "ঢাকা", "বর্ধমান", "পশ্চিমবঙ্গ", "ডাক্তার", "হাসপাতাল",
        "নাম", "নম্বর", "আপডেট", "ফাইল", "লিংক", "টাইপিং", "চিন্তা", "ভাবছি",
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
        // Rich Bengali conversational bigrams
        "আমি" to listOf("ভালো", "এখন", "আজ", "কাল"),
        "আমার" to listOf("মনে", "নাম", "কাজ", "বাড়ি"),
        "আমরা" to listOf("সবাই", "আজ", "কাল", "যাব"),
        "তুমি" to listOf("কেমন", "কোথায়", "কবে", "এখন"),
        "তোমার" to listOf("নাম", "খবর", "কাজ", "সাথে"),
        "আপনি" to listOf("কেমন", "কবে", "কোথায়", "এখন"),
        "কেমন" to listOf("আছো", "আছেন", "লাগছে", "হলো"),
        "ভালো" to listOf("আছি", "আছো", "লাগছে", "কথা"),
        "আজ" to listOf("কেমন", "সকালে", "অফিস", "রাত"),
        "আজকে" to listOf("আমি", "কাজ", "যাব", "অফিস"),
        "কাল" to listOf("সকালে", "যাব", "দেখা", "অফিস"),
        "এখন" to listOf("আমি", "কাজ", "ব্যস্ত", "বাড়ি"),
        "শুভ" to listOf("সকাল", "রাত্রি", "জন্মদিন", "কামনা"),
        "অনেক" to listOf("ধন্যবাদ", "ভালো", "কাজ", "সময়"),
        "একটু" to listOf("পরে", "সময়", "দাঁড়াও", "দেখো"),
        "কি" to listOf("করছো", "হলো", "খবর", "ব্যাপার"),
        "কী" to listOf("করছো", "খবর", "হলো", "ব্যাপার"),
        "ধন্যবাদ" to listOf("ভাই", "দাদা", "🙏"),
        "ঠিক" to listOf("আছে", "হয়েছে", "কথা"),
        "মনে" to listOf("হয়", "হচ্ছে", "আছে", "পড়ছে"),
        "না" to listOf("হলে", "ভাই", "এখন"),
        "मैं" to listOf("ठीक", "आज", "कल", "ऑफ़िस", "अभी"),
        "तुम" to listOf("कैसे", "कब", "कहाँ", "अभी", "क्या"),
        "आप" to listOf("कैसे", "कब", "कहाँ", "ठीक", "बोलिए"),
        "कैसे" to listOf("हो", "हैं", "हुआ", "रहा"),
        "क्या" to listOf("हुआ", "कर", "बात", "हाल", "है"),
        "यह" to listOf("बहुत", "सही", "मेरा", "अच्छा", "है"),
        "वह" to listOf("बहुत", "घर", "अभी", "आया", "है"),
        "आज" to listOf("सुबह", "शाम", "रात", "बहुत", "काम"),
        "कल" to listOf("सुबह", "मिलते", "आऊँगा", "ऑफ़िस", "शाम"),
        "अभी" to listOf("मैं", "घर", "व्यस्त", "काम", "ठीक"),
        "बहुत" to listOf("अच्छा", "धन्यवाद", "बढ़िया", "सुंदर", "खुश"),
        "धन्यवाद" to listOf("भाई", "जी", "🙏"),
        "शुक्रिया" to listOf("भाई", "जी", "🙏"),
        "नमस्ते" to listOf("भाई", "जी", "कैसे", "🙏"),
        "ठीक" to listOf("है", "हूँ", "हुआ", "👍"),
        "मेरा" to listOf("नाम", "घर", "काम", "फ़ोन"),
        "आपका" to listOf("नाम", "घर", "काम", "धन्यवाद"),
        "काम" to listOf("हो", "चल", "खत्म", "शुरू"),
        "घर" to listOf("पर", "जा", "आ", "पहुँच"),
        "शुभ" to listOf("प्रभात", "रात्रि", "दिन", "संध्या"),
    )
    private val EMOJI_TRIGGERS = mapOf(
        "happy" to "😊", "smile" to "😊", "glad" to "😊", "খুশি" to "😊", "खुश" to "😊",
        "love" to "❤️", "heart" to "❤️", "ভালোবাসি" to "❤️", "ভালোবাসা" to "❤️", "प्यार" to "❤️",
        "thanks" to "🙏", "thank" to "🙏", "dhonnobad" to "🙏", "ধন্যবাদ" to "🙏", "নমস্কার" to "🙏",
        "shukriya" to "🙏", "शुक्रिया" to "🙏", "धन्यवाद" to "🙏", "नमस्ते" to "🙏",
        "ok" to "👍", "okay" to "👍", "sure" to "👍", "nice" to "👍", "good" to "👍", "ঠিক" to "👍",
        "great" to "🔥", "awesome" to "🔥", "fire" to "🔥", "দারুণ" to "🔥", "बढ़िया" to "🔥",
        "haha" to "😂", "funny" to "😂", "laugh" to "😂", "lol" to "😂",
        "sorry" to "😔", "sad" to "😔", "দুঃখিত" to "😔", "দুঃখ" to "😔", "miss" to "🥺",
        "morning" to "☀️", "সকাল" to "☀️", "প্রভাত" to "☀️", "प्रभात" to "☀️",
        "night" to "🌙", "রাত" to "🌙", "রাত্রি" to "🌙", "रात्रि" to "🌙",
        "coffee" to "☕", "tea" to "☕", "cha" to "☕", "চা" to "☕", "কফি" to "☕", "चाय" to "☕",
        "call" to "📞", "phone" to "📞", "ফোন" to "📞",
        "party" to "🎉", "congrats" to "🎉", "অভিনন্দন" to "🎉", "birthday" to "🎂", "জন্মদিন" to "🎂", "जन्मदिन" to "🎂",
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
        dictionary: FrequencyDictionary? = null,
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
            BIGRAMS[lower]?.forEach { add(it) }
            EMOJI_TRIGGERS[lower]?.let { if (out.size < 2) add(it) }
            dictionary?.complete(word, 3)?.forEach { add(it) }
            for (candidate in corpus) {
                if (candidate.startsWith(word, ignoreCase = true)) add(candidate)
            }
            if (includeAutocorrect && out.size < 3 && word.length >= 3 && dictionary?.contains(word) != true) {
                val fromDictionary = dictionary?.corrections(word).orEmpty()
                if (fromDictionary.isNotEmpty()) {
                    fromDictionary.forEach { add(it) }
                } else {
                    autocorrect(word, corpus)?.let { add(it) }
                }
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
