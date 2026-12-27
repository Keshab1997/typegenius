import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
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
