import '../settings/settings_model.dart';

/// On-device word prediction + basic autocorrect.
///
/// Honest scope: a small built-in frequency corpus per language, recent
/// words learned on-device (never from password/sensitive fields — the IME
/// simply does not record those), and Levenshtein-based correction. This
/// suggests/completes; it does not silently rewrite text.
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
        ],
      };

  static const Map<String, List<String>> _bigrams = <String, List<String>>{
    'i': <String>['am', 'will', 'have', 'think', 'love'],
    'thank': <String>['you'],
    'thanks': <String>['a'],
    'good': <String>['morning', 'afternoon', 'evening', 'luck'],
    'see': <String>['you'],
    'আমি': <String>['ভালো', 'আজ', 'কাল'],
    'मैं': <String>['आज', 'कल', 'ठीक'],
  };

  /// Prefix completions (plus next-word predictions when [word] is already
  /// a whole word). Recent words rank first.
  List<String> suggest(
    String currentWord, {
    required AppLanguage language,
    List<String> recentWords = const <String>[],
    int limit = 3,
  }) {
    final results = <String>[];
    void add(String candidate) {
      if (candidate.isNotEmpty &&
          candidate != currentWord &&
          !results.contains(candidate)) {
        results.add(candidate);
      }
    }

    for (final recent in recentWords) {
      if (currentWord.isNotEmpty &&
          recent.toLowerCase().startsWith(currentWord.toLowerCase())) {
        add(recent);
      }
    }
    // Exact whole-word next-word predictions (e.g. "I" -> "am", "thank" -> "you")
    // take priority over unrelated prefix completions that would crowd them out.
    for (final next
        in _bigrams[currentWord.toLowerCase()] ?? const <String>[]) {
      add(next);
    }
    if (currentWord.isNotEmpty) {
      for (final word in _corpus[language] ?? const <String>[]) {
        if (word.toLowerCase().startsWith(currentWord.toLowerCase())) {
          add(word);
        }
      }
    }
    return results.take(limit).toList();
  }

  /// Best correction for [word], or null when it looks intentional.
  String? autocorrect(String word, {required AppLanguage language}) {
    if (word.length < 3) return null;
    final corpus = _corpus[language] ?? const <String>[];
    final lower = word.toLowerCase();
    if (corpus.any((w) => w.toLowerCase() == lower)) return null;
    String? best;
    var bestDistance = 1 << 30;
    for (final candidate in corpus) {
      final c = candidate.toLowerCase();
      if ((c.length - lower.length).abs() > 2) continue;
      final distance = _levenshtein(lower, c);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = candidate;
      }
    }
    final threshold = word.length <= 4 ? 1 : 2;
    return bestDistance <= threshold ? best : null;
  }

  static int _levenshtein(String a, String b) {
    if (a == b) return 0;
    var prev = List<int>.generate(b.length + 1, (i) => i);
    for (var i = 1; i <= a.length; i++) {
      final curr = List<int>.filled(b.length + 1, 0)..[0] = i;
      for (var j = 1; j <= b.length; j++) {
        final cost = a[i - 1] == b[j - 1] ? 0 : 1;
        curr[j] = <int>[
          prev[j] + 1,
          curr[j - 1] + 1,
          prev[j - 1] + cost,
        ].reduce((x, y) => x < y ? x : y);
      }
      prev = curr;
    }
    return prev[b.length];
  }
}
