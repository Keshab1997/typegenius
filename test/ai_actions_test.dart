import 'package:flutter_test/flutter_test.dart';
import 'package:typegenius/core/ai/ai_actions.dart';
import 'package:typegenius/core/settings/settings_model.dart';

void main() {
  test('all ten AI Magic actions exist with hub-safe feature names', () {
    expect(AiAction.values.length, 10);
    for (final action in AiAction.values) {
      expect(action.feature.length, lessThanOrEqualTo(64));
      expect(action.feature, startsWith('typegenius_'));
      expect(action.label, isNotEmpty);
    }
  });

  test('messages are system + user and carry the input', () {
    final messages = buildAiMessages(
      AiAction.fixGrammar,
      'ami aj office jabo na',
      targetLanguage: AppLanguage.bengali,
    );
    expect(messages, hasLength(2));
    expect(messages[0]['role'], 'system');
    expect(messages[0]['content'], contains('ONLY'));
    expect(messages[1], <String, String>{
      'role': 'user',
      'content': 'ami aj office jabo na',
    });
  });

  test('translate prompt targets the chosen language native script', () {
    final prompt = AiAction.translate.systemPrompt(
      targetLanguage: AppLanguage.english,
    );
    expect(prompt, contains('English'));
    final bn = AiAction.translate.systemPrompt(
      targetLanguage: AppLanguage.bengali,
    );
    expect(bn, contains('বাংলা'));
  });

  test('empty input is rejected before any network call', () {
    expect(
      () => buildAiMessages(
        AiAction.rewrite,
        '   ',
        targetLanguage: AppLanguage.english,
      ),
      throwsArgumentError,
    );
  });

  test('generateReply keeps the input language instruction', () {
    final prompt = AiAction.generateReply.systemPrompt(
      targetLanguage: AppLanguage.hindi,
    );
    expect(prompt, contains('same language'));
  });
}
