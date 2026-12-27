/// Romanised typing -> native script for Bengali and Hindi.
///
/// Strategy (honest scope): a dictionary of common words covers everyday
/// sentences exactly; anything else goes through a syllable-wise phonetic
/// fallback (consonant digraphs such as `chh`/`ddh`, vowel signs
/// including `au`/`oi`, and a virama between consonants that a cluster
/// needs, e.g. roman `mitra` -> মিত্র / मित्र). This is *not* a full
/// linguistic transliterator — proper multi-word translation (e.g.
/// "ami aj office jabo na" → "আমি আজ অফিসে যেতে পারব না।") is the job of
/// the AI Magic Translate action, which runs through AI Key Hub.
class TransliterationService {
  const TransliterationService();

  String toBengali(String text) => _convert(
    text,
    _bengaliWords,
    _bnCons,
    _bnVowels,
    _bnIndependent,
    _bnVirama,
  );
  String toHindi(String text) => _convert(
    text,
    _hindiWords,
    _hiCons,
    _hiVowels,
    _hiIndependent,
    _hiVirama,
  );

  // Only ASCII-letter runs are converted; digits, punctuation, spacing
  // and any native script already present pass through untouched, so
  // mixed input keeps its punctuation and numbers exactly.
  String _convert(
    String text,
    Map<String, String> words,
    Map<String, String> consonants,
    Map<String, String> vowelSigns,
    Map<String, String> independentVowels,
    String virama,
  ) {
    return text.replaceAllMapped(RegExp(r"[A-Za-z']+"), (match) {
      final raw = match.group(0)!;
      final lower = raw.toLowerCase();
      final hit = words[lower];
      if (hit != null) return hit;
      return _phonetic(
        lower,
        consonants,
        vowelSigns,
        independentVowels,
        virama,
      );
    });
  }

  String _phonetic(
    String word,
    Map<String, String> consonants,
    Map<String, String> vowelSigns,
    Map<String, String> independentVowels,
    String virama,
  ) {
    final out = StringBuffer();
    var i = 0;
    final consonantKeys = consonants.keys.toList()
      ..sort((a, b) => b.length.compareTo(a.length));
    final vowelKeys = vowelSigns.keys.toList()
      ..sort((a, b) => b.length.compareTo(a.length));

    String? matchKey(String rest, List<String> keys) {
      for (final k in keys) {
        if (rest.startsWith(k)) return k;
      }
      return null;
    }

    var emittedAny = false;
    while (i < word.length) {
      // Independent vowel at syllable start.
      final vKey = matchKey(word.substring(i), vowelKeys);
      final cKey = matchKey(word.substring(i), consonantKeys);
      if (!emittedAny &&
          vKey != null &&
          (cKey == null || vKey.length > cKey.length)) {
        out.write(independentVowels[vKey] ?? '');
        i += vKey.length;
        emittedAny = true;
        continue;
      }
      if (cKey != null) {
        out.write(consonants[cKey]);
        i += cKey.length;
        final after = word.substring(i);
        final signKey = matchKey(after, vowelKeys);
        if (signKey != null) {
          out.write(vowelSigns[signKey]);
          i += signKey.length;
        } else {
          // No vowel follows this consonant in the roman spelling, so
          // a following consonant starts a cluster: join them with a
          // virama (মিত্র, मित्र) instead of leaving a default vowel
          // between them. The semi-vowels y/w are exempt — they
          // already carry their own glide spelling.
          final nextKey = matchKey(after, consonantKeys);
          if (nextKey != null && nextKey != 'y' && nextKey != 'w') {
            out.write(virama);
          }
        }
        emittedAny = true;
        continue;
      }
      if (vKey != null) {
        out.write(vowelSigns[vKey]);
        i += vKey.length;
        emittedAny = true;
        continue;
      }
      // Unknown character (e.g. apostrophe): keep it verbatim.
      out.write(word[i]);
      i++;
    }
    return out.toString();
  }
}

// ---------------------------------------------------------------- Bengali

const Map<String, String> _bnCons = <String, String>{
  'chh': 'ছ',
  'ddh': 'ঢ',
  'kh': 'খ',
  'gh': 'ঘ',
  'ng': 'ঙ',
  'ch': 'চ',
  'jh': 'ঝ',
  'th': 'থ',
  'dh': 'ধ',
  'ph': 'ফ',
  'bh': 'ভ',
  'sh': 'শ',
  'k': 'ক',
  'g': 'গ',
  'j': 'জ',
  't': 'ত',
  'd': 'দ',
  'n': 'ন',
  'p': 'প',
  'b': 'ব',
  'm': 'ম',
  'y': 'ইয়',
  'r': 'র',
  'l': 'ল',
  's': 'স',
  'h': 'হ',
  'w': 'ওয়',
  'f': 'ফ',
  'z': 'জ',
  'v': 'ভ',
  'q': 'ক',
  'x': 'ক্স',
};

/// Vowel signs used *after* a consonant. '' for inherent 'a' is handled by
/// falling through (no sign written) — listed here for independent forms.
const Map<String, String> _bnVowels = <String, String>{
  'aa': 'া',
  'ai': 'ৈ',
  'ou': 'ৌ',
  'au': 'ৌ',
  'oi': 'ৈ',
  'ee': 'ী',
  'oo': 'ূ',
  'a': '',
  'i': 'ি',
  'u': 'ু',
  'e': 'ে',
  'o': 'ো',
};

const Map<String, String> _bnIndependent = <String, String>{
  'aa': 'আ',
  'ai': 'ঐ',
  'ou': 'ঔ',
  'au': 'ঔ',
  'oi': 'ঐ',
  'ee': 'ঈ',
  'oo': 'ঊ',
  'a': 'আ',
  'i': 'ই',
  'u': 'উ',
  'e': 'এ',
  'o': 'ও',
};

/// Virama (hasant) joining consonant clusters in the phonetic fallback.
const String _bnVirama = '্';

const Map<String, String> _bengaliWords = <String, String>{
  'ami': 'আমি',
  'tumi': 'তুমি',
  'apni': 'আপনি',
  'se': 'সে',
  'amra': 'আমরা',
  'bhalo': 'ভালো',
  'valo': 'ভালো',
  'kemon': 'কেমন',
  'achi': 'আছি',
  'achhi': 'আছি',
  'aj': 'আজ',
  'kal': 'কাল',
  'ekhon': 'এখন',
  'office': 'অফিস',
  'jabo': 'যাব',
  'jabe': 'যাবে',
  'jav': 'যাব',
  'na': 'না',
  'naa': 'না',
  'hyan': 'হ্যাঁ',
  'ha': 'হ্যাঁ',
  'hmm': 'হুম',
  'dhonnobad': 'ধন্যবাদ',
  'thank': 'ধন্যবাদ',
  'please': 'অনুগ্রহ করে',
  'dhaka': 'ঢাকা',
  'kolkata': 'কলকাতা',
  'bari': 'বাড়ি',
  'ghar': 'ঘর',
  'bhat': 'ভাত',
  'khabar': 'খাবার',
  'pani': 'পানি',
  'khela': 'খেলা',
  'kaj': 'কাজ',
  'porashona': 'পড়াশোনা',
  'school': 'স্কুল',
  'bondhu': 'বন্ধু',
  'maa': 'মা',
  'baba': 'বাবা',
  'bhai': 'ভাই',
  'bon': 'বোন',
  'sokal': 'সকাল',
  'dupur': 'দুপুর',
  'bikel': 'বিকেল',
  'rat': 'রাত',
  'agami': 'আগামী',
  'pore': 'পরে',
  'age': 'আগে',
  'ek': 'এক',
  'dui': 'দুই',
  'tin': 'তিন',
  'char': 'চার',
  'aajke': 'আজকে',
  'kalker': 'কালকের',
  'bhaloachi': 'ভালো আছি',
  'kemonacho': 'কেমন আছো',
  'aschi': 'আসছি',
  'jacchi': 'যাচ্ছি',
  'jacchu': 'যাচ্ছি',
  'khabo': 'খাবো',
  'korbo': 'করবো',
  'hobe': 'হবে',
  'holo': 'হলো',
  'mone': 'মনে',
  'hoy': 'হয়',
  'joto': 'যত',
  'toto': 'তত',
  'chinta': 'চিন্তা',
  'valobashi': 'ভালোবাসি',
  'sustho': 'সুস্থ',
  'osukh': 'অসুখ',
  'ajke': 'আজকে',
  'kalke': 'কালকে',
  'ekhane': 'এখানে',
  'ekhono': 'এখনো',
  'kothay': 'কোথায়',
  'keno': 'কেন',
  'khub': 'খুব',
  'beshi': 'বেশি',
  'notun': 'নতুন',
  'purono': 'পুরোনো',
  'din': 'দিন',
  'raat': 'রাত',
  'taka': 'টাকা',
  'poisha': 'পয়সা',
  'ghum': 'ঘুম',
  'bazaar': 'বাজার',
  'bajar': 'বাজার',
  'koto': 'কত',
  'chhoto': 'ছোট',
  'boro': 'বড়',
  'chhobi': 'ছবি',
  'bhasha': 'ভাষা',
  'bangla': 'বাংলা',
  'sristi': 'সৃষ্টি',
  'srishti': 'সৃষ্টি',
  'krishna': 'কৃষ্ণ',
  'ddhaka': 'ঢাকা',
  'khawa': 'খাওয়া',
  'khaoa': 'খাওয়া',
};

// ------------------------------------------------------------------ Hindi

const Map<String, String> _hiCons = <String, String>{
  'chh': 'छ',
  'ddh': 'ढ',
  'kh': 'ख',
  'gh': 'घ',
  'ng': 'ङ',
  'ch': 'च',
  'jh': 'झ',
  'th': 'थ',
  'dh': 'ध',
  'ph': 'फ',
  'bh': 'भ',
  'sh': 'श',
  'k': 'क',
  'g': 'ग',
  'j': 'ज',
  't': 'त',
  'd': 'द',
  'n': 'न',
  'p': 'प',
  'b': 'ब',
  'm': 'म',
  'y': 'य',
  'r': 'र',
  'l': 'ल',
  's': 'स',
  'h': 'ह',
  'w': 'व',
  'f': 'फ',
  'z': 'ज',
  'v': 'व',
  'x': 'क्स',
  'q': 'क',
};

const Map<String, String> _hiVowels = <String, String>{
  'aa': 'ा',
  'ai': 'ै',
  'ou': 'ौ',
  'au': 'ौ',
  'oi': 'ै',
  'ee': 'ी',
  'oo': 'ू',
  'a': '',
  'i': 'ि',
  'u': 'ु',
  'e': 'े',
  'o': 'ो',
};

const Map<String, String> _hiIndependent = <String, String>{
  'aa': 'आ',
  'ai': 'ऐ',
  'ou': 'औ',
  'au': 'औ',
  'oi': 'ऐ',
  'ee': 'ई',
  'oo': 'ऊ',
  'a': 'अ',
  'i': 'इ',
  'u': 'उ',
  'e': 'ए',
  'o': 'ओ',
};

/// Virama (halant) joining consonant clusters in the phonetic fallback.
const String _hiVirama = '्';

const Map<String, String> _hindiWords = <String, String>{
  'main': 'मैं',
  'mai': 'मैं',
  'tum': 'तुम',
  'aap': 'आप',
  'woh': 'वह',
  'hum': 'हम',
  'kaise': 'कैसे',
  'ho': 'हो',
  'hun': 'हूँ',
  'hu': 'हूँ',
  'hoon': 'हूँ',
  'theek': 'ठीक',
  'achha': 'अच्छा',
  'accha': 'अच्छा',
  'bahut': 'बहुत',
  'aaj': 'आज',
  'kal': 'कल',
  'abhi': 'अभी',
  'office': 'ऑफ़िस',
  'nahi': 'नहीं',
  'nahin': 'नहीं',
  'jaunga': 'जाऊँगा',
  'jaungi': 'जाऊँगी',
  'jaaunga': 'जाऊँगा',
  'ghar': 'घर',
  'khana': 'खाना',
  'pani': 'पानी',
  'paani': 'पानी',
  'dhanyavaad': 'धन्यवाद',
  'shukriya': 'शुक्रिया',
  'haan': 'हाँ',
  'han': 'हाँ',
  'kripya': 'कृपया',
  'dost': 'दोस्त',
  'maa': 'माँ',
  'papa': 'पापा',
  'bhai': 'भाई',
  'subah': 'सुबह',
  'shaam': 'शाम',
  'raat': 'रात',
  'school': 'स्कूल',
  'kaam': 'काम',
  'padhai': 'पढ़ाई',
  'khel': 'खेल',
  'ek': 'एक',
  'do': 'दो',
  'teen': 'तीन',
  'chaar': 'चार',
  'kya': 'क्या',
  'kyun': 'क्यों',
  'kab': 'कब',
  'kahan': 'कहाँ',
  'liye': 'लिए',
  'mein': 'में',
  'se': 'से',
  'ko': 'को',
  'aaya': 'आया',
  'aayi': 'आई',
  'gaya': 'गया',
  'gayi': 'गई',
  'karunga': 'करूँगा',
  'karenge': 'करेंगे',
  'sakte': 'सकते',
  'aur': 'और',
  'chhota': 'छोटा',
  'chhoti': 'छोटी',
  'bada': 'बड़ा',
  'badi': 'बड़ी',
  'kaisa': 'कैसा',
  'kaisi': 'कैसी',
  'bahar': 'बाहर',
  'bhasha': 'भाषा',
  'paisa': 'पैसा',
  'paise': 'पैसे',
  'din': 'दिन',
  'saal': 'साल',
  'mahina': 'महीना',
  'dopahar': 'दोपहर',
  'khaana': 'खाना',
  'peena': 'पीना',
  'phir': 'फिर',
  'fir': 'फिर',
  'kabhi': 'कभी',
  'kyon': 'क्यों',
  'kyunki': 'क्योंकि',
  'yeh': 'यह',
  'ye': 'यह',
  'hai': 'है',
  'hain': 'हैं',
  'tha': 'था',
  'thi': 'थी',
  'raha': 'रहा',
  'rahi': 'रही',
  'rahe': 'रहे',
  'kar': 'कर',
  'kiya': 'किया',
  'hua': 'हुआ',
  'krishna': 'कृष्ण',
  'srishti': 'सृष्टि',
  'ab': 'अब',
  'kidhar': 'किधर',
};
