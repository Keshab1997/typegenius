import '../settings/settings_model.dart';

/// On-device word prediction + basic autocorrect.
///
/// Honest scope: a small built-in frequency corpus per language, recent
/// words learned on-device (never from password/sensitive fields — the IME
/// simply does not record those), and edit-distance-based correction.
/// Ranking (see [suggest]) layers bigram next-words, recent-word prefix
/// matches, corpus prefix matches, then fuzzy recent/corpus matches.
/// Autocorrect is deliberately conservative (see [autocorrect]): it
/// suggests/completes; it does not silently rewrite text it cannot
/// confidently fix. Everything here is offline and on-device.
class SuggestionEngine {
  const SuggestionEngine();

  static const Map<AppLanguage, List<String>> _corpus =
      <AppLanguage, List<String>>{
        AppLanguage.english: <String>[
          'the',
          'be',
          'to',
          'of',
          'and',
          'a',
          'in',
          'that',
          'it',
          'was',
          'for',
          'on',
          'are',
          'as',
          'with',
          'his',
          'they',
          'I',
          'at',
          'this',
          'have',
          'from',
          'or',
          'one',
          'had',
          'by',
          'word',
          'but',
          'not',
          'what',
          'all',
          'were',
          'we',
          'when',
          'your',
          'can',
          'said',
          'there',
          'use',
          'an',
          'each',
          'which',
          'she',
          'do',
          'how',
          'their',
          'will',
          'up',
          'other',
          'about',
          'out',
          'many',
          'then',
          'them',
          'these',
          'so',
          'some',
          'her',
          'would',
          'make',
          'like',
          'him',
          'into',
          'time',
          'has',
          'look',
          'two',
          'more',
          'write',
          'go',
          'see',
          'number',
          'no',
          'way',
          'could',
          'people',
          'my',
          'than',
          'first',
          'water',
          'been',
          'call',
          'who',
          'oil',
          'its',
          'now',
          'find',
          'long',
          'down',
          'day',
          'did',
          'get',
          'come',
          'made',
          'may',
          'part',
          'thank',
          'thanks',
          'you',
          'hello',
          'please',
          'sorry',
          'okay',
          'yes',
          'tomorrow',
          'today',
          'meeting',
          'office',
          'work',
          'home',
          'later',
          'soon',
          'really',
          'good',
          'morning',
          'afternoon',
          'evening',
          'night',
          'love',
          'think',
          'message',
        ],
        AppLanguage.bengali: <String>[
          'আমি',
          'তুমি',
          'আপনি',
          'আমরা',
          'ভালো',
          'আছি',
          'কেমন',
          'আজ',
          'কাল',
          'এখন',
          'পরে',
          'কাজ',
          'অফিস',
          'বাড়ি',
          'খাবার',
          'ভাত',
          'পানি',
          'বন্ধু',
          'মা',
          'বাবা',
          'ভাই',
          'বোন',
          'সকাল',
          'রাত',
          'ধন্যবাদ',
          'হ্যাঁ',
          'না',
          'আসছি',
          'যাচ্ছি',
          'খাবো',
          'করবো',
          'হবে',
          'মনে',
          'স্কুল',
          'খেলা',
          'দুপুর',
          'বিকেল',
          'আগামী',
          'এক',
          'দুই',
          'তিন',
          'কোথায়',
          'কেন',
          'খুব',
          'বেশি',
          'নতুন',
          'টাকা',
          'ঘুম',
          'বাজার',
        ],
        AppLanguage.hindi: <String>[
          'मैं',
          'तुम',
          'आप',
          'हम',
          'अच्छा',
          'ठीक',
          'कैसे',
          'हो',
          'आज',
          'कल',
          'अभी',
          'ऑफ़िस',
          'घर',
          'खाना',
          'पानी',
          'धन्यवाद',
          'शुक्रिया',
          'हाँ',
          'नहीं',
          'दोस्त',
          'काम',
          'स्कूल',
          'सुबह',
          'शाम',
          'रात',
          'क्या',
          'क्यों',
          'कब',
          'कहाँ',
          'लिए',
          'में',
          'से',
          'को',
          'आया',
          'गया',
          'करूँगा',
          'एक',
          'दो',
          'तीन',
          'चार',
          'बहुत',
          'और',
          'फिर',
          'कभी',
          'यह',
          'है',
          'हैं',
        ],
      };

  /// Next-word predictions per language, keyed by the (lowercased) whole
  /// word just typed. Scoped by language so e.g. Bengali typing never
  /// surfaces English continuations and vice versa.
  static const Map<AppLanguage, Map<String, List<String>>> _bigrams =
      <AppLanguage, Map<String, List<String>>>{
        AppLanguage.english: <String, List<String>>{
          'i': <String>['am', 'will', 'have', 'think', 'love'],
          'thank': <String>['you'],
          'thanks': <String>['a', 'lot'],
          'good': <String>['morning', 'afternoon', 'evening', 'luck'],
          'see': <String>['you'],
          'how': <String>['are', 'is'],
          'you': <String>['are', 'will', 'can'],
          'we': <String>['will', 'can'],
          'it': <String>['is', 'was'],
          'this': <String>['is'],
          'that': <String>['is', 'was'],
        },
        AppLanguage.bengali: <String, List<String>>{
          'আমি': <String>['ভালো', 'আজ', 'কাল', 'আছি'],
          'তুমি': <String>['কেমন', 'ভালো', 'আছি'],
          'আপনি': <String>['কেমন', 'ভালো'],
          'আমরা': <String>['আজ', 'কাল', 'যাচ্ছি'],
        },
        AppLanguage.hindi: <String, List<String>>{
          'मैं': <String>['आज', 'कल', 'ठीक', 'घर'],
          'तुम': <String>['कैसे', 'कहाँ', 'कब'],
          'आप': <String>['कैसे', 'ठीक'],
          'हम': <String>['आज', 'कल', 'घर'],
        },
      };

  /// Suggestions for [currentWord], best first. Ranking tiers:
  ///
  /// 1. bigram next words (when [currentWord] is a whole known word),
  /// 2. recent words that start with [currentWord] (caller order wins),
  /// 3. corpus words that start with [currentWord] (corpus order =
  ///    rough frequency),
  /// 4. fuzzy recent words (small edit distance, rescues typo prefixes),
  /// 5. fuzzy corpus words, only for longer fragments (>= 5 runes).
  ///
  /// [recentWords] is in priority order (most relevant first, as
  /// before); entries are trimmed, stripped of trailing punctuation,
  /// de-duplicated case-insensitively, and keep the casing the user
  /// typed. An empty [currentWord] returns just the cleaned recent
  /// words. Corpus entries follow a Capitalised fragment (`Tom` ->
  /// `Tomorrow`); bigram and recent entries keep their own casing.
  /// Trailing punctuation on [currentWord] itself is ignored (`tom,`
  /// behaves like `tom`). A non-positive [limit] returns nothing.
  List<String> suggest(
    String currentWord, {
    required AppLanguage language,
    List<String> recentWords = const <String>[],
    int limit = 3,
  }) {
    if (limit <= 0) return const <String>[];
    final current = _stripTrailingPunctuation(currentWord.trim());
    final lowerCurrent = current.toLowerCase();
    final currentRunes = current.runes.length;
    final corpus = _corpus[language] ?? const <String>[];

    final cleanedRecents = <String>[];
    for (final recent in recentWords) {
      final cleaned = _stripTrailingPunctuation(recent.trim());
      if (cleaned.isNotEmpty && !cleaned.contains(RegExp(r'\s'))) {
        cleanedRecents.add(cleaned);
      }
    }

    final results = <String>[];
    final seen = <String>{};
    void add(String candidate, {bool shapeForCapitalised = false}) {
      if (candidate.isEmpty) return;
      final key = candidate.toLowerCase();
      if (key == lowerCurrent || seen.contains(key)) return;
      seen.add(key);
      results.add(
        shapeForCapitalised
            ? _shapeLikeCapitalised(current, candidate)
            : candidate,
      );
    }

    if (current.isEmpty) {
      for (final recent in cleanedRecents) {
        add(recent);
      }
      return results.take(limit).toList();
    }

    // 1. Bigram next-word predictions for a completed word.
    for (final next in _bigrams[language]?[lowerCurrent] ?? const <String>[]) {
      add(next);
    }
    // 2. Recent exact-prefix matches, in caller priority order.
    for (final recent in cleanedRecents) {
      if (recent.toLowerCase().startsWith(lowerCurrent)) add(recent);
    }
    // 3. Corpus exact-prefix matches, in corpus (frequency) order.
    for (final word in corpus) {
      if (word.toLowerCase().startsWith(lowerCurrent)) {
        add(word, shapeForCapitalised: true);
      }
    }
    // 4. Fuzzy recent words: the user's own vocabulary first, so a
    //    typo'd fragment can still surface a word they actually use.
    if (currentRunes >= 4) {
      final maxDistance = currentRunes >= 7 ? 2 : 1;
      final scored = <(int, int, String)>[];
      for (var i = 0; i < cleanedRecents.length; i++) {
        final recent = cleanedRecents[i];
        final lowerRecent = recent.toLowerCase();
        if (seen.contains(lowerRecent) ||
            lowerRecent.startsWith(lowerCurrent)) {
          continue;
        }
        final distance = _editDistance(lowerCurrent, lowerRecent);
        if (distance <= maxDistance) scored.add((distance, i, recent));
      }
      scored.sort((a, b) {
        final byDistance = a.$1.compareTo(b.$1);
        return byDistance != 0 ? byDistance : a.$2.compareTo(b.$2);
      });
      for (final entry in scored) {
        add(entry.$3);
      }
    }
    // 5. Fuzzy corpus words for longer fragments only, gated on a
    //    matching (or transposed) first letter so short inputs stay
    //    clean.
    if (currentRunes >= 5) {
      final maxDistance = currentRunes >= 8 ? 2 : 1;
      final scored = <(int, int, String)>[];
      for (var i = 0; i < corpus.length; i++) {
        final word = corpus[i];
        final lowerWord = word.toLowerCase();
        if (seen.contains(lowerWord) || lowerWord.startsWith(lowerCurrent)) {
          continue;
        }
        if (!_sameStartOrTransposed(lowerCurrent, lowerWord)) continue;
        final distance = _editDistance(lowerCurrent, lowerWord);
        if (distance <= maxDistance) scored.add((distance, i, word));
      }
      scored.sort((a, b) {
        final byDistance = a.$1.compareTo(b.$1);
        return byDistance != 0 ? byDistance : a.$2.compareTo(b.$2);
      });
      for (final entry in scored) {
        add(entry.$3, shapeForCapitalised: true);
      }
    }
    return results.take(limit).toList();
  }

  /// Best correction for [word], or null when it looks intentional.
  ///
  /// Deliberately conservative — a keyboard that rewrites a name or an
  /// acronym into a common word loses trust fast. Returns null when:
  /// the word is short (< 3 runes), already a corpus word (any case),
  /// contains ASCII digits/punctuation/apostrophes/inner whitespace
  /// (an unknown or intentional token; punctuation is never silently
  /// dropped), is ALL-CAPS (acronym-shaped), has no uniquely closest
  /// corpus word within a small edit-distance threshold, or the closest
  /// word is a 1-2 rune function word (too easy to hit by accident).
  /// An adjacent transposition (`hte`, `wrok`) counts as a single edit.
  /// A Capitalised typo keeps its capital (`Tomorow` -> `Tomorrow`).
  String? autocorrect(String word, {required AppLanguage language}) {
    final trimmed = word.trim();
    final wordRunes = trimmed.runes.length;
    if (wordRunes < 3) return null;
    // ASCII digits/punctuation/apostrophes/inner whitespace mark a
    // token the user typed on purpose (contractions, handles,
    // punctuated words). Non-ASCII runes are Bengali/Hindi letters
    // and marks, which pass this gate.
    for (final rune in trimmed.runes) {
      if (rune < 128 && !_isAsciiLetter(rune)) return null;
    }
    final lower = trimmed.toLowerCase();
    final corpus = _corpus[language] ?? const <String>[];
    if (corpus.any((w) => w.toLowerCase() == lower)) return null;
    if (trimmed == trimmed.toUpperCase() && trimmed != lower) {
      return null; // ALL-CAPS: acronym-shaped, leave it alone.
    }
    final threshold = wordRunes <= 4 ? 1 : 2;
    String? best;
    var bestDistance = 1 << 30;
    var bestCount = 0;
    for (final candidate in corpus) {
      if (candidate.runes.length < 3) continue;
      final c = candidate.toLowerCase();
      if ((c.runes.length - wordRunes).abs() > threshold) continue;
      final distance = _editDistance(lower, c);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = candidate;
        bestCount = 1;
      } else if (distance == bestDistance) {
        bestCount++;
      }
    }
    if (best == null || bestCount != 1 || bestDistance > threshold) {
      return null;
    }
    return _shapeLikeCapitalised(trimmed, best);
  }

  /// Optimal-string-alignment distance over runes: Levenshtein plus an
  /// adjacent transposition costing a single edit.
  static int _editDistance(String a, String b) {
    if (a == b) return 0;
    final aRunes = a.runes.toList();
    final bRunes = b.runes.toList();
    if (aRunes.isEmpty) return bRunes.length;
    if (bRunes.isEmpty) return aRunes.length;
    final d = List<List<int>>.generate(
      aRunes.length + 1,
      (i) => List<int>.generate(
        bRunes.length + 1,
        (j) => i == 0 ? j : (j == 0 ? i : 0),
      ),
    );
    for (var i = 1; i <= aRunes.length; i++) {
      for (var j = 1; j <= bRunes.length; j++) {
        final cost = aRunes[i - 1] == bRunes[j - 1] ? 0 : 1;
        var best = <int>[
          d[i - 1][j] + 1,
          d[i][j - 1] + 1,
          d[i - 1][j - 1] + cost,
        ].reduce((x, y) => x < y ? x : y);
        if (i > 1 &&
            j > 1 &&
            aRunes[i - 1] == bRunes[j - 2] &&
            aRunes[i - 2] == bRunes[j - 1]) {
          final transposed = d[i - 2][j - 2] + 1;
          if (transposed < best) best = transposed;
        }
        d[i][j] = best;
      }
    }
    return d[aRunes.length][bRunes.length];
  }

  static bool _isAsciiLetter(int rune) =>
      (rune >= 65 && rune <= 90) || (rune >= 97 && rune <= 122);

  static bool _sameStartOrTransposed(String lowerA, String lowerB) {
    final a = lowerA.runes.toList();
    final b = lowerB.runes.toList();
    if (a.isEmpty || b.isEmpty) return false;
    if (a[0] == b[0]) return true;
    return a.length > 1 && b.length > 1 && a[0] == b[1] && a[1] == b[0];
  }

  /// True for `Tomorrow`-shaped words: upper-case first letter, the
  /// rest lower-case (so ALL-CAPS and camelCase do not count).
  static bool _isCapitalised(String word) {
    if (word.length < 2) return false;
    final first = word[0];
    if (first.toLowerCase() == first.toUpperCase()) return false;
    if (first != first.toUpperCase()) return false;
    final rest = word.substring(1);
    return rest == rest.toLowerCase() && rest != rest.toUpperCase();
  }

  static String _shapeLikeCapitalised(String prefix, String candidate) {
    if (!_isCapitalised(prefix)) return candidate;
    if (candidate.length < 2 || candidate != candidate.toLowerCase()) {
      return candidate;
    }
    final first = candidate[0];
    if (first.toLowerCase() == first.toUpperCase()) return candidate;
    return first.toUpperCase() + candidate.substring(1);
  }

  static const Set<String> _trailingPunctuation = <String>{
    '.',
    ',',
    '!',
    '?',
    ';',
    ':',
    '।',
  };

  static String _stripTrailingPunctuation(String value) {
    var result = value;
    while (result.isNotEmpty &&
        _trailingPunctuation.contains(result[result.length - 1])) {
      result = result.substring(0, result.length - 1);
    }
    return result;
  }
}
