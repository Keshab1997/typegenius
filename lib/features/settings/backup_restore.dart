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

/// Expected JSON type for each key a backup may carry. Must cover every key
/// emitted by [SettingsModel.toJson] (except `appToken`, which is never
/// exported or imported). Unknown keys are ignored; known keys with the wrong
/// type are rejected with a clear error.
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
  'voiceEngine': String,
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
/// settings, or has a known key (or a nested entry of a known list) with the
/// wrong type. Error messages name the field only, never its value.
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

  final map = <String, dynamic>{};
  decoded.forEach((key, value) {
    if (key is String) map[key] = value;
  });
  // Never trust a token from the file, whatever its type.
  map.remove('appToken');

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

  _validateNestedLists(map);

  // Preserve the device's current token; never trust one from the file.
  map['appToken'] = currentAppToken;
  return SettingsModel.fromJson(map);
}

/// Checks the entries of nested lists so that a malformed item is reported
/// as a [SettingsBackupException] instead of being silently coerced or
/// causing a raw cast error later.
void _validateNestedLists(Map<String, dynamic> map) {
  for (final key in const <String>['clipboardHistory', 'pinnedClips']) {
    final list = map[key];
    if (list is! List) continue;
    for (final item in list) {
      if (item is! String) {
        throw SettingsBackupException(
          'Field "$key" must contain only text entries.',
        );
      }
    }
  }

  _validateObjectList(map, 'macros', const <String>['trigger', 'expansion']);
  _validateObjectList(map, 'customAiPrompts', const <String>[
    'label',
    'prompt',
  ]);
}

void _validateObjectList(
  Map<String, dynamic> map,
  String key,
  List<String> textFields,
) {
  final list = map[key];
  if (list is! List) return;
  for (final item in list) {
    if (item is! Map) {
      throw SettingsBackupException(
        'Field "$key" must contain only objects with text fields.',
      );
    }
    for (final field in textFields) {
      final value = item[field];
      if (value != null && value is! String) {
        throw SettingsBackupException(
          'Field "$key" must contain only objects with text fields.',
        );
      }
    }
  }
}

bool _matchesType(Object value, Type type) {
  if (type == String) return value is String;
  if (type == bool) return value is bool;
  // Reject NaN / Infinity (e.g. from an out-of-range literal like 1e400).
  if (type == num) return value is num && value.isFinite;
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

/// Value-free summary of what restoring a backup would change. Holds field
/// names and counts only: never values, raw JSON, or tokens.
class SettingsChangeSummary {
  const SettingsChangeSummary({
    required this.changedFields,
    required this.unchangedCount,
  });

  /// Names of settings fields whose stored value would differ.
  final List<String> changedFields;

  /// Number of fields that would stay the same.
  final int unchangedCount;

  int get changedCount => changedFields.length;

  bool get hasChanges => changedFields.isNotEmpty;
}

/// Compares [current] with a decoded [restored] model and reports which
/// fields would change. Both sides use their effective AI defaults, so a
/// backup that omits build-time hub settings does not look like a change.
/// The app token is never compared or reported.
SettingsChangeSummary summarizeSettingsChanges(
  SettingsModel current,
  SettingsModel restored,
) {
  final before = current.withEffectiveAiDefaults().toSafeBackupJson();
  final after = restored.withEffectiveAiDefaults().toSafeBackupJson();
  final changed = <String>[];
  var unchanged = 0;
  for (final key in before.keys) {
    if (key == 'appToken') continue;
    if (jsonEncode(before[key]) == jsonEncode(after[key])) {
      unchanged++;
    } else {
      changed.add(key);
    }
  }
  return SettingsChangeSummary(
    changedFields: List<String>.unmodifiable(changed),
    unchangedCount: unchanged,
  );
}
