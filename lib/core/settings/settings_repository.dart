import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

import 'settings_model.dart';

abstract class SettingsRepository {
  Future<SettingsModel> load();
  Future<void> save(SettingsModel settings);
}

/// Persists settings as a single JSON string in SharedPreferences.
///
/// The native IME reads `flutter.settings_json` from the same
/// FlutterSharedPreferences file, so Dart and Kotlin always agree.
/// The app token lives only in this app-private file on the device —
/// it is never committed to git and never logged.
class SharedPreferencesSettingsRepository implements SettingsRepository {
  static const String _key = 'settings_json';

  @override
  Future<SettingsModel> load() async {
    final prefs = await SharedPreferences.getInstance();
    final raw = prefs.getString(_key);
    if (raw == null || raw.isEmpty) {
      return const SettingsModel().withEffectiveAiDefaults();
    }
    try {
      final decoded = jsonDecode(raw);
      if (decoded is Map<String, dynamic>) {
        final model = SettingsModel.fromJson(decoded);
        // The IME stores clipboard history under the native
        // `flutter.clipboardHistory` string-set; merge it in so the
        // settings screen shows what the keyboard actually saved.
        final history = prefs.getStringList('clipboardHistory');
        final merged = history != null
            ? model.copyWith(clipboardHistory: history)
            : model;
        // Materialise build-time AI defaults (hub URL/App ID/token from
        // dart-defines) so the IME reads the same values from the JSON.
        return merged.withEffectiveAiDefaults();
      }
    } catch (_) {
      // Corrupt prefs fall back to defaults rather than crashing the app.
    }
    return const SettingsModel();
  }

  @override
  Future<void> save(SettingsModel settings) async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_key, jsonEncode(settings.toJson()));
    await prefs.setStringList('clipboardHistory', settings.clipboardHistory);
  }
}

class InMemorySettingsRepository implements SettingsRepository {
  InMemorySettingsRepository([this.value = const SettingsModel()]);

  SettingsModel value;

  @override
  Future<SettingsModel> load() async => value;

  @override
  Future<void> save(SettingsModel settings) async {
    value = settings;
  }
}
