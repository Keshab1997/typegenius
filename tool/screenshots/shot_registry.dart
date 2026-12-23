// TypeGenius AI shot registry — the one pack file that belongs to this app.
//
// Screens are rendered with the app's real themes (dark navy default,
// light variant included) and the IME MethodChannel mocked as
// "nothing set up yet". Demo settings values (hub URL, usage count) are
// fake display data so a first screenshot shows the configured state;
// no real credentials are used or needed.
//
// Roboto is loaded from the Flutter SDK that is running the test (the
// same trick shot_framework.dart uses for MaterialIcons), so this file
// carries no machine-specific paths and no font binaries.

import 'dart:io';

import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/core/theme/app_theme.dart';
import 'package:typegenius/features/home/home_screen.dart';
import 'package:typegenius/features/onboarding/onboarding_screen.dart';
import 'package:typegenius/features/settings/settings_screen.dart';
import 'package:typegenius/platform/ime_bridge.dart';

import 'shot_framework.dart';

Map<String, String> _robotoFontAssets() {
  Directory dir = File(Platform.resolvedExecutable).parent;
  for (var i = 0; i < 5; i++) {
    dir = dir.parent;
  }
  final path =
      '${dir.path}/bin/cache/artifacts/material_fonts/Roboto-Regular.ttf';
  final fonts = <String, String>{};
  if (File(path).existsSync()) fonts['Roboto'] = path;
  // Optional local Noto fonts for Bengali/Devanagari glyphs (Android ships
  // these system fonts; the test runner does not). Drop the TTFs into
  // tool/screenshots/fonts/ to get native-script labels in shots; absent
  // files are skipped, never an error.
  for (final entry in <String, String>{
    'Noto Sans Bengali': 'tool/screenshots/fonts/NotoSansBengali.ttf',
    'Noto Sans Devanagari': 'tool/screenshots/fonts/NotoSansDevanagari.ttf',
  }.entries) {
    if (File(entry.value).existsSync()) fonts[entry.key] = entry.value;
  }
  return fonts;
}

const SettingsModel _demoSettings = SettingsModel(
  onboardingDone: true,
  language: AppLanguage.bengali,
  hubUrl: 'https://your-project.supabase.co',
  appId: 'typegenius',
  appToken: '••••••••••••',
  model: 'hub/speed',
  tier: 'fast',
  aiUsageCount: 12,
  lastAiModel: 'llama-3.3-70b',
  clipboardHistory: <String>[
    'আসসালামু আলাইকুম, কেমন আছেন?',
    'Meeting at 3 PM — see you there',
    'https://example.com/invoice.pdf',
  ],
);

Future<void> _noop(SettingsModel _) async {}

final ShotEnv env = ShotEnv(
  fontAssets: _robotoFontAssets(),
  bridgeChannel: 'com.keshabstudios.typegenius/ime',
  bridgeAnswers: const <String, Object?>{
    'isImeEnabled': false,
    'isImeSelected': false,
    'isMicrophoneGranted': false,
    'requestMicrophonePermission': false,
  },
  app: (shot, home) => MaterialApp(
    debugShowCheckedModeBanner: false,
    theme: buildTypeGeniusTheme(
      brightness: Brightness.light,
      accent: AppPalette.accent,
      fontFamilyFallback: const <String>[
        'Noto Sans Bengali',
        'Noto Sans Devanagari',
      ],
    ),
    darkTheme: buildTypeGeniusTheme(
      brightness: Brightness.dark,
      accent: AppPalette.accent,
      fontFamilyFallback: const <String>[
        'Noto Sans Bengali',
        'Noto Sans Devanagari',
      ],
    ),
    themeMode: shot.dark ? ThemeMode.dark : ThemeMode.light,
    home: home,
  ),
);

final List<Shot> shots = <Shot>[
  Shot(
    name: 'onboarding',
    build: () => OnboardingScreen(
      settings: const SettingsModel(),
      onChanged: _noop,
      imeBridge: const ImeBridge(),
    ),
  ),
  Shot(
    name: 'home-dark',
    build: () => HomeScreen(
      settings: _demoSettings,
      onChanged: _noop,
      imeBridge: const ImeBridge(),
    ),
  ),
  Shot(
    name: 'home-light',
    dark: false,
    build: () => HomeScreen(
      settings: _demoSettings,
      onChanged: _noop,
      imeBridge: const ImeBridge(),
    ),
  ),
  Shot(
    name: 'settings',
    build: () => SettingsScreen(
      settings: _demoSettings,
      onChanged: _noop,
      imeBridge: const ImeBridge(),
    ),
  ),
  Shot(
    name: 'ai-settings',
    build: () => SettingsScreen(
      settings: _demoSettings,
      onChanged: _noop,
      imeBridge: const ImeBridge(),
      initialPage: SettingsPage.ai,
    ),
  ),
  Shot(
    name: 'settings-typing',
    build: () => SettingsScreen(
      settings: _demoSettings,
      onChanged: _noop,
      imeBridge: const ImeBridge(),
      initialPage: SettingsPage.typing,
    ),
  ),
  Shot(
    name: 'settings-clipboard',
    build: () => SettingsScreen(
      settings: _demoSettings,
      onChanged: _noop,
      imeBridge: const ImeBridge(),
      initialPage: SettingsPage.clipboard,
    ),
  ),
  Shot(
    name: 'settings-voice',
    build: () => SettingsScreen(
      settings: _demoSettings,
      onChanged: _noop,
      imeBridge: const ImeBridge(),
      initialPage: SettingsPage.voice,
    ),
  ),
  Shot(
    name: 'settings-privacy',
    build: () => SettingsScreen(
      settings: _demoSettings,
      onChanged: _noop,
      imeBridge: const ImeBridge(),
      initialPage: SettingsPage.privacy,
    ),
  ),
  Shot(
    name: 'settings-about',
    build: () => SettingsScreen(
      settings: _demoSettings,
      onChanged: _noop,
      imeBridge: const ImeBridge(),
      initialPage: SettingsPage.about,
    ),
  ),
  Shot(
    name: 'appearance',
    build: () => SettingsScreen(
      settings: _demoSettings,
      onChanged: _noop,
      imeBridge: const ImeBridge(),
      initialPage: SettingsPage.appearance,
    ),
  ),
];
