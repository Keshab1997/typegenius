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

  test('in-memory repository round-trips', () async {
    final repo = InMemorySettingsRepository();
    await repo.save(const SettingsModel(aiUsageCount: 3));
    expect((await repo.load()).aiUsageCount, 3);
  });
}
