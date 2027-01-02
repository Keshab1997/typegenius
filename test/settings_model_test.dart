import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/core/settings/settings_repository.dart';

void main() {
  test('defaults match the product spec', () {
    const s = SettingsModel();
    expect(s.language, AppLanguage.english);
    expect(s.accentColorValue, 0xFF8B5CF6);
    expect(s.haptics, isTrue);
    expect(s.hasAiConfig, isFalse);
    expect(s.aiUsageCount, 0);
  });

  test('JSON round-trip (the shape Kotlin reads)', () {
    const original = SettingsModel(
      language: AppLanguage.bengali,
      themeMode: ThemeMode.dark,
      accentColorValue: 0xFF38BDF8,
      keyboardHeightFactor: 1.2,
      hubUrl: 'https://example.supabase.co',
      appId: 'app-1',
      appToken: 'tok',
      model: 'hub/balanced',
      tier: 'smart',
      aiUsageCount: 7,
      lastAiModel: 'llama-x',
      clipboardHistory: <String>['hello'],
      onboardingDone: true,
    );
    final restored = SettingsModel.fromJson(original.toJson());
    expect(restored.language, AppLanguage.bengali);
    expect(restored.themeMode, ThemeMode.dark);
    expect(restored.accentColorValue, 0xFF38BDF8);
    expect(restored.keyboardHeightFactor, 1.2);
    expect(restored.hasAiConfig, isTrue);
    expect(restored.model, 'hub/balanced');
    expect(restored.tier, 'smart');
    expect(restored.aiUsageCount, 7);
    expect(restored.clipboardHistory, <String>['hello']);
    expect(restored.onboardingDone, isTrue);
  });

  test('corrupt / partial JSON falls back to defaults', () {
    final restored = SettingsModel.fromJson(<String, dynamic>{
      'language': 'xx',
    });
    expect(restored.language, AppLanguage.english);
    expect(restored.model, 'auto');
  });

  test('language cycles en -> bn -> hi -> en', () {
    expect(AppLanguage.english.next, AppLanguage.bengali);
    expect(AppLanguage.bengali.next, AppLanguage.hindi);
    expect(AppLanguage.hindi.next, AppLanguage.english);
  });

  test('effective AI config falls back to build-time defaults', () {
    const s = SettingsModel();
    expect(s.effectiveHubUrl, 'https://ai-key-hub-pi.vercel.app');
    expect(s.effectiveAppId, 'typegenius');
    // No AI_HUB_APP_TOKEN dart-define in tests: token stays empty.
    expect(s.effectiveAppToken, '');
    expect(s.hasAiConfig, isFalse);
  });

  test('stored hub URL wins over the default when set', () {
    const s = SettingsModel(hubUrl: 'https://custom.example', appToken: 'tok');
    expect(s.effectiveHubUrl, 'https://custom.example');
    expect(s.effectiveAppId, 'typegenius');
    expect(s.hasAiConfig, isTrue);
    final materialised = s.withEffectiveAiDefaults();
    expect(materialised.appId, 'typegenius');
    expect(materialised.appToken, 'tok');
  });

  test('in-memory repository round-trips', () async {
    final repo = InMemorySettingsRepository();
    await repo.save(const SettingsModel(aiUsageCount: 3));
    expect((await repo.load()).aiUsageCount, 3);
  });

  test('Batch 10 IME sync fields round-trip & clamp safely', () {
    const original = SettingsModel(
      language: AppLanguage.hindi,
      bnInputMode: 'native',
      hiInputMode: 'native',
      oneHandedMode: 'LEFT',
      keyPreview: false,
      autoCap: false,
      doubleSpacePeriod: false,
      glideTyping: false,
      amoledDark: true,
      keyBorders: true,
      hapticStrengthMs: 32,
      pinnedClips: <String>['pin-1'],
      macros: <TextMacroEntry>[
        TextMacroEntry(trigger: 'omw', expansion: 'On my way!'),
      ],
    );
    final restored = SettingsModel.fromJson(original.toJson());
    expect(restored.bnInputMode, 'native');
    expect(restored.hiInputMode, 'native');
    expect(restored.oneHandedMode, 'LEFT');
    expect(restored.keyPreview, isFalse);
    expect(restored.autoCap, isFalse);
    expect(restored.doubleSpacePeriod, isFalse);
    expect(restored.glideTyping, isFalse);
    expect(restored.amoledDark, isTrue);
    expect(restored.keyBorders, isTrue);
    expect(restored.hapticStrengthMs, 32);
    expect(restored.pinnedClips, <String>['pin-1']);
    expect(restored.macros.single.trigger, 'omw');
    expect(restored.macros.single.expansion, 'On my way!');

    final clamped = SettingsModel.fromJson(<String, dynamic>{
      'hapticStrengthMs': 999,
      'bnInputMode': 'invalid',
      'oneHandedMode': 'CENTER',
    });
    expect(clamped.hapticStrengthMs, 40);
    expect(clamped.bnInputMode, 'phonetic');
    expect(clamped.oneHandedMode, 'OFF');
  });

  test('fromJson tolerates wrong types and falls back to defaults', () {
    final restored = SettingsModel.fromJson(<String, dynamic>{
      'language': 5,
      'keyPreview': 'yes',
      'hapticStrengthMs': 'fast',
      'accentColorValue': double.infinity,
      'keyboardHeightFactor': double.nan,
      'aiUsageCount': -5,
      'voiceEngine': 9,
      'themeMode': 3,
      'clipboardHistory': <dynamic>['kept', 1, null],
      'pinnedClips': 'not-a-list',
      'macros': <dynamic>[
        'bad',
        <String, dynamic>{'trigger': 1, 'expansion': 'x'},
        <String, dynamic>{'trigger': 'ok', 'expansion': 'fine'},
      ],
      'customAiPrompts': <dynamic>[
        <String, dynamic>{'label': true, 'prompt': 'p'},
      ],
    });
    expect(restored.language, AppLanguage.english);
    expect(restored.keyPreview, isTrue);
    expect(restored.hapticStrengthMs, 18);
    expect(restored.accentColorValue, 0xFF8B5CF6);
    expect(restored.keyboardHeightFactor, 1.0);
    expect(restored.aiUsageCount, 0);
    expect(restored.voiceEngine, 'google');
    expect(restored.themeMode, ThemeMode.system);
    expect(restored.clipboardHistory, <String>['kept']);
    expect(restored.pinnedClips, isEmpty);
    expect(restored.macros.single.trigger, 'ok');
    expect(restored.customAiPrompts, isEmpty);
  });

  test('voiceEngine survives the JSON round trip', () {
    const s = SettingsModel(voiceEngine: 'offline');
    expect(SettingsModel.fromJson(s.toJson()).voiceEngine, 'offline');
    expect(
      SettingsModel.fromJson(<String, dynamic>{'voiceEngine': 'x'}).voiceEngine,
      'google',
    );
  });

  test(
    'Batch 11 themePreset, clipboardExpiryHours, customAiPrompts & safe backup',
    () {
      const original = SettingsModel(
        appToken: 'secret-token-must-strip',
        themePreset: 'ocean',
        clipboardExpiryHours: 24,
        resetHabitsAtMs: 123456,
        customAiPrompts: <CustomAiPrompt>[
          CustomAiPrompt(
            label: 'Hinglish → EN',
            prompt: 'Translate to clear English',
          ),
        ],
      );
      final backup = original.toSafeBackupJson();
      expect(backup.containsKey('appToken'), isFalse);

      final restored = SettingsModel.fromJson(original.toJson());
      expect(restored.themePreset, 'ocean');
      expect(restored.clipboardExpiryHours, 24);
      expect(restored.resetHabitsAtMs, 123456);
      expect(restored.customAiPrompts.single.label, 'Hinglish → EN');

      final fallback = SettingsModel.fromJson(<String, dynamic>{
        'themePreset': 'unknown',
        'clipboardExpiryHours': 99,
      });
      expect(fallback.themePreset, 'default');
      expect(fallback.clipboardExpiryHours, 0);
    },
  );
}
