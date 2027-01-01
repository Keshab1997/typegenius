import 'package:material_ui/material_ui.dart';

import '../ai/ai_hub_defaults.dart';

/// Languages TypeGenius can type / translate between.
enum AppLanguage {
  english('en', 'English', 'English', 'en_US'),
  bengali('bn', 'Bengali', 'বাংলা', 'bn_IN'),
  hindi('hi', 'Hindi', 'हिन्दी', 'hi_IN');

  const AppLanguage(this.code, this.label, this.nativeLabel, this.localeTag);

  final String code;
  final String label;
  final String nativeLabel;
  final String localeTag;

  static AppLanguage fromCode(String? code) {
    for (final value in AppLanguage.values) {
      if (value.code == code) return value;
    }
    return AppLanguage.english;
  }

  AppLanguage get next =>
      AppLanguage.values[(index + 1) % AppLanguage.values.length];
}

/// Custom text-expander shortcut synced with the native Kotlin IME.
@immutable
class TextMacroEntry {
  const TextMacroEntry({required this.trigger, required this.expansion});

  final String trigger;
  final String expansion;

  Map<String, dynamic> toJson() => <String, dynamic>{
    'trigger': trigger,
    'expansion': expansion,
  };

  factory TextMacroEntry.fromJson(Map<String, dynamic> json) => TextMacroEntry(
    trigger: (json['trigger'] as String? ?? '').trim(),
    expansion: (json['expansion'] as String? ?? '').trim(),
  );
}

/// Custom AI rewrite chip synced with the native IME AI Magic panel.
@immutable
class CustomAiPrompt {
  const CustomAiPrompt({required this.label, required this.prompt});

  final String label;
  final String prompt;

  Map<String, dynamic> toJson() => <String, dynamic>{
    'label': label,
    'prompt': prompt,
  };

  factory CustomAiPrompt.fromJson(Map<String, dynamic> json) => CustomAiPrompt(
    label: (json['label'] as String? ?? '').trim(),
    prompt: (json['prompt'] as String? ?? '').trim(),
  );
}

/// All user-facing preferences. Serialised as one JSON string under the
/// `settings_json` key so the native Kotlin IME can read the exact same
/// file (`FlutterSharedPreferences.xml`, key `flutter.settings_json`).
@immutable
class SettingsModel {
  const SettingsModel({
    this.language = AppLanguage.english,
    this.bnInputMode = 'phonetic',
    this.hiInputMode = 'phonetic',
    this.oneHandedMode = 'OFF',
    this.keyPreview = true,
    this.autoCap = true,
    this.doubleSpacePeriod = true,
    this.glideTyping = true,
    this.amoledDark = false,
    this.keyBorders = false,
    this.themePreset = 'default',
    this.hapticStrengthMs = 18,
    this.clipboardExpiryHours = 0,
    this.resetHabitsAtMs = 0,
    this.themeMode = ThemeMode.system,
    this.accentColorValue = 0xFF8B5CF6,
    this.keyboardHeightFactor = 1.0,
    this.haptics = true,
    this.sound = false,
    this.numberRow = true,
    this.suggestions = true,
    this.autocorrect = true,
    this.clipboardHistoryEnabled = true,
    this.onboardingDone = false,
    this.voiceEngine = 'google',
    // AI Key Hub (Connected App) configuration materialised from the
    // build-time defaults (see AiHubDefaults) at load. Users never type
    // credentials into Settings; the token comes from a dart-define /
    // CI secret and is never committed to git.
    this.hubUrl = '',
    this.appId = '',
    this.appToken = '',
    this.model = 'auto',
    this.provider = '',
    this.tier = 'fast',
    this.aiUsageCount = 0,
    this.lastAiModel = '',
    this.clipboardHistory = const <String>[],
    this.pinnedClips = const <String>[],
    this.macros = const <TextMacroEntry>[],
    this.customAiPrompts = const <CustomAiPrompt>[],
  });

  final AppLanguage language;
  final String bnInputMode; // 'phonetic' or 'native'
  final String hiInputMode; // 'phonetic' or 'native'
  final String oneHandedMode; // 'OFF', 'LEFT', 'RIGHT'
  final bool keyPreview;
  final bool autoCap;
  final bool doubleSpacePeriod;
  final bool glideTyping;
  final bool amoledDark;
  final bool keyBorders;
  final String themePreset; // 'default', 'amoled', 'ocean', 'forest', 'sunset'
  final int hapticStrengthMs;
  final int clipboardExpiryHours; // 0 = never, 1 = 1h, 24 = 24h
  final int resetHabitsAtMs;
  final ThemeMode themeMode;
  final int accentColorValue;
  final double keyboardHeightFactor;
  final bool haptics;
  final bool sound;
  final bool numberRow;
  final bool suggestions;
  final bool autocorrect;
  final bool clipboardHistoryEnabled;
  final bool onboardingDone;

  /// Which engine the keyboard mic uses: 'google' (Android speech recognizer)
  /// or 'offline' (on-device tinyasr models, downloaded on demand).
  final String voiceEngine;

  final String hubUrl;
  final String appId;
  final String appToken;
  final String model;
  final String provider;
  final String tier;

  final int aiUsageCount;
  final String lastAiModel;
  final List<String> clipboardHistory;
  final List<String> pinnedClips;
  final List<TextMacroEntry> macros;
  final List<CustomAiPrompt> customAiPrompts;

  /// Build-time token wins over any stored value so rotating the CI
  /// secret takes effect with the next build; URL/App ID fall back to
  /// the stored value when the user build set none.
  String get effectiveHubUrl {
    final stored = hubUrl.trim();
    return stored.isNotEmpty ? stored : AiHubDefaults.hubUrl;
  }

  String get effectiveAppId {
    final stored = appId.trim();
    return stored.isNotEmpty ? stored : AiHubDefaults.appId;
  }

  String get effectiveAppToken {
    final define = AiHubDefaults.appToken.trim();
    return define.isNotEmpty ? define : appToken.trim();
  }

  bool get hasAiConfig =>
      effectiveHubUrl.isNotEmpty &&
      effectiveAppId.isNotEmpty &&
      effectiveAppToken.isNotEmpty;

  /// Copy with the effective AI config materialised, so the JSON blob
  /// (which the native IME reads) always carries the build's values.
  SettingsModel withEffectiveAiDefaults() => copyWith(
    hubUrl: effectiveHubUrl,
    appId: effectiveAppId,
    appToken: effectiveAppToken,
  );

  SettingsModel copyWith({
    AppLanguage? language,
    String? bnInputMode,
    String? hiInputMode,
    String? oneHandedMode,
    bool? keyPreview,
    bool? autoCap,
    bool? doubleSpacePeriod,
    bool? glideTyping,
    bool? amoledDark,
    bool? keyBorders,
    String? themePreset,
    int? hapticStrengthMs,
    int? clipboardExpiryHours,
    int? resetHabitsAtMs,
    ThemeMode? themeMode,
    int? accentColorValue,
    double? keyboardHeightFactor,
    bool? haptics,
    bool? sound,
    bool? numberRow,
    bool? suggestions,
    bool? autocorrect,
    bool? clipboardHistoryEnabled,
    bool? onboardingDone,
    String? voiceEngine,
    String? hubUrl,
    String? appId,
    String? appToken,
    String? model,
    String? provider,
    String? tier,
    int? aiUsageCount,
    String? lastAiModel,
    List<String>? clipboardHistory,
    List<String>? pinnedClips,
    List<TextMacroEntry>? macros,
    List<CustomAiPrompt>? customAiPrompts,
  }) {
    return SettingsModel(
      language: language ?? this.language,
      bnInputMode: bnInputMode ?? this.bnInputMode,
      hiInputMode: hiInputMode ?? this.hiInputMode,
      oneHandedMode: oneHandedMode ?? this.oneHandedMode,
      keyPreview: keyPreview ?? this.keyPreview,
      autoCap: autoCap ?? this.autoCap,
      doubleSpacePeriod: doubleSpacePeriod ?? this.doubleSpacePeriod,
      glideTyping: glideTyping ?? this.glideTyping,
      amoledDark: amoledDark ?? this.amoledDark,
      keyBorders: keyBorders ?? this.keyBorders,
      themePreset: themePreset ?? this.themePreset,
      hapticStrengthMs: hapticStrengthMs ?? this.hapticStrengthMs,
      clipboardExpiryHours: clipboardExpiryHours ?? this.clipboardExpiryHours,
      resetHabitsAtMs: resetHabitsAtMs ?? this.resetHabitsAtMs,
      themeMode: themeMode ?? this.themeMode,
      accentColorValue: accentColorValue ?? this.accentColorValue,
      keyboardHeightFactor: keyboardHeightFactor ?? this.keyboardHeightFactor,
      haptics: haptics ?? this.haptics,
      sound: sound ?? this.sound,
      numberRow: numberRow ?? this.numberRow,
      suggestions: suggestions ?? this.suggestions,
      autocorrect: autocorrect ?? this.autocorrect,
      clipboardHistoryEnabled:
          clipboardHistoryEnabled ?? this.clipboardHistoryEnabled,
      onboardingDone: onboardingDone ?? this.onboardingDone,
      voiceEngine: voiceEngine ?? this.voiceEngine,
      hubUrl: hubUrl ?? this.hubUrl,
      appId: appId ?? this.appId,
      appToken: appToken ?? this.appToken,
      model: model ?? this.model,
      provider: provider ?? this.provider,
      tier: tier ?? this.tier,
      aiUsageCount: aiUsageCount ?? this.aiUsageCount,
      lastAiModel: lastAiModel ?? this.lastAiModel,
      clipboardHistory: clipboardHistory ?? this.clipboardHistory,
      pinnedClips: pinnedClips ?? this.pinnedClips,
      macros: macros ?? this.macros,
      customAiPrompts: customAiPrompts ?? this.customAiPrompts,
    );
  }

  /// Safe export payload for Backup/Restore — intentionally strips appToken.
  Map<String, dynamic> toSafeBackupJson() => toJson()..remove('appToken');

  Map<String, dynamic> toJson() => <String, dynamic>{
    'language': language.code,
    'bnInputMode': bnInputMode,
    'hiInputMode': hiInputMode,
    'oneHandedMode': oneHandedMode,
    'keyPreview': keyPreview,
    'autoCap': autoCap,
    'doubleSpacePeriod': doubleSpacePeriod,
    'glideTyping': glideTyping,
    'amoledDark': amoledDark,
    'keyBorders': keyBorders,
    'themePreset': themePreset,
    'hapticStrengthMs': hapticStrengthMs,
    'clipboardExpiryHours': clipboardExpiryHours,
    'resetHabitsAtMs': resetHabitsAtMs,
    'themeMode': themeMode.name,
    'accentColorValue': accentColorValue,
    'keyboardHeightFactor': keyboardHeightFactor,
    'haptics': haptics,
    'sound': sound,
    'numberRow': numberRow,
    'suggestions': suggestions,
    'autocorrect': autocorrect,
    'clipboardHistoryEnabled': clipboardHistoryEnabled,
    'onboardingDone': onboardingDone,
    'voiceEngine': voiceEngine,
    'hubUrl': hubUrl,
    'appId': appId,
    'appToken': appToken,
    'model': model,
    'provider': provider,
    'tier': tier,
    'aiUsageCount': aiUsageCount,
    'lastAiModel': lastAiModel,
    'clipboardHistory': clipboardHistory,
    'pinnedClips': pinnedClips,
    'macros': macros.map((e) => e.toJson()).toList(),
    'customAiPrompts': customAiPrompts.map((e) => e.toJson()).toList(),
  };

  factory SettingsModel.fromJson(Map<String, dynamic> json) {
    ThemeMode mode = ThemeMode.system;
    for (final value in ThemeMode.values) {
      if (value.name == json['themeMode']) mode = value;
    }
    final rawHistory = json['clipboardHistory'];
    final rawPinned = json['pinnedClips'];
    final rawMacros = json['macros'];
    final rawPrompts = json['customAiPrompts'];
    final parsedMacros = <TextMacroEntry>[];
    if (rawMacros is List) {
      for (final item in rawMacros) {
        if (item is Map) {
          final entry = TextMacroEntry.fromJson(
            Map<String, dynamic>.from(item),
          );
          if (entry.trigger.isNotEmpty && entry.expansion.isNotEmpty) {
            parsedMacros.add(entry);
          }
        }
      }
    }
    final parsedPrompts = <CustomAiPrompt>[];
    if (rawPrompts is List) {
      for (final item in rawPrompts) {
        if (item is Map) {
          final entry = CustomAiPrompt.fromJson(
            Map<String, dynamic>.from(item),
          );
          if (entry.label.isNotEmpty && entry.prompt.isNotEmpty) {
            parsedPrompts.add(entry);
          }
        }
      }
    }
    final rawBnMode = json['bnInputMode'] as String?;
    final rawHiMode = json['hiInputMode'] as String?;
    final rawOneHand = json['oneHandedMode'] as String?;
    final rawPreset = json['themePreset'] as String?;
    const validPresets = <String>{
      'default',
      'amoled',
      'ocean',
      'forest',
      'sunset',
    };
    final rawExpiry = (json['clipboardExpiryHours'] as num?)?.toInt() ?? 0;
    return SettingsModel(
      language: AppLanguage.fromCode(json['language'] as String?),
      bnInputMode: rawBnMode == 'native' ? 'native' : 'phonetic',
      hiInputMode: rawHiMode == 'native' ? 'native' : 'phonetic',
      oneHandedMode: (rawOneHand == 'LEFT' || rawOneHand == 'RIGHT')
          ? rawOneHand!
          : 'OFF',
      keyPreview: json['keyPreview'] as bool? ?? true,
      autoCap: json['autoCap'] as bool? ?? true,
      doubleSpacePeriod: json['doubleSpacePeriod'] as bool? ?? true,
      glideTyping: json['glideTyping'] as bool? ?? true,
      amoledDark: json['amoledDark'] as bool? ?? false,
      keyBorders: json['keyBorders'] as bool? ?? false,
      themePreset: validPresets.contains(rawPreset) ? rawPreset! : 'default',
      hapticStrengthMs: ((json['hapticStrengthMs'] as num?)?.toInt() ?? 18)
          .clamp(10, 40),
      clipboardExpiryHours: (rawExpiry == 1 || rawExpiry == 24) ? rawExpiry : 0,
      resetHabitsAtMs: (json['resetHabitsAtMs'] as num?)?.toInt() ?? 0,
      themeMode: mode,
      accentColorValue:
          (json['accentColorValue'] as num?)?.toInt() ?? 0xFF8B5CF6,
      keyboardHeightFactor:
          (json['keyboardHeightFactor'] as num?)?.toDouble() ?? 1.0,
      haptics: json['haptics'] as bool? ?? true,
      sound: json['sound'] as bool? ?? false,
      numberRow: json['numberRow'] as bool? ?? true,
      suggestions: json['suggestions'] as bool? ?? true,
      autocorrect: json['autocorrect'] as bool? ?? true,
      clipboardHistoryEnabled: json['clipboardHistoryEnabled'] as bool? ?? true,
      onboardingDone: json['onboardingDone'] as bool? ?? false,
      voiceEngine: (json['voiceEngine'] as String?) == 'offline' ? 'offline' : 'google',
      hubUrl: json['hubUrl'] as String? ?? '',
      appId: json['appId'] as String? ?? '',
      appToken: json['appToken'] as String? ?? '',
      model: json['model'] as String? ?? 'auto',
      provider: json['provider'] as String? ?? '',
      tier: json['tier'] as String? ?? 'fast',
      aiUsageCount: (json['aiUsageCount'] as num?)?.toInt() ?? 0,
      lastAiModel: json['lastAiModel'] as String? ?? '',
      clipboardHistory: rawHistory is List
          ? rawHistory.map((e) => e.toString()).toList()
          : const <String>[],
      pinnedClips: rawPinned is List
          ? rawPinned.map((e) => e.toString()).toList()
          : const <String>[],
      macros: parsedMacros,
      customAiPrompts: parsedPrompts,
    );
  }
}
