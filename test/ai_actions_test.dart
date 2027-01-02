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

  _registerRequestHardeningTests();
}

/// Documented budget policy, expressed independently of UTF-16 code units.
/// Pure computation: this test file never opens an HTTP client.
int _budgetForRunes(int runes) {
  const saturation = 1791; // ceil(1791 / 2) + 128 == 1024
  final counted = runes > saturation ? saturation : runes;
  final estimated = (counted + 1) ~/ 2 + 128;
  if (estimated < 256) return 256;
  if (estimated > 1024) return 1024;
  return estimated;
}

const Map<AiAction, String> _expectedLabels = <AiAction, String>{
  AiAction.fixGrammar: 'Fix Grammar',
  AiAction.improve: 'Improve Writing',
  AiAction.rewrite: 'Rewrite Text',
  AiAction.professional: 'Make Professional',
  AiAction.friendly: 'Make Friendly',
  AiAction.shorter: 'Make Shorter',
  AiAction.longer: 'Make Longer',
  AiAction.translate: 'Translate',
  AiAction.generateReply: 'Generate Reply',
  AiAction.summarize: 'Summarize',
};

const Map<AiAction, String> _expectedFeatures = <AiAction, String>{
  AiAction.fixGrammar: 'typegenius_fix_grammar',
  AiAction.improve: 'typegenius_improve',
  AiAction.rewrite: 'typegenius_rewrite',
  AiAction.professional: 'typegenius_professional',
  AiAction.friendly: 'typegenius_friendly',
  AiAction.shorter: 'typegenius_shorter',
  AiAction.longer: 'typegenius_longer',
  AiAction.translate: 'typegenius_translate',
  AiAction.generateReply: 'typegenius_reply',
  AiAction.summarize: 'typegenius_summarize',
};

void _registerRequestHardeningTests() {
  group('Unicode-aware action request budgets', () {
    test('all ten action mappings, prompts and budgets are intact', () {
      expect(AiAction.values.length, 10);
      expect(_expectedLabels.length, 10);
      expect(_expectedFeatures.length, 10);
      final prompts = <String>{};
      final sample = 'ami aj office jabo na ' * 20;
      for (final action in AiAction.values) {
        expect(action.label, _expectedLabels[action]);
        expect(action.feature, _expectedFeatures[action]);

        final prompt = action.systemPrompt(
          targetLanguage: AppLanguage.bengali,
        );
        expect(
          prompt,
          startsWith(
            'You are the writing assistant inside TypeGenius AI keyboard.',
          ),
        );
        expect(prompt, contains('Return ONLY the resulting text'));
        expect(prompt, contains('Preserve the meaning'));
        prompts.add(prompt);

        expect(
          action.maxTokensFor(sample),
          _budgetForRunes(sample.runes.length),
        );

        final messages = buildAiMessages(
          action,
          '  ami aj office jabo na  ',
          targetLanguage: AppLanguage.bengali,
        );
        expect(messages, hasLength(2));
        expect(messages[0], <String, String>{'role': 'system', 'content': prompt});
        expect(messages[1], <String, String>{
          'role': 'user',
          'content': 'ami aj office jabo na',
        });
      }
      expect(prompts.length, 10, reason: 'each action keeps a distinct prompt');
    });

    test('prompts keep their language and script semantics', () {
      for (final language in AppLanguage.values) {
        expect(
          AiAction.translate.systemPrompt(targetLanguage: language),
          contains(language.nativeLabel),
        );
        expect(
          AiAction.generateReply.systemPrompt(targetLanguage: language),
          contains('prefer ${language.nativeLabel}'),
        );
      }
      expect(
        AiAction.fixGrammar.systemPrompt(
          targetLanguage: AppLanguage.english,
        ),
        contains('Fix grammar, spelling and punctuation'),
      );
      expect(
        AiAction.summarize.systemPrompt(
          targetLanguage: AppLanguage.english,
        ),
        contains('one or two short sentences'),
      );
      expect(
        AiAction.translate.systemPrompt(
          targetLanguage: AppLanguage.bengali,
        ),
        contains('ami aj office jabo na'),
      );
    });

    test('emoji are counted as runes, not UTF-16 code units', () {
      final emoji = '😀' * 500;
      expect(emoji.length, 1000); // two code units per emoji
      expect(emoji.runes.length, 500);
      final budget = AiAction.rewrite.maxTokensFor(emoji);
      expect(budget, 378); // ceil(500 / 2) + 128
      expect(budget, AiAction.rewrite.maxTokensFor('a' * 500));
      expect(budget, _budgetForRunes(emoji.runes.length));
      expect(budget, inInclusiveRange(256, 1024));
    });

    test('Bengali and Hindi text keep rune-based budgets', () {
      final bengali = 'আ' * 600;
      final hindi = 'क' * 600;
      final bengaliWithMarks = 'আমি আজ অফিসে যাব না। ' * 40;
      final hindiWithMarks = 'मैं आज कार्यालय नहीं जाऊँगा। ' * 40;
      for (final text in <String>[
        bengali,
        hindi,
        bengaliWithMarks,
        hindiWithMarks,
      ]) {
        final budget = AiAction.translate.maxTokensFor(text);
        expect(budget, _budgetForRunes(text.runes.length));
        expect(budget, inInclusiveRange(256, 1024));
      }
      expect(bengali.runes.length, 600);
      expect(AiAction.translate.maxTokensFor(bengali), 428);
      expect(AiAction.translate.maxTokensFor(hindi), 428);
    });

    test('mixed-script and combining-mark input stays bounded', () {
      final mixed = 'আমি 😀 hi क मैं 🐍 office যাব \u09BE ' * 100;
      final budget = AiAction.improve.maxTokensFor(mixed);
      expect(budget, 1024);
      expect(budget, _budgetForRunes(mixed.runes.length));
      expect(mixed.length, greaterThan(mixed.runes.length));
      // A shorter mixed-script sample must land in the unclamped region.
      final shortMixed = 'আমি 😀 hi क \u09BE' * 20;
      expect(
        AiAction.improve.maxTokensFor(shortMixed),
        _budgetForRunes(shortMixed.runes.length),
      );
      expect(
        AiAction.improve.maxTokensFor(shortMixed),
        lessThan(1024),
      );
    });

    test('budgets are monotonic and bounded as input grows', () {
      const units = <String>['a', 'আ', 'क', '😀', '\u09BE', ' '];
      var text = '';
      var previous = 0;
      for (var i = 0; i < 2400; i++) {
        text += units[i % units.length];
        final budget = AiAction.rewrite.maxTokensFor(text);
        expect(budget, greaterThanOrEqualTo(previous));
        expect(budget, greaterThanOrEqualTo(256));
        expect(budget, lessThanOrEqualTo(1024));
        previous = budget;
      }
      expect(previous, 1024);
    });

    test('long inputs saturate at the 1024 cap', () {
      for (final text in <String>[
        'a' * 100000,
        'আ' * 10000,
        '😀' * 5000,
        'আমি 😀 hi क ' * 10000,
      ]) {
        for (final action in AiAction.values) {
          expect(action.maxTokensFor(text), 1024);
        }
      }
      expect(AiAction.rewrite.maxTokensFor('a' * 1790), 1023);
      expect(AiAction.rewrite.maxTokensFor('a' * 1791), 1024);
      expect(AiAction.rewrite.maxTokensFor('a' * 1792), 1024);
    });

    test('empty and whitespace inputs keep the floor and are rejected', () {
      for (final text in <String>['', ' ', '   ', '\n\t ']) {
        expect(AiAction.rewrite.maxTokensFor(text), 256);
        expect(
          () => buildAiMessages(
            AiAction.rewrite,
            text,
            targetLanguage: AppLanguage.english,
          ),
          throwsArgumentError,
        );
      }
    });

    test('whitespace is trimmed but long mixed-script input is never truncated',
        () {
      final body = 'আমি 😀 hi क office যাব \u09BE ' * 300;
      final raw = '  \n$body\t  ';
      final messages = buildAiMessages(
        AiAction.translate,
        raw,
        targetLanguage: AppLanguage.bengali,
      );
      final expected = raw.trim();
      expect(messages, hasLength(2));
      expect(messages[0]['role'], 'system');
      expect(
        messages[0]['content'],
        AiAction.translate.systemPrompt(
          targetLanguage: AppLanguage.bengali,
        ),
      );
      expect(messages[1]['role'], 'user');
      expect(messages[1]['content'], expected);
      expect(messages[1]['content']!.runes.length, expected.runes.length);
      expect(messages[1]['content']!.length, expected.length);
      expect(messages[1]['content']!.runes.length, greaterThan(1791));
      expect(
        AiAction.translate.maxTokensFor(messages[1]['content']!),
        1024,
      );
    });
  });
}
