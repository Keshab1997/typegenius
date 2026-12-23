import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

import 'settings_model.dart';

abstract class SettingsRepository {
  Future<SettingsModel> load();
  Future<void> save(SettingsModel settings);
}

/// Persists settings as a single JSON string in SharedPreferences.
///
/// The native IME reads `flutter.settings_json` (including the ordered
/// `clipboardHistory` JSON array) from the same FlutterSharedPreferences
/// file, so Dart and Kotlin always agree without StringSet/String type
/// mismatches.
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
        var merged = model;
        // One-time safe fallback if an older build stored clipboardHistory
        // via setStringList outside settings_json.
        if (model.clipboardHistory.isEmpty) {
          try {
            final legacy = prefs.getStringList('clipboardHistory');
            if (legacy != null && legacy.isNotEmpty) {
              merged = model.copyWith(clipboardHistory: legacy);
            }
          } catch (_) {
            // Ignore legacy incompatible preference types.
          }
        }
        // Materialise build-time AI defaults (hub URL/App ID/token from
        // dart-defines) so the IME reads the same values from the JSON.
        return merged.withEffectiveAiDefaults();
      }
    } catch (_) {
      // Corrupt prefs fall back to defaults rather than crashing the app.
    }
    return const SettingsModel().withEffectiveAiDefaults();
  }

  @override
  Future<void> save(SettingsModel settings) async {
    final prefs = await SharedPreferences.getInstance();
    // Keep clipboardHistory inside settings_json so Kotlin reads the exact
    // same ordered JSON array without ClassCastException.
    await prefs.setString(_key, jsonEncode(settings.toJson()));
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
