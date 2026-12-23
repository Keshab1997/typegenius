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

/// All user-facing preferences. Serialised as one JSON string under the
/// `settings_json` key so the native Kotlin IME can read the exact same
/// file (`FlutterSharedPreferences.xml`, key `flutter.settings_json`).
@immutable
class SettingsModel {
  const SettingsModel({
    this.language = AppLanguage.english,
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
  });

  final AppLanguage language;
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

  final String hubUrl;
  final String appId;
  final String appToken;
  final String model;
  final String provider;
  final String tier;

  final int aiUsageCount;
  final String lastAiModel;
  final List<String> clipboardHistory;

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
    String? hubUrl,
    String? appId,
    String? appToken,
    String? model,
    String? provider,
    String? tier,
    int? aiUsageCount,
    String? lastAiModel,
    List<String>? clipboardHistory,
  }) {
    return SettingsModel(
      language: language ?? this.language,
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
      hubUrl: hubUrl ?? this.hubUrl,
      appId: appId ?? this.appId,
      appToken: appToken ?? this.appToken,
      model: model ?? this.model,
      provider: provider ?? this.provider,
      tier: tier ?? this.tier,
      aiUsageCount: aiUsageCount ?? this.aiUsageCount,
      lastAiModel: lastAiModel ?? this.lastAiModel,
      clipboardHistory: clipboardHistory ?? this.clipboardHistory,
    );
  }

  Map<String, dynamic> toJson() => <String, dynamic>{
    'language': language.code,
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
    'hubUrl': hubUrl,
    'appId': appId,
    'appToken': appToken,
    'model': model,
    'provider': provider,
    'tier': tier,
    'aiUsageCount': aiUsageCount,
    'lastAiModel': lastAiModel,
    'clipboardHistory': clipboardHistory,
  };

  factory SettingsModel.fromJson(Map<String, dynamic> json) {
    ThemeMode mode = ThemeMode.system;
    for (final value in ThemeMode.values) {
      if (value.name == json['themeMode']) mode = value;
    }
    final rawHistory = json['clipboardHistory'];
    return SettingsModel(
      language: AppLanguage.fromCode(json['language'] as String?),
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
    );
  }
}
