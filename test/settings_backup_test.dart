import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/features/settings/backup_restore.dart';
import 'package:typegenius/features/settings/widgets/settings_search_field.dart';

void main() {
  group('encodeSettingsBackup', () {
    test('never includes the appToken', () {
      const s = SettingsModel(appToken: 'super-secret-xyz', appId: 'app-1');
      final encoded = encodeSettingsBackup(s);
      expect(encoded, isNot(contains('super-secret-xyz')));
      expect(encoded, isNot(contains('appToken')));
      expect(jsonDecode(encoded), containsPair('appId', 'app-1'));
    });

    test('round-trips user preferences', () {
      const s = SettingsModel(
        language: AppLanguage.hindi,
        themePreset: 'ocean',
        keyPreview: false,
        hapticStrengthMs: 30,
        macros: <TextMacroEntry>[
          TextMacroEntry(trigger: 'brb', expansion: 'be right back'),
        ],
      );
      final back = decodeSettingsBackup(
        encodeSettingsBackup(s),
        currentAppToken: '',
      );
      expect(back.language, AppLanguage.hindi);
      expect(back.themePreset, 'ocean');
      expect(back.keyPreview, isFalse);
      expect(back.hapticStrengthMs, 30);
      expect(back.macros.single.trigger, 'brb');
    });
  });

  group('decodeSettingsBackup', () {
    test('preserves the current appToken and ignores one in the file', () {
      final s = decodeSettingsBackup(
        '{"language":"bn","appToken":"from-file"}',
        currentAppToken: 'device-token',
      );
      expect(s.language, AppLanguage.bengali);
      expect(s.appToken, 'device-token');
    });

    test('unknown keys are ignored', () {
      final s = decodeSettingsBackup(
        '{"sound":true,"futureFlag":42}',
        currentAppToken: 't',
      );
      expect(s.sound, isTrue);
    });

    test('null values fall back to defaults', () {
      final s = decodeSettingsBackup(
        '{"haptics":null,"sound":true}',
        currentAppToken: 't',
      );
      expect(s.haptics, isTrue);
      expect(s.sound, isTrue);
    });

    void expectError(String source, String fragment) {
      expect(
        () => decodeSettingsBackup(source, currentAppToken: 't'),
        throwsA(
          isA<SettingsBackupException>().having(
            (e) => e.message,
            'message',
            contains(fragment),
          ),
        ),
        reason: source,
      );
    }

    test('empty input is rejected', () {
      expectError('   ', 'empty');
    });

    test('malformed JSON gives a clear error', () {
      expectError('{"language": ', 'not valid JSON');
    });

    test('non-object JSON is rejected', () {
      expectError('["en"]', 'JSON object');
      expectError('"en"', 'JSON object');
    });

    test('object without any recognised settings is rejected', () {
      expectError('{"foo":1}', 'No recognised settings');
    });

    test('wrong field type is reported by field name', () {
      expectError('{"keyPreview":"yes"}', '"keyPreview"');
      expectError('{"hapticStrengthMs":"fast"}', 'a number');
    });

    test('oversized input is rejected', () {
      final big = '{"language":"${'x' * kMaxSettingsBackupLength}"}';
      expectError(big, 'too large');
    });

    test('error messages never echo the token value', () {
      try {
        decodeSettingsBackup(
          '{"appToken":"leak-me", "keyPreview": 5',
          currentAppToken: 't',
        );
        fail('expected exception');
      } on SettingsBackupException catch (e) {
        expect(e.message, isNot(contains('leak-me')));
        expect(e.toString(), isNot(contains('leak-me')));
      }
    });
  });

  group('backup hardening', () {
    SettingsBackupException? errorFor(String source) {
      try {
        decodeSettingsBackup(source, currentAppToken: 'device-token');
      } on SettingsBackupException catch (e) {
        return e;
      }
      return null;
    }

    test('a voiceEngine-only backup is accepted and restored', () {
      final offline = decodeSettingsBackup(
        '{"voiceEngine":"offline"}',
        currentAppToken: 't',
      );
      expect(offline.voiceEngine, 'offline');

      final unknown = decodeSettingsBackup(
        '{"voiceEngine":"martian"}',
        currentAppToken: 't',
      );
      expect(unknown.voiceEngine, 'google');
    });

    test('a wrong-typed voiceEngine is rejected by field name', () {
      final e = errorFor('{"voiceEngine":5}');
      expect(e, isNotNull);
      expect(e!.message, contains('"voiceEngine"'));
    });

    test('every key emitted by toJson is validated', () {
      final keys = const SettingsModel().toJson().keys.where(
        (k) => k != 'appToken',
      );
      for (final key in keys) {
        // An object is the wrong type for every exported key.
        final e = errorFor('{"$key":{}}');
        expect(e, isNotNull, reason: key);
        expect(e!.message, contains('"$key"'), reason: key);
      }
    });

    test('wrong nested types are reported, never raw cast errors', () {
      const cases = <String, String>{
        '{"clipboardHistory":[1]}': 'clipboardHistory',
        '{"pinnedClips":["ok",null]}': 'pinnedClips',
        '{"macros":["x"]}': 'macros',
        '{"macros":[{"trigger":1,"expansion":"x"}]}': 'macros',
        '{"macros":[{"trigger":"a","expansion":["x"]}]}': 'macros',
        '{"customAiPrompts":[{"label":true,"prompt":"p"}]}': 'customAiPrompts',
        '{"customAiPrompts":[42]}': 'customAiPrompts',
      };
      cases.forEach((source, field) {
        final e = errorFor(source);
        expect(e, isNotNull, reason: source);
        expect(e!.message, contains('"$field"'), reason: source);
      });
    });

    test('non-finite numbers are rejected', () {
      final e = errorFor('{"hapticStrengthMs":1e400}');
      expect(e, isNotNull);
      expect(e!.message, contains('"hapticStrengthMs"'));
    });

    test('a malicious appToken in the file is ignored, whatever its type', () {
      for (final tokenJson in <String>[
        '"attacker-token"',
        '5',
        '{"nested":true}',
        '["x"]',
        'null',
      ]) {
        final s = decodeSettingsBackup(
          '{"language":"hi","appToken":$tokenJson}',
          currentAppToken: 'device-token',
        );
        expect(s.language, AppLanguage.hindi, reason: tokenJson);
        expect(s.appToken, 'device-token', reason: tokenJson);
      }
    });

    test('a malicious token next to bad fields never leaks into errors', () {
      final e = errorFor(
        '{"appToken":"leak-token-zz","keyPreview":"leak-token-zz"}',
      );
      expect(e, isNotNull);
      expect(e!.message, isNot(contains('leak-token-zz')));
      expect(e.toString(), isNot(contains('leak-token-zz')));
      expect(e.message, contains('"keyPreview"'));
    });

    test('a full round trip restores every exported preference', () {
      const original = SettingsModel(
        language: AppLanguage.bengali,
        bnInputMode: 'native',
        hiInputMode: 'native',
        oneHandedMode: 'RIGHT',
        keyPreview: false,
        autoCap: false,
        doubleSpacePeriod: false,
        glideTyping: false,
        amoledDark: true,
        keyBorders: true,
        themePreset: 'sunset',
        hapticStrengthMs: 35,
        clipboardExpiryHours: 1,
        resetHabitsAtMs: 1700000000000,
        themeMode: ThemeMode.dark,
        accentColorValue: 0xFF38BDF8,
        keyboardHeightFactor: 1.15,
        haptics: false,
        sound: true,
        numberRow: false,
        suggestions: false,
        autocorrect: false,
        clipboardHistoryEnabled: false,
        onboardingDone: true,
        voiceEngine: 'offline',
        hubUrl: 'https://hub.example',
        appId: 'app-9',
        appToken: 'never-exported',
        model: 'hub/balanced',
        provider: 'groq',
        tier: 'smart',
        aiUsageCount: 12,
        lastAiModel: 'llama-x',
        clipboardHistory: <String>['one', 'two'],
        pinnedClips: <String>['pin'],
        macros: <TextMacroEntry>[
          TextMacroEntry(trigger: 'omw', expansion: 'On my way!'),
        ],
        customAiPrompts: <CustomAiPrompt>[
          CustomAiPrompt(label: 'Polite', prompt: 'Make it polite'),
        ],
      );
      final back = decodeSettingsBackup(
        encodeSettingsBackup(original),
        currentAppToken: 'device-token',
      );
      expect(back.toSafeBackupJson(), equals(original.toSafeBackupJson()));
      expect(back.appToken, 'device-token');
      expect(back.voiceEngine, 'offline');
      expect(back.macros.single.expansion, 'On my way!');
      expect(back.customAiPrompts.single.label, 'Polite');
    });
  });

  group('summarizeSettingsChanges', () {
    test('identical settings report no changes', () {
      const current = SettingsModel(language: AppLanguage.hindi);
      final restored = decodeSettingsBackup(
        encodeSettingsBackup(current),
        currentAppToken: 'device-token',
      );
      final summary = summarizeSettingsChanges(current, restored);
      expect(summary.hasChanges, isFalse);
      expect(summary.changedFields, isEmpty);
      expect(summary.changedCount, 0);
      expect(summary.unchangedCount, greaterThan(20));
    });

    test('changed fields are listed by name with correct counts', () {
      const current = SettingsModel();
      final restored = decodeSettingsBackup(
        '{"keyPreview":false,"themePreset":"ocean"}',
        currentAppToken: 't',
      );
      final summary = summarizeSettingsChanges(current, restored);
      expect(summary.changedFields, <String>['keyPreview', 'themePreset']);
      expect(summary.changedCount, 2);
      expect(summary.hasChanges, isTrue);
      expect(
        summary.unchangedCount + summary.changedCount,
        const SettingsModel().toSafeBackupJson().length,
      );
    });

    test('a backup that omits hub defaults is not reported as a change', () {
      final current = const SettingsModel().withEffectiveAiDefaults();
      final restored = decodeSettingsBackup(
        '{"sound":false}',
        currentAppToken: 't',
      );
      final summary = summarizeSettingsChanges(current, restored);
      expect(summary.changedFields, isNot(contains('hubUrl')));
      expect(summary.changedFields, isNot(contains('appId')));
    });

    test('summary never contains values, raw JSON or the token', () {
      const current = SettingsModel(appToken: 'device-token-zz');
      final restored = decodeSettingsBackup(
        '{"hubUrl":"https://secret-hub-q.example",'
        '"appToken":"attacker-token-zz","clipboardHistory":["clip-secret-q"]}',
        currentAppToken: 'device-token-zz',
      );
      final summary = summarizeSettingsChanges(current, restored);
      expect(summary.changedFields, containsAll(<String>['hubUrl']));
      expect(summary.changedFields, isNot(contains('appToken')));
      final everything = <String>[
        ...summary.changedFields,
        summary.changedCount.toString(),
        summary.unchangedCount.toString(),
      ].join(' ');
      expect(everything, isNot(contains('secret-hub-q')));
      expect(everything, isNot(contains('attacker')));
      expect(everything, isNot(contains('device-token')));
      expect(everything, isNot(contains('clip-secret-q')));
    });

    test('a malicious token in the file does not create a change', () {
      const current = SettingsModel(appToken: 'device-token-zz');
      final restored = decodeSettingsBackup(
        '{"sound":true,"appToken":"attacker-token-zz"}',
        currentAppToken: 'device-token-zz',
      );
      final summary = summarizeSettingsChanges(current, restored);
      expect(summary.changedFields, <String>['sound']);
      expect(summary.changedFields, isNot(contains('appToken')));
      expect(restored.appToken, 'device-token-zz');
    });
  });

  group('settingsEntryMatches', () {
    test('empty query matches everything', () {
      expect(settingsEntryMatches('  ', <String>['Clipboard']), isTrue);
    });

    test('is case-insensitive and checks every field', () {
      expect(settingsEntryMatches('CLIP', <String>['Clipboard', 'x']), isTrue);
      expect(
        settingsEntryMatches('expiry', <String>[
          'Clipboard',
          'x',
          'pin expiry',
        ]),
        isTrue,
      );
    });

    test('requires every token to match', () {
      expect(
        settingsEntryMatches('voice mic', <String>['Voice typing', 'mic']),
        isTrue,
      );
      expect(
        settingsEntryMatches('voice theme', <String>['Voice typing', 'mic']),
        isFalse,
      );
    });
  });
}
