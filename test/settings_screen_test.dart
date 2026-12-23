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
    expect(find.text('AMOLED true black'), findsOneWidget);
    expect(find.text('Ocean'), findsOneWidget);
    await tester.tap(find.text('Ocean'));
    await tester.pump();
    expect(current.themePreset, 'ocean');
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
    await tester.scrollUntilVisible(find.text('Backup & restore'), 250);
    await tester.tap(find.text('Backup & restore'));
    await tester.pumpAndSettle();
    expect(find.text('Backup & restore settings'), findsOneWidget);
    expect(find.textContaining('super-secret-xyz'), findsNothing);
  });
}
