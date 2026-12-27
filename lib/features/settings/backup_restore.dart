import 'dart:convert';

import '../../core/settings/settings_model.dart';

/// Thrown when a settings backup cannot be decoded. The message is safe to
/// show to the user and never echoes the raw input or any credential value.
class SettingsBackupException implements Exception {
  const SettingsBackupException(this.message);

  final String message;

  @override
  String toString() => 'SettingsBackupException: $message';
}

/// Upper bound on accepted backup size (characters). Real backups are a few
/// KB; anything far larger is almost certainly the wrong paste.
const int kMaxSettingsBackupLength = 512 * 1024;

/// Expected JSON type for each key a backup may carry. Unknown keys are
/// ignored; known keys with the wrong type are rejected with a clear error.
const Map<String, Type> _expectedTypes = <String, Type>{
  'language': String,
  'bnInputMode': String,
  'hiInputMode': String,
  'oneHandedMode': String,
  'keyPreview': bool,
  'autoCap': bool,
  'doubleSpacePeriod': bool,
  'glideTyping': bool,
  'amoledDark': bool,
  'keyBorders': bool,
  'themePreset': String,
  'hapticStrengthMs': num,
  'clipboardExpiryHours': num,
  'resetHabitsAtMs': num,
  'themeMode': String,
  'accentColorValue': num,
  'keyboardHeightFactor': num,
  'haptics': bool,
  'sound': bool,
  'numberRow': bool,
  'suggestions': bool,
  'autocorrect': bool,
  'clipboardHistoryEnabled': bool,
  'onboardingDone': bool,
  'hubUrl': String,
  'appId': String,
  'model': String,
  'provider': String,
  'tier': String,
  'aiUsageCount': num,
  'lastAiModel': String,
  'clipboardHistory': List,
  'pinnedClips': List,
  'macros': List,
  'customAiPrompts': List,
};

/// Encodes [settings] as pretty-printed JSON that is safe to export.
/// The AI token is always stripped (see [SettingsModel.toSafeBackupJson]).
String encodeSettingsBackup(SettingsModel settings) {
  final map = settings.toSafeBackupJson()..remove('appToken');
  return const JsonEncoder.withIndent('  ').convert(map);
}

/// Decodes and validates a settings backup produced by [encodeSettingsBackup]
/// (or a hand-edited copy of it).
///
/// The returned model always carries [currentAppToken] — any `appToken` in
/// the source is ignored, so restoring never overwrites or leaks the token.
///
/// Throws [SettingsBackupException] with a user-readable message when the
/// input is empty, too large, not a JSON object, contains no recognised
/// settings, or has a known key with the wrong type.
SettingsModel decodeSettingsBackup(
  String source, {
  required String currentAppToken,
}) {
  final text = source.trim();
  if (text.isEmpty) {
    throw const SettingsBackupException('Backup is empty.');
  }
  if (text.length > kMaxSettingsBackupLength) {
    throw const SettingsBackupException('Backup is too large to restore.');
  }

  final Object? decoded;
  try {
    decoded = jsonDecode(text);
  } on FormatException {
    throw const SettingsBackupException(
      'Backup is not valid JSON. Check for missing quotes, commas or braces.',
    );
  }
  if (decoded is! Map) {
    throw const SettingsBackupException(
      'Backup must be a JSON object like {"language": "en"}.',
    );
  }

  final map = Map<String, dynamic>.from(decoded)..remove('appToken');

  var recognised = 0;
  for (final entry in _expectedTypes.entries) {
    if (!map.containsKey(entry.key)) continue;
    recognised++;
    final value = map[entry.key];
    if (value == null) {
      map.remove(entry.key);
      continue;
    }
    if (!_matchesType(value, entry.value)) {
      final expected = _describe(entry.value);
      throw SettingsBackupException(
        'Field "${entry.key}" should be $expected.',
      );
    }
  }
  if (recognised == 0) {
    throw const SettingsBackupException(
      'No recognised settings found in this backup.',
    );
  }

  // Preserve the device's current token; never trust one from the file.
  map['appToken'] = currentAppToken;
  return SettingsModel.fromJson(map);
}

bool _matchesType(Object value, Type type) {
  if (type == String) return value is String;
  if (type == bool) return value is bool;
  if (type == num) return value is num;
  if (type == List) return value is List;
  return false;
}

String _describe(Type type) {
  if (type == String) return 'text';
  if (type == bool) return 'true or false';
  if (type == num) return 'a number';
  if (type == List) return 'a list';
  return 'a valid value';
}
