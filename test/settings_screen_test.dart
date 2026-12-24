import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/features/settings/settings_screen.dart';
import 'package:typegenius/platform/ime_bridge.dart';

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

Widget _wrap(Widget child) => MaterialApp(home: child);

void main() {
  testWidgets('Appearance page toggles theme preset and key borders', (
    tester,
  ) async {
    var current = const SettingsModel();
    await tester.pumpWidget(
      _wrap(
        SettingsScreen(
          settings: current,
          imeBridge: _FakeImeBridge(),
          initialPage: SettingsPage.appearance,
          onChanged: (next) async => current = next,
        ),
      ),
    );
    await tester.ensureVisible(find.text('Ocean'));
    await tester.pumpAndSettle();
    expect(find.text('Ocean'), findsOneWidget);
    await tester.tap(find.text('Ocean'));
    await tester.pump();
    expect(current.themePreset, 'ocean');
    await tester.scrollUntilVisible(
      find.text('AMOLED true black'),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('AMOLED true black'), findsOneWidget);
  });

  testWidgets('Languages page switches Hindi layout to native कख', (
    tester,
  ) async {
    var current = const SettingsModel();
    await tester.pumpWidget(
      _wrap(
        SettingsScreen(
          settings: current,
          imeBridge: _FakeImeBridge(),
          initialPage: SettingsPage.languages,
          onChanged: (next) async => current = next,
        ),
      ),
    );
    await tester.tap(find.text('हिन्दी (कख)'));
    await tester.pump();
    expect(current.hiInputMode, 'native');
  });

  testWidgets('Clipboard page updates auto-expiry duration', (tester) async {
    var current = const SettingsModel();
    await tester.pumpWidget(
      _wrap(
        SettingsScreen(
          settings: current,
          imeBridge: _FakeImeBridge(),
          initialPage: SettingsPage.clipboard,
          onChanged: (next) async => current = next,
        ),
      ),
    );
    await tester.tap(find.text('24 hours'));
    await tester.pump();
    expect(current.clipboardExpiryHours, 24);
  });

  testWidgets('Root settings page opens backup dialog safely without token', (
    tester,
  ) async {
    const initial = SettingsModel(appToken: 'super-secret-xyz');
    await tester.pumpWidget(
      _wrap(
        SettingsScreen(
          settings: initial,
          imeBridge: _FakeImeBridge(),
          onChanged: (_) async {},
        ),
      ),
    );
    await tester.scrollUntilVisible(
      find.text('Backup & restore'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Backup & restore'));
    await tester.pumpAndSettle();
    expect(find.text('Backup & restore settings'), findsOneWidget);
    expect(find.textContaining('super-secret-xyz'), findsNothing);
  });

  testWidgets('Root groups tiles under the three section headers', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(
        SettingsScreen(
          settings: const SettingsModel(),
          imeBridge: _FakeImeBridge(),
          onChanged: (_) async {},
        ),
      ),
    );
    // First two sections are within the initial mount window.
    expect(find.text('KEYBOARD'), findsOneWidget);
    expect(find.text('INTELLIGENCE'), findsOneWidget);
    for (final title in <String>[
      'Languages',
      'Appearance',
      'Typing',
      'Voice typing',
      'AI settings',
      'Clipboard',
    ]) {
      expect(find.text(title), findsOneWidget, reason: title);
    }
    // Scroll the privacy section into view.
    await tester.drag(find.byType(ListView).first, const Offset(0, -700));
    await tester.pumpAndSettle();
    expect(find.text('PRIVACY & APP'), findsOneWidget);
    for (final title in <String>[
      'Privacy & security',
      'Backup & restore',
      'Reset learned words',
      'About',
    ]) {
      expect(find.text(title), findsOneWidget, reason: title);
    }
  });

  testWidgets('Root search filters tiles and shows an empty state', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(
        SettingsScreen(
          settings: const SettingsModel(),
          imeBridge: _FakeImeBridge(),
          onChanged: (_) async {},
        ),
      ),
    );
    await tester.enterText(find.byType(TextField), 'clip');
    await tester.pump();
    expect(find.text('Clipboard'), findsOneWidget);
    expect(find.text('Languages'), findsNothing);
    expect(find.text('AI settings'), findsNothing);
    await tester.enterText(find.byType(TextField), 'zzz');
    await tester.pump();
    expect(find.text('Clipboard'), findsNothing);
    expect(find.textContaining('No settings match'), findsOneWidget);
  });
}
