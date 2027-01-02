import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/features/settings/backup_restore.dart';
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

  testWidgets('Search matches keywords and multi-word queries', (tester) async {
    await tester.pumpWidget(
      _wrap(
        SettingsScreen(
          settings: const SettingsModel(),
          imeBridge: _FakeImeBridge(),
          onChanged: (_) async {},
        ),
      ),
    );
    // Keyword-only hit: "dictation" lives in Voice typing's keywords.
    await tester.enterText(find.byType(TextField), 'dictation');
    await tester.pump();
    expect(find.text('Voice typing'), findsOneWidget);
    expect(find.text('Clipboard'), findsNothing);

    // Multi-word query: every token must match (AND semantics).
    await tester.enterText(find.byType(TextField), 'learned wipe');
    await tester.pump();
    expect(find.text('Reset learned words'), findsOneWidget);
    expect(find.text('About'), findsNothing);

    await tester.enterText(find.byType(TextField), 'voice clipboard');
    await tester.pump();
    expect(find.textContaining('No settings match'), findsOneWidget);
  });

  testWidgets('Restore from backup dialog keeps the current appToken', (
    tester,
  ) async {
    SettingsModel? saved;
    const initial = SettingsModel(appToken: 'device-token-123');
    await tester.pumpWidget(
      _wrap(
        SettingsScreen(
          settings: initial,
          imeBridge: _FakeImeBridge(),
          onChanged: (next) async => saved = next,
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

    await tester.enterText(
      find.byType(TextField).last,
      '{"language":"bn","appToken":"attacker-token","keyPreview":false}',
    );
    await tester.tap(find.text('Restore'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Confirm restore'));
    await tester.pumpAndSettle();

    expect(saved, isNotNull);
    expect(saved!.language, AppLanguage.bengali);
    expect(saved!.keyPreview, isFalse);
    expect(saved!.appToken, 'device-token-123');
  });

  testWidgets('Restore shows a clear error for malformed backup JSON', (
    tester,
  ) async {
    SettingsModel? saved;
    await tester.pumpWidget(
      _wrap(
        SettingsScreen(
          settings: const SettingsModel(),
          imeBridge: _FakeImeBridge(),
          onChanged: (next) async => saved = next,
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

    await tester.enterText(find.byType(TextField).last, '{"language": ');
    await tester.tap(find.text('Restore'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 300));

    expect(saved, isNull);
    expect(find.textContaining('not valid JSON'), findsOneWidget);
    expect(find.text('Backup & restore settings'), findsOneWidget);
  });

  group('backup dialog reliability', () {
    Future<void> openBackupDialog(
      WidgetTester tester, {
      required SettingsModel settings,
      required Future<void> Function(SettingsModel) onChanged,
    }) async {
      await tester.pumpWidget(
        _wrap(
          SettingsScreen(
            settings: settings,
            imeBridge: _FakeImeBridge(),
            onChanged: onChanged,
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
    }

    testWidgets('duplicate Confirm taps run the restore only once', (
      tester,
    ) async {
      final gate = Completer<void>();
      var calls = 0;
      await openBackupDialog(
        tester,
        settings: const SettingsModel(),
        onChanged: (_) async {
          calls++;
          await gate.future;
        },
      );
      await tester.enterText(find.byType(TextField).last, '{"sound": true}');
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Confirm restore'));
      await tester.pump();
      await tester.tap(find.text('Confirm restore'), warnIfMissed: false);
      await tester.pump();
      expect(calls, 1);

      gate.complete();
      await tester.pumpAndSettle();
      expect(find.text('Backup & restore settings'), findsNothing);
    });

    testWidgets('duplicate Copy taps copy only once', (tester) async {
      final copies = <Object?>[];
      final gate = Completer<void>();
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        SystemChannels.platform,
        (call) async {
          if (call.method == 'Clipboard.setData') {
            copies.add(call.arguments);
            await gate.future;
          }
          return null;
        },
      );
      addTearDown(() {
        tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
          SystemChannels.platform,
          null,
        );
      });

      await openBackupDialog(
        tester,
        settings: const SettingsModel(),
        onChanged: (_) async {},
      );
      await tester.tap(find.text('Copy'));
      await tester.pump();
      await tester.tap(find.text('Copy'), warnIfMissed: false);
      await tester.pump();
      expect(copies.length, 1);

      gate.complete();
      await tester.pumpAndSettle();
      expect(find.text('Backup & restore settings'), findsNothing);
    });

    testWidgets('a failed restore keeps the dialog open and Retry succeeds', (
      tester,
    ) async {
      var attempts = 0;
      SettingsModel? saved;
      await openBackupDialog(
        tester,
        settings: const SettingsModel(appToken: 'device-token'),
        onChanged: (next) async {
          attempts++;
          if (attempts == 1) {
            throw StateError('disk full: /data/secret-path raw-backup-body');
          }
          saved = next;
        },
      );
      await tester.enterText(find.byType(TextField).last, '{"sound": true}');
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Confirm restore'));
      await tester.pumpAndSettle();

      expect(find.text('Backup & restore settings'), findsOneWidget);
      expect(
        find.text('Could not restore settings. Please try again.'),
        findsOneWidget,
      );
      expect(find.textContaining('disk full'), findsNothing);
      expect(find.textContaining('secret-path'), findsNothing);
      expect(find.textContaining('raw-backup-body'), findsNothing);

      await tester.tap(find.text('Confirm restore'));
      await tester.pumpAndSettle();
      expect(attempts, 2);
      expect(saved?.sound, isTrue);
      expect(find.text('Backup & restore settings'), findsNothing);
    });

    testWidgets('a failed copy keeps the dialog open and Retry succeeds', (
      tester,
    ) async {
      var attempts = 0;
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        SystemChannels.platform,
        (call) async {
          if (call.method == 'Clipboard.setData') {
            attempts++;
            if (attempts == 1) {
              throw PlatformException(code: 'denied', message: 'no clipboard');
            }
          }
          return null;
        },
      );
      addTearDown(() {
        tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
          SystemChannels.platform,
          null,
        );
      });

      await openBackupDialog(
        tester,
        settings: const SettingsModel(),
        onChanged: (_) async {},
      );
      await tester.tap(find.text('Copy'));
      await tester.pumpAndSettle();

      expect(find.text('Backup & restore settings'), findsOneWidget);
      expect(
        find.text('Could not copy the backup. Please try again.'),
        findsOneWidget,
      );
      expect(find.textContaining('no clipboard'), findsNothing);

      await tester.tap(find.text('Copy'));
      await tester.pumpAndSettle();
      expect(attempts, 2);
      expect(find.text('Backup & restore settings'), findsNothing);
    });

    testWidgets('malformed input is rejected without calling restore', (
      tester,
    ) async {
      var calls = 0;
      await openBackupDialog(
        tester,
        settings: const SettingsModel(),
        onChanged: (_) async {
          calls++;
        },
      );
      await tester.enterText(
        find.byType(TextField).last,
        '{"keyPreview": "yes", "appToken": "zz-leak"',
      );
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();

      expect(calls, 0);
      final error = find.descendant(
        of: find.byType(SnackBar),
        matching: find.textContaining('not valid JSON'),
      );
      expect(error, findsOneWidget);
      expect(find.text('Backup & restore settings'), findsOneWidget);
      expect(
        find.descendant(
          of: find.byType(SnackBar),
          matching: find.textContaining('zz-leak'),
        ),
        findsNothing,
      );
    });

    testWidgets('a wrong-typed field is reported by name, not by value', (
      tester,
    ) async {
      var calls = 0;
      await openBackupDialog(
        tester,
        settings: const SettingsModel(),
        onChanged: (_) async {
          calls++;
        },
      );
      await tester.enterText(
        find.byType(TextField).last,
        '{"keyPreview": "secret-value-q"}',
      );
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();

      expect(calls, 0);
      expect(
        find.descendant(
          of: find.byType(SnackBar),
          matching: find.textContaining('"keyPreview"'),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: find.byType(SnackBar),
          matching: find.textContaining('secret-value-q'),
        ),
        findsNothing,
      );
    });

    testWidgets('token is excluded from the export and ignored on restore', (
      tester,
    ) async {
      SettingsModel? saved;
      const device = SettingsModel(appToken: 'device-token-keep');
      await openBackupDialog(
        tester,
        settings: device,
        onChanged: (next) async => saved = next,
      );

      final field = tester.widget<TextField>(find.byType(TextField).last);
      expect(field.controller!.text, isNot(contains('device-token-keep')));
      expect(field.controller!.text, isNot(contains('appToken')));

      await tester.enterText(
        find.byType(TextField).last,
        '{"sound": true, "appToken": "attacker-token-1"}',
      );
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Confirm restore'));
      await tester.pumpAndSettle();

      expect(saved, isNotNull);
      expect(saved!.sound, isTrue);
      expect(saved!.appToken, 'device-token-keep');
    });

    testWidgets('Restore only previews: lists changes and does not save', (
      tester,
    ) async {
      var calls = 0;
      await openBackupDialog(
        tester,
        settings: const SettingsModel(),
        onChanged: (_) async {
          calls++;
        },
      );
      await tester.enterText(
        find.byType(TextField).last,
        '{"keyPreview": false, "themePreset": "ocean"}',
      );
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();

      expect(calls, 0);
      expect(find.textContaining('will change 2 setting(s)'), findsOneWidget);
      expect(find.text('• keyPreview'), findsOneWidget);
      expect(find.text('• themePreset'), findsOneWidget);
      expect(find.textContaining('ocean'), findsNothing);
      expect(find.text('Confirm restore'), findsOneWidget);
      expect(find.text('Cancel'), findsOneWidget);
    });

    testWidgets('Cancel leaves settings unchanged and keeps the typed JSON', (
      tester,
    ) async {
      var calls = 0;
      await openBackupDialog(
        tester,
        settings: const SettingsModel(),
        onChanged: (_) async {
          calls++;
        },
      );
      const typed = '{"sound": true}';
      await tester.enterText(find.byType(TextField).last, typed);
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();

      expect(calls, 0);
      expect(find.text('Backup & restore settings'), findsOneWidget);
      expect(find.text('Restore'), findsOneWidget);
      final field = tester.widget<TextField>(find.byType(TextField).last);
      expect(field.controller!.text, typed);
    });

    testWidgets('editing after a preview clears it and needs a new review', (
      tester,
    ) async {
      var calls = 0;
      await openBackupDialog(
        tester,
        settings: const SettingsModel(),
        onChanged: (_) async {
          calls++;
        },
      );
      await tester.enterText(find.byType(TextField).last, '{"sound": true}');
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();
      expect(find.text('Confirm restore'), findsOneWidget);

      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField).last, '{"sound": false}');
      await tester.pump();
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Confirm restore'));
      await tester.pumpAndSettle();

      expect(calls, 1);
      expect(find.text('Backup & restore settings'), findsNothing);
    });

    testWidgets('an unchanged backup reports that nothing would change', (
      tester,
    ) async {
      await openBackupDialog(
        tester,
        settings: const SettingsModel(language: AppLanguage.bengali),
        onChanged: (_) async {},
      );
      final same = encodeSettingsBackup(
        const SettingsModel(language: AppLanguage.bengali),
      );
      await tester.enterText(find.byType(TextField).last, same);
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();

      expect(find.text('No settings would change.'), findsOneWidget);
      expect(find.textContaining('will change'), findsNothing);
    });

    testWidgets('the preview never shows the device or file token', (
      tester,
    ) async {
      await openBackupDialog(
        tester,
        settings: const SettingsModel(appToken: 'device-token-keep'),
        onChanged: (_) async {},
      );
      await tester.enterText(
        find.byType(TextField).last,
        '{"sound": true, "appToken": "attacker-token-1"}',
      );
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();

      expect(find.text('• sound'), findsOneWidget);
      expect(find.textContaining('attacker-token-1'), findsNothing);
      expect(find.textContaining('device-token-keep'), findsNothing);
      expect(find.textContaining('appToken'), findsNothing);
    });
  });
}
