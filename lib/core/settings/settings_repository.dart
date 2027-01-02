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

  /// Never throws: corrupt JSON, wrong-typed stored values and incompatible
  /// legacy preference types all fall back to defaults (plus any readable
  /// legacy clipboard history).
  @override
  Future<SettingsModel> load() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      return _readStored(prefs).withEffectiveAiDefaults();
    } catch (_) {
      return const SettingsModel().withEffectiveAiDefaults();
    }
  }

  /// Persists the effective AI defaults too, so the Flutter app and the
  /// native IME read the same hub URL / App ID / token values from the JSON.
  /// Errors propagate so callers can report a failed save.
  @override
  Future<void> save(SettingsModel settings) async {
    final prefs = await SharedPreferences.getInstance();
    final effective = settings.withEffectiveAiDefaults();
    // Keep clipboardHistory inside settings_json so Kotlin reads the exact
    // same ordered JSON array without ClassCastException.
    await prefs.setString(_key, jsonEncode(effective.toJson()));
  }

  SettingsModel _readStored(SharedPreferences prefs) {
    SettingsModel model = const SettingsModel();
    try {
      final raw = prefs.getString(_key);
      if (raw != null && raw.isNotEmpty) {
        final decoded = jsonDecode(raw);
        if (decoded is Map) {
          model = SettingsModel.fromJson(Map<String, dynamic>.from(decoded));
        }
      }
    } catch (_) {
      // Corrupt or wrong-typed settings_json: keep defaults.
    }
    // One-time safe fallback if an older build stored clipboardHistory via
    // setStringList outside settings_json. Ignore incompatible types.
    if (model.clipboardHistory.isEmpty) {
      try {
        final legacy = prefs.getStringList('clipboardHistory');
        if (legacy != null && legacy.isNotEmpty) {
          model = model.copyWith(clipboardHistory: legacy);
        }
      } catch (_) {
        // Legacy key holds an incompatible type; ignore it.
      }
    }
    return model;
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
