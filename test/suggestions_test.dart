import 'package:flutter_test/flutter_test.dart';
import 'package:typegenius/core/input/suggestions.dart';
import 'package:typegenius/core/settings/settings_model.dart';

void main() {
  const engine = SuggestionEngine();

  test('prefix completion ranks corpus words', () {
    final suggestions = engine.suggest('tom', language: AppLanguage.english);
    expect(suggestions, contains('tomorrow'));
  });

  test('bigram next-word prediction', () {
    final suggestions = engine.suggest('thank', language: AppLanguage.english);
    expect(suggestions, contains('you'));
  });

  test('Bengali suggestions', () {
    final suggestions = engine.suggest('আম', language: AppLanguage.bengali);
    expect(suggestions, contains('আমি'));
  });

  test('autocorrect fixes a near miss, leaves good words alone', () {
    expect(
      engine.autocorrect('tomorow', language: AppLanguage.english),
      'tomorrow',
    );
    expect(engine.autocorrect('the', language: AppLanguage.english), isNull);
    expect(engine.autocorrect('The', language: AppLanguage.english), isNull);
    expect(engine.autocorrect('zzqqx', language: AppLanguage.english), isNull);
    expect(engine.autocorrect('hi', language: AppLanguage.english), isNull);
  });

  test('bigram next-word prediction is case-insensitive', () {
    expect(engine.suggest('I', language: AppLanguage.english), contains('am'));
    expect(
      engine.suggest('Thank', language: AppLanguage.english),
      contains('you'),
    );
  });

  group('recent-word ranking', () {
    test('recent prefix matches keep caller order and beat corpus order', () {
      final suggestions = engine.suggest(
        'to',
        language: AppLanguage.english,
        recentWords: const <String>['today', 'tomorrow'],
      );
      // Corpus order lists tomorrow before today; the recent order wins.
      expect(suggestions[0], 'today');
      expect(suggestions[1], 'tomorrow');
    });

    test(
      'recent words de-duplicate case-insensitively, keeping typed case',
      () {
        final suggestions = engine.suggest(
          'tom',
          language: AppLanguage.english,
          recentWords: const <String>['Tomorrow', 'tomorrow'],
        );
        expect(suggestions, <String>['Tomorrow']);
      },
    );

    test('empty fragment returns cleaned recent words only', () {
      expect(
        engine.suggest(
          '',
          language: AppLanguage.english,
          recentWords: const <String>['later.', 'tomorrow', 'later'],
        ),
        <String>['later', 'tomorrow'],
      );
      expect(engine.suggest('', language: AppLanguage.english), isEmpty);
    });

    test('fuzzy recent match rescues a typo prefix', () {
      expect(
        engine.suggest(
          'yesterdy',
          language: AppLanguage.english,
          recentWords: const <String>['yesterday'],
        ),
        contains('yesterday'),
      );
    });

    test('fuzzy corpus match only kicks in for longer fragments', () {
      expect(
        engine.suggest('tomorow', language: AppLanguage.english),
        contains('tomorrow'),
      );
      // Three-rune fragments stay on exact prefix matching only.
      expect(engine.suggest('teh', language: AppLanguage.english), isEmpty);
    });

    test('non-positive limit returns nothing', () {
      expect(
        engine.suggest('t', language: AppLanguage.english, limit: 0),
        isEmpty,
      );
      expect(
        engine.suggest('t', language: AppLanguage.english, limit: 2),
        hasLength(2),
      );
    });
  });

  group('bigrams and case handling', () {
    test('bigram prediction outranks recent prefix matches', () {
      final suggestions = engine.suggest(
        'i',
        language: AppLanguage.english,
        recentWords: const <String>['idea', 'item'],
      );
      expect(suggestions.first, 'am');
    });

    test('bigrams are scoped to their language', () {
      expect(engine.suggest('i', language: AppLanguage.bengali), isEmpty);
      expect(engine.suggest('আমি', language: AppLanguage.english), isEmpty);
      expect(
        engine.suggest('আমি', language: AppLanguage.bengali).first,
        'ভালো',
      );
      expect(engine.suggest('मैं', language: AppLanguage.hindi).first, 'आज');
    });

    test('added bigram entries work in all three languages', () {
      expect(
        engine.suggest('good', language: AppLanguage.english).first,
        'morning',
      );
      expect(
        engine.suggest('তুমি', language: AppLanguage.bengali),
        contains('কেমন'),
      );
      expect(
        engine.suggest('तुम', language: AppLanguage.hindi),
        contains('कैसे'),
      );
    });

    test('capitalised fragments shape corpus suggestions', () {
      expect(
        engine.suggest('Tom', language: AppLanguage.english).first,
        'Tomorrow',
      );
      // ALL-CAPS fragments keep the corpus casing.
      expect(
        engine.suggest('TOM', language: AppLanguage.english),
        contains('tomorrow'),
      );
    });

    test('trailing punctuation on the fragment is ignored', () {
      expect(
        engine.suggest('tom,', language: AppLanguage.english),
        contains('tomorrow'),
      );
      expect(
        engine.suggest('tom.', language: AppLanguage.english),
        contains('tomorrow'),
      );
    });

    test('Bengali and Hindi prefix suggestions', () {
      expect(
        engine.suggest('ধন', language: AppLanguage.bengali),
        contains('ধন্যবাদ'),
      );
      expect(
        engine.suggest('धन', language: AppLanguage.hindi),
        contains('धन्यवाद'),
      );
    });
  });

  group('safer autocorrect', () {
    test('adjacent transpositions count as one edit', () {
      expect(engine.autocorrect('hte', language: AppLanguage.english), 'the');
      expect(engine.autocorrect('wrok', language: AppLanguage.english), 'work');
    });

    test('capitalised typos keep their capital', () {
      expect(
        engine.autocorrect('Tomorow', language: AppLanguage.english),
        'Tomorrow',
      );
    });

    test('ambiguous corrections are left alone', () {
      // "form" is one edit from both "for" and "from" (and is itself a
      // real word) — a safe keyboard does not guess.
      expect(engine.autocorrect('form', language: AppLanguage.english), isNull);
    });

    test('acronyms, names and punctuated/digit tokens are left alone', () {
      expect(engine.autocorrect('USA', language: AppLanguage.english), isNull);
      expect(
        engine.autocorrect('Keshab', language: AppLanguage.english),
        isNull,
      );
      expect(
        engine.autocorrect('hello,', language: AppLanguage.english),
        isNull,
      );
      expect(
        engine.autocorrect("don't", language: AppLanguage.english),
        isNull,
      );
      expect(
        engine.autocorrect('Keshab123', language: AppLanguage.english),
        isNull,
      );
    });

    test('Bengali and Hindi near misses are corrected, good words kept', () {
      expect(engine.autocorrect('আমী', language: AppLanguage.bengali), 'আমি');
      expect(
        engine.autocorrect('धन्यबाद', language: AppLanguage.hindi),
        'धन्यवाद',
      );
      expect(engine.autocorrect('আমি', language: AppLanguage.bengali), isNull);
      expect(
        engine.autocorrect('धन्यवाद', language: AppLanguage.hindi),
        isNull,
      );
    });
  });
}
