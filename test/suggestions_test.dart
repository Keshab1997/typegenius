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
    expect(engine.autocorrect('zzqqx', language: AppLanguage.english), isNull);
    expect(engine.autocorrect('hi', language: AppLanguage.english), isNull);
  });
}
