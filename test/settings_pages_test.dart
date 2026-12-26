import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/core/widgets/keyboard_preview.dart';
import 'package:typegenius/core/widgets/tg_components.dart';
import 'package:typegenius/features/settings/settings_screen.dart';
import 'package:typegenius/platform/ime_bridge.dart';

class _FakeImeBridge extends ImeBridge {
  bool micRequested = false;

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
  Future<bool> requestMicrophonePermission() async {
    micRequested = true;
    return true;
  }
}

Widget _wrap(Widget child) => MaterialApp(home: child);

Widget _screen(
  SettingsModel settings,
  ValueChanged<SettingsModel> onChanged, {
  required SettingsPage page,
  ImeBridge? imeBridge,
}) => SettingsScreen(
  settings: settings,
  onChanged: (next) async => onChanged(next),
  imeBridge: imeBridge ?? _FakeImeBridge(),
  initialPage: page,
);

void main() {
  testWidgets('Appearance shows a live KeyboardPreview and accent swatches', (
    tester,
  ) async {
    var current = const SettingsModel();
    await tester.pumpWidget(
      _wrap(
        _screen(
          current,
          (next) => current = next,
          page: SettingsPage.appearance,
        ),
      ),
    );
    expect(find.byType(KeyboardPreview), findsOneWidget);
    for (final label in <String>[
      'Accent Purple',
      'Accent Electric blue',
      'Accent Rose',
      'Accent Emerald',
      'Accent Amber',
    ]) {
      expect(find.bySemanticsLabel(label), findsOneWidget, reason: label);
    }
    await tester.ensureVisible(find.bySemanticsLabel('Accent Emerald'));
    await tester.pumpAndSettle();
    await tester.tap(find.bySemanticsLabel('Accent Emerald'));
    await tester.pump();
    expect(current.accentColorValue, 0xFF10B981);
  });

  testWidgets('Appearance keyboard height slider shows a percent value label', (
    tester,
  ) async {
    var current = const SettingsModel();
    await tester.pumpWidget(
      _wrap(
        _screen(
          current,
          (next) => current = next,
          page: SettingsPage.appearance,
        ),
      ),
    );
    await tester.scrollUntilVisible(
      find.text('100%'),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('100%'), findsOneWidget);
    expect(find.byType(Slider), findsOneWidget);
    await tester.ensureVisible(find.byType(Slider));
    await tester.pumpAndSettle();
    await tester.drag(find.byType(Slider), const Offset(120, 0));
    await tester.pumpAndSettle();
    await tester.drag(find.byType(Slider), const Offset(80, 0));
    await tester.pumpAndSettle();
    expect(current.keyboardHeightFactor, greaterThan(1.0));
  });

  testWidgets('AI page shows status pill, usage stats and model fields', (
    tester,
  ) async {
    const initial = SettingsModel(
      aiUsageCount: 12,
      lastAiModel: 'hub/balanced',
    );
    await tester.pumpWidget(
      _wrap(_screen(initial, (_) {}, page: SettingsPage.ai)),
    );
    expect(find.byType(TgStatusPill), findsWidgets);
    expect(find.text('Not configured'), findsOneWidget);
    expect(find.textContaining('configured at build time'), findsOneWidget);
    expect(find.text('Model'), findsOneWidget);
    expect(find.byType(TextField), findsWidgets);
    // Credentials are build-time config, never Settings fields.
    expect(find.text('App token'), findsNothing);
    expect(find.text('AI Key Hub URL'), findsNothing);
    // Usage stats tiles.
    await tester.scrollUntilVisible(
      find.text('AI actions used'),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('AI actions used'), findsOneWidget);
    expect(find.text('12 on this device'), findsOneWidget);
    expect(find.text('Last model'), findsOneWidget);
    // The same value is shown in the usage tile and in the Model field.
    expect(find.text('hub/balanced'), findsWidgets);
  });

  testWidgets('AI status pill flips to Configured when a build token exists', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(
        _screen(
          const SettingsModel(appToken: 'build-token'),
          (_) {},
          page: SettingsPage.ai,
        ),
      ),
    );
    expect(find.text('Configured'), findsOneWidget);
    expect(find.text('Not configured'), findsNothing);
  });

  testWidgets('Typing page keeps switch wiring with On/Off value labels', (
    tester,
  ) async {
    var current = const SettingsModel();
    await tester.pumpWidget(
      _wrap(
        _screen(current, (next) => current = next, page: SettingsPage.typing),
      ),
    );
    expect(find.text('On'), findsWidgets);
    expect(find.text('Off'), findsOneWidget); // sound defaults to off
    expect(find.text('Haptic strength'), findsOneWidget);
    expect(find.text('18 ms'), findsOneWidget);
    await tester.ensureVisible(find.byType(Switch).last);
    await tester.pumpAndSettle();
    await tester.tap(find.byType(Switch).last); // number row
    await tester.pump();
    expect(current.numberRow, isFalse);
    // Re-render with the new settings (stand-in for the parent app).
    await tester.pumpWidget(
      _wrap(
        _screen(current, (next) => current = next, page: SettingsPage.typing),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Off'), findsNWidgets(2));
    expect(current.suggestions, isTrue); // untouched switches stay wired
    expect(current.hapticStrengthMs, 18);
  });

  testWidgets('Clipboard page shows pinned/recent sections and privacy note', (
    tester,
  ) async {
    const initial = SettingsModel(
      clipboardHistory: <String>['one clip', 'two clip'],
      pinnedClips: <String>['keep me'],
    );
    await tester.pumpWidget(
      _wrap(_screen(initial, (_) {}, page: SettingsPage.clipboard)),
    );
    expect(
      find.textContaining('only on this device'),
      findsOneWidget,
      reason: 'local-only privacy note',
    );
    expect(find.text('PINNED'), findsOneWidget);
    expect(find.text('RECENT'), findsOneWidget);
    expect(find.byTooltip('Delete clip'), findsNWidgets(2));
    expect(find.byTooltip('Unpin'), findsOneWidget);
    // One destructive action only — the danger-outlined button below.
    expect(find.text('Clear all'), findsNothing);
    await tester.scrollUntilVisible(
      find.text('Clear clipboard history'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('Clear clipboard history'), findsOneWidget);
  });

  testWidgets('Languages page shows native labels and layout toggles', (
    tester,
  ) async {
    var current = const SettingsModel();
    await tester.pumpWidget(
      _wrap(
        _screen(
          current,
          (next) => current = next,
          page: SettingsPage.languages,
        ),
      ),
    );
    expect(find.text('English'), findsOneWidget);
    expect(find.text('বাংলা'), findsOneWidget);
    expect(find.text('हिन्दी'), findsOneWidget);
    await tester.tap(find.text('বাংলা (কখ)'));
    await tester.pump();
    expect(current.bnInputMode, 'native');
    await tester.tap(find.text('বাংলা'));
    await tester.pump();
    expect(current.language, AppLanguage.bengali);
  });

  testWidgets('Voice page shows locale status and requests mic permission', (
    tester,
  ) async {
    final bridge = _FakeImeBridge();
    await tester.pumpWidget(
      _wrap(
        _screen(
          const SettingsModel(language: AppLanguage.bengali),
          (_) {},
          page: SettingsPage.voice,
          imeBridge: bridge,
        ),
      ),
    );
    expect(find.byType(TgStatusPill), findsOneWidget);
    expect(find.text('Not checked'), findsOneWidget);
    expect(find.textContaining('bn-IN'), findsWidgets);
    await tester.tap(find.text('Allow microphone'));
    await tester.pumpAndSettle();
    expect(bridge.micRequested, isTrue);
    expect(find.text('Allowed'), findsOneWidget);
    // Flush the snackbar's auto-dismiss timer.
    await tester.pump(const Duration(seconds: 5));
    await tester.pumpAndSettle();
  });

  testWidgets('Privacy page leads with an icon badge and exact commitments', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(_screen(const SettingsModel(), (_) {}, page: SettingsPage.privacy)),
    );
    expect(find.byType(TgIconBadge), findsWidgets);
    expect(find.text('Privacy commitments'), findsOneWidget);
    expect(
      find.textContaining('Keystrokes are never sent to AI'),
      findsOneWidget,
    );
    expect(find.textContaining('never uploaded automatically'), findsOneWidget);
    expect(find.textContaining('injected at build time'), findsOneWidget);
  });

  testWidgets('About page shows the icon badge header and package id', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(_screen(const SettingsModel(), (_) {}, page: SettingsPage.about)),
    );
    expect(find.byType(TgIconBadge), findsWidgets);
    expect(find.text('TypeGenius AI'), findsOneWidget);
    expect(find.text('com.keshabstudios.typegenius'), findsOneWidget);
    expect(find.text('WHAT IT IS'), findsOneWidget);
  });
}
