import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/features/settings/pages/voice_page.dart';

void main() {
  test('voice page shows the locale the keyboard really uses', () {
    expect(voiceLocaleTag(AppLanguage.english), 'en-IN');
    expect(voiceLocaleTag(AppLanguage.bengali), 'bn-IN');
    expect(voiceLocaleTag(AppLanguage.hindi), 'hi-IN');
  });

  testWidgets('double tap sends only one microphone request', (tester) async {
    final completer = Completer<bool>();
    var requests = 0;
    await tester.pumpWidget(
      MaterialApp(
        home: VoiceSettingsPage(
          settings: const SettingsModel(),
          onRequestMic: () {
            requests++;
            return completer.future;
          },
          onChanged: (_) async {},
        ),
      ),
    );
    await tester.scrollUntilVisible(
      find.text('Allow microphone'),
      120,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Allow microphone'));
    await tester.pump();
    expect(find.text('Requesting…'), findsOneWidget);
    await tester.tap(find.text('Requesting…'));
    await tester.pump();
    expect(requests, 1);

    completer.complete(false);
    await tester.pumpAndSettle();
    expect(find.text('Allow microphone'), findsOneWidget);
    // The status pill sits at the top of the list; jump back up to it.
    await tester.scrollUntilVisible(
      find.text('Blocked'),
      -120,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('Blocked'), findsOneWidget);
    await tester.pump(const Duration(seconds: 5));
    await tester.pumpAndSettle();
  });

  testWidgets('voice page exposes the mic status to screen readers', (
    tester,
  ) async {
    await tester.pumpWidget(
      MaterialApp(
        home: VoiceSettingsPage(
          settings: const SettingsModel(),
          onRequestMic: () async => true,
          onChanged: (_) async {},
        ),
      ),
    );
    expect(
      find.bySemanticsLabel('Microphone status: Not checked'),
      findsOneWidget,
    );
  });
}
