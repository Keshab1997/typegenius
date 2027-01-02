import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/core/settings/settings_repository.dart';

void main() {
  group('SharedPreferencesSettingsRepository', () {
    setUp(() {
      SharedPreferences.setMockInitialValues(<String, Object>{});
    });

    test(
      'corrupt stored JSON falls back to defaults without throwing',
      () async {
        SharedPreferences.setMockInitialValues(<String, Object>{
          'settings_json': '{"language": ',
        });
        final loaded = await SharedPreferencesSettingsRepository().load();
        expect(loaded.language, AppLanguage.english);
        expect(loaded.model, 'auto');
        expect(loaded.hasAiConfig, isFalse);
      },
    );

    test('wrong-shaped stored JSON falls back to defaults', () async {
      SharedPreferences.setMockInitialValues(<String, Object>{
        'settings_json': '["not", "an", "object"]',
      });
      final loaded = await SharedPreferencesSettingsRepository().load();
      expect(loaded.language, AppLanguage.english);
      expect(loaded.keyPreview, isTrue);
    });

    test('a non-string settings_json value falls back to defaults', () async {
      SharedPreferences.setMockInitialValues(<String, Object>{
        'settings_json': 42,
      });
      final loaded = await SharedPreferencesSettingsRepository().load();
      expect(loaded.language, AppLanguage.english);
    });

    test('wrong-typed values inside valid JSON keep their defaults', () async {
      SharedPreferences.setMockInitialValues(<String, Object>{
        'settings_json': jsonEncode(<String, dynamic>{
          'language': 'hi',
          'keyPreview': 'nope',
          'hapticStrengthMs': 'fast',
          'clipboardHistory': 'not-a-list',
        }),
      });
      final loaded = await SharedPreferencesSettingsRepository().load();
      expect(loaded.language, AppLanguage.hindi);
      expect(loaded.keyPreview, isTrue);
      expect(loaded.hapticStrengthMs, 18);
      expect(loaded.clipboardHistory, isEmpty);
    });

    test(
      'legacy clipboardHistory string list is read when JSON has none',
      () async {
        SharedPreferences.setMockInitialValues(<String, Object>{
          'settings_json': jsonEncode(<String, dynamic>{'language': 'bn'}),
          'clipboardHistory': <String>['first', 'second'],
        });
        final loaded = await SharedPreferencesSettingsRepository().load();
        expect(loaded.language, AppLanguage.bengali);
        expect(loaded.clipboardHistory, <String>['first', 'second']);
      },
    );

    test(
      'legacy clipboardHistory is read when settings_json is absent',
      () async {
        SharedPreferences.setMockInitialValues(<String, Object>{
          'clipboardHistory': <String>['only'],
        });
        final loaded = await SharedPreferencesSettingsRepository().load();
        expect(loaded.clipboardHistory, <String>['only']);
      },
    );

    test('an incompatible legacy clipboardHistory type is ignored', () async {
      SharedPreferences.setMockInitialValues(<String, Object>{
        'settings_json': jsonEncode(<String, dynamic>{'language': 'hi'}),
        'clipboardHistory': 7,
      });
      final loaded = await SharedPreferencesSettingsRepository().load();
      expect(loaded.language, AppLanguage.hindi);
      expect(loaded.clipboardHistory, isEmpty);
    });

    test('an incompatible legacy type does not block valid settings', () async {
      SharedPreferences.setMockInitialValues(<String, Object>{
        'settings_json': jsonEncode(<String, dynamic>{
          'themePreset': 'ocean',
          'clipboardHistory': <String>['from-json'],
        }),
        'clipboardHistory': true,
      });
      final loaded = await SharedPreferencesSettingsRepository().load();
      expect(loaded.themePreset, 'ocean');
      expect(loaded.clipboardHistory, <String>['from-json']);
    });

    test(
      'save persists the effective AI defaults into settings_json',
      () async {
        final repo = SharedPreferencesSettingsRepository();
        await repo.save(
          const SettingsModel(appToken: 'tok-1', aiUsageCount: 4),
        );

        final prefs = await SharedPreferences.getInstance();
        final stored = jsonDecode(
          prefs.getString('settings_json')!,
        ) as Map<String, dynamic>;
        expect(stored['hubUrl'], 'https://ai-key-hub-pi.vercel.app');
        expect(stored['appId'], 'typegenius');
        expect(stored['appToken'], 'tok-1');
        expect(stored['aiUsageCount'], 4);
      },
    );

    test('a normal save and load round trip keeps every preference', () async {
      final repo = SharedPreferencesSettingsRepository();
      const original = SettingsModel(
        language: AppLanguage.hindi,
        themePreset: 'forest',
        keyPreview: false,
        hapticStrengthMs: 25,
        clipboardExpiryHours: 24,
        voiceEngine: 'offline',
        appToken: 'round-trip-token',
        model: 'hub/balanced',
        tier: 'smart',
        clipboardHistory: <String>['a', 'b'],
        pinnedClips: <String>['p'],
        macros: <TextMacroEntry>[
          TextMacroEntry(trigger: 'omw', expansion: 'On my way!'),
        ],
        customAiPrompts: <CustomAiPrompt>[
          CustomAiPrompt(label: 'Polite', prompt: 'Make it polite'),
        ],
      );
      await repo.save(original);
      final loaded = await SharedPreferencesSettingsRepository().load();

      expect(loaded.language, AppLanguage.hindi);
      expect(loaded.themePreset, 'forest');
      expect(loaded.keyPreview, isFalse);
      expect(loaded.hapticStrengthMs, 25);
      expect(loaded.clipboardExpiryHours, 24);
      expect(loaded.voiceEngine, 'offline');
      expect(loaded.appToken, 'round-trip-token');
      expect(loaded.model, 'hub/balanced');
      expect(loaded.tier, 'smart');
      expect(loaded.clipboardHistory, <String>['a', 'b']);
      expect(loaded.pinnedClips, <String>['p']);
      expect(loaded.macros.single.expansion, 'On my way!');
      expect(loaded.customAiPrompts.single.label, 'Polite');
    });

    test('the in-memory repository still satisfies the interface', () async {
      final repo = InMemorySettingsRepository();
      await repo.save(const SettingsModel(sound: true));
      expect((await repo.load()).sound, isTrue);
    });
  });
}
