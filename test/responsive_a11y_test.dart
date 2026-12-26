import 'dart:io';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/core/theme/app_theme.dart';
import 'package:typegenius/features/home/home_screen.dart';
import 'package:typegenius/features/onboarding/onboarding_screen.dart';
import 'package:typegenius/features/settings/settings_screen.dart';
import 'package:typegenius/platform/ime_bridge.dart';

/// Responsive + accessibility sweep: every screen must lay out without
/// overflow at a narrow 320x640 viewport with 1.3x text scaling, in light,
/// dark and AMOLED themes. Any RenderFlex/RenderBox overflow surfaces as a
/// FlutterError during pump, which [WidgetTester.takeException] captures.

class _FakeImeBridge extends ImeBridge {
  @override
  Future<bool> isKeyboardEnabled() async => true;
  @override
  Future<bool> isKeyboardSelected() async => true;
  @override
  Future<void> openKeyboardSettings() async {}
  @override
  Future<void> showKeyboardPicker() async {}
  @override
  Future<bool> isMicrophoneGranted() async => true;
  @override
  Future<bool> requestMicrophonePermission() async => true;
}

enum _Variant { light, dark, amoled }

ThemeData _theme(_Variant variant) => switch (variant) {
  _Variant.light => buildTypeGeniusTheme(
    brightness: Brightness.light,
    accent: AppPalette.accent,
  ),
  _Variant.dark => buildTypeGeniusTheme(
    brightness: Brightness.dark,
    accent: AppPalette.accent,
  ),
  _Variant.amoled => buildTypeGeniusTheme(
    brightness: Brightness.dark,
    accent: AppPalette.accent,
    amoled: true,
  ),
};

Widget _wrap(Widget child, _Variant variant) => MaterialApp(
  debugShowCheckedModeBanner: false,
  theme: _theme(variant),
  home: MediaQuery(
    data: const MediaQueryData(textScaler: TextScaler.linear(1.3)),
    child: child,
  ),
);

/// Representative settings so every list/section renders (not just empties).
const _settings = SettingsModel(
  appToken: 'build-token',
  aiUsageCount: 12,
  lastAiModel: 'hub/balanced',
  clipboardHistory: <String>['one clip', 'two clip'],
  pinnedClips: <String>['keep me'],
  customAiPrompts: <CustomAiPrompt>[
    CustomAiPrompt(label: 'Hinglish → EN', prompt: 'Translate to English'),
  ],
);

Future<void> _noop(SettingsModel _) async {}

/// Pumps [child] at 320x640 with 1.3x text, then scrolls the whole page
/// top-to-bottom and back, asserting no layout exception at any step.
Future<void> _pumpNarrowAndScroll(
  WidgetTester tester,
  Widget child,
  _Variant variant,
) async {
  tester.view.physicalSize = const Size(320, 640);
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);

  await tester.pumpWidget(_wrap(child, variant));
  await tester.pumpAndSettle();
  expect(
    tester.takeException(),
    isNull,
    reason: 'initial layout overflow (${variant.name})',
  );

  final scrollable = find.byType(Scrollable).first;
  for (var step = 0; step < 14; step++) {
    await tester.drag(scrollable, const Offset(0, -320));
    await tester.pump(const Duration(milliseconds: 100));
    expect(
      tester.takeException(),
      isNull,
      reason: 'overflow after scroll step $step (${variant.name})',
    );
  }
  // Jump back to the top so the header row is re-laid-out too.
  await tester.drag(scrollable, const Offset(0, 4000));
  await tester.pump(const Duration(milliseconds: 100));
  expect(
    tester.takeException(),
    isNull,
    reason: 'overflow after scroll back to top (${variant.name})',
  );
}

/// Loads the SDK's real Roboto so text metrics match a device. Without this
/// the test runner falls back to the Ahem test font (every glyph 1em wide),
/// which overflows rows that fit fine with Roboto. Mirrors
/// tool/screenshots/shot_registry.dart; missing files are skipped.
Future<void> _loadRoboto() async {
  Directory dir = File(Platform.resolvedExecutable).parent;
  for (var i = 0; i < 5; i++) {
    dir = dir.parent;
  }
  final base = '${dir.path}/bin/cache/artifacts/material_fonts';
  final loader = FontLoader('Roboto');
  for (final file in <String>[
    'Roboto-Regular.ttf',
    'Roboto-Medium.ttf',
    'Roboto-Bold.ttf',
  ]) {
    final f = File('$base/$file');
    if (f.existsSync()) {
      loader.addFont(
        Future<ByteData>.value(ByteData.sublistView(await f.readAsBytes())),
      );
    }
  }
  await loader.load();
}

void main() {
  setUpAll(_loadRoboto);

  for (final page in SettingsPage.values) {
    for (final variant in _Variant.values) {
      testWidgets(
        'settings ${page.name} @ 320px, 1.3x text, ${variant.name}: no overflow',
        (tester) async {
          await _pumpNarrowAndScroll(
            tester,
            SettingsScreen(
              settings: _settings,
              onChanged: _noop,
              imeBridge: _FakeImeBridge(),
              initialPage: page,
            ),
            variant,
          );
        },
      );
    }
  }

  for (final variant in _Variant.values) {
    testWidgets('home @ 320px, 1.3x text, ${variant.name}: no overflow', (
      tester,
    ) async {
      await _pumpNarrowAndScroll(
        tester,
        HomeScreen(
          settings: _settings,
          onChanged: _noop,
          imeBridge: _FakeImeBridge(),
        ),
        variant,
      );
    });

    testWidgets('onboarding @ 320px, 1.3x text, ${variant.name}: no overflow', (
      tester,
    ) async {
      await _pumpNarrowAndScroll(
        tester,
        OnboardingScreen(
          settings: _settings,
          onChanged: _noop,
          imeBridge: _FakeImeBridge(),
        ),
        variant,
      );
    });
  }
}
