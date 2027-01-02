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

  group('offline voice packs', () {
    testWidgets('each pack shows its own state: ready, missing', (tester) async {
      final store = _FakeStore()..installed['bn'] = 5 * 1024 * 1024;
      await _pumpPage(tester, store);

      expect(find.text('Ready — 5.0 MB on disk'), findsOneWidget);
      expect(
        find.widgetWithText(TextButton, 'Download'),
        findsNWidgets(2),
        reason: 'English and Hindi are missing',
      );
      expect(find.text(voicePackLabel(AppLanguage.english)), findsOneWidget);
      expect(store.ensured, isEmpty, reason: 'status checks never download');
    });

    testWidgets('packs show Checking while statuses load', (tester) async {
      final store = _FakeStore()..checkGate = Completer<void>();
      await _pumpPage(tester, store);

      expect(find.text('Checking…'), findsNWidgets(3));

      store.checkGate!.complete();
      await _settle(tester);
      expect(find.text('Checking…'), findsNothing);
      expect(
        find.widgetWithText(TextButton, 'Download'),
        findsNWidgets(3),
      );
    });

    testWidgets('download success marks the pack ready with its real size', (
      tester,
    ) async {
      final store = _FakeStore();
      await _pumpPage(tester, store);

      await tester.tap(find.widgetWithText(TextButton, 'Download').first);
      await _settle(tester);

      expect(store.ensured, <String>['en']);
      expect(find.text('Ready — 3.0 MB on disk'), findsOneWidget);
      expect(find.text('Downloading… keep the app open'), findsNothing);
    });

    testWidgets('a download that leaves no file is an error, not ready', (
      tester,
    ) async {
      final store = _FakeStore()..ensureWritesFile = false;
      await _pumpPage(tester, store);

      await tester.tap(find.widgetWithText(TextButton, 'Download').first);
      await _settle(tester);

      expect(find.text(_incompleteText), findsOneWidget);
      expect(find.textContaining('Ready — '), findsNothing);
      expect(find.widgetWithText(TextButton, 'Retry'), findsOneWidget);
    });

    testWidgets('failure shows a safe message and Retry recovers', (
      tester,
    ) async {
      final store = _FakeStore()
        ..ensureError = StateError('10.9.8.7 token=abc-secret-xyz');
      await _pumpPage(tester, store);

      await tester.tap(find.widgetWithText(TextButton, 'Download').first);
      await _settle(tester);

      expect(find.text(_failedText), findsOneWidget);
      expect(find.textContaining('10.9.8.7'), findsNothing);
      expect(find.textContaining('abc-secret'), findsNothing);
      expect(find.textContaining('StateError'), findsNothing);

      store.ensureError = null;
      await tester.tap(find.widgetWithText(TextButton, 'Retry').first);
      await _settle(tester);

      expect(store.ensured, <String>['en', 'en']);
      expect(find.text('Ready — 3.0 MB on disk'), findsOneWidget);
      expect(find.text(_failedText), findsNothing);
    });

    testWidgets('a failed status check shows a safe message per pack', (
      tester,
    ) async {
      final store = _FakeStore()
        ..checkError = StateError('secret-path /data/private');
      await _pumpPage(tester, store);

      expect(find.text(_checkText), findsNWidgets(3));
      expect(find.textContaining('secret-path'), findsNothing);
      expect(find.textContaining('/data/private'), findsNothing);
    });

    testWidgets('duplicate Download all taps start only one download', (
      tester,
    ) async {
      final store = _FakeStore()..gate = Completer<void>();
      await _pumpPage(tester, store);

      await tester.tap(find.text('Download all'));
      await tester.pump();
      expect(find.text('Downloading…'), findsOneWidget);

      // Disabled while busy: a second tap must not start anything.
      await tester.tap(find.text('Downloading…'), warnIfMissed: false);
      await tester.pump();
      // A single-pack Download is blocked too: no parallel downloads.
      await tester.tap(
        find.widgetWithText(TextButton, 'Download').first,
        warnIfMissed: false,
      );
      await tester.pump();
      expect(store.ensured, <String>['en']);

      store.gate!.complete();
      await _settle(tester);

      expect(store.ensured, <String>['en', 'bn', 'hi']);
      expect(find.text('Download all'), findsOneWidget);
      expect(find.text('Ready — 3.0 MB on disk'), findsNWidgets(3));
    });

    testWidgets('Download all skips packs that are already ready', (
      tester,
    ) async {
      final store = _FakeStore()..installed['bn'] = 1024 * 1024;
      await _pumpPage(tester, store);

      await tester.tap(find.text('Download all'));
      await _settle(tester);

      expect(store.ensured, <String>['en', 'hi']);
      expect(find.text('Ready — 1.0 MB on disk'), findsOneWidget);
    });

    testWidgets('Remove models uninstalls every pack', (tester) async {
      final store = _FakeStore()
        ..installed['en'] = _FakeStore.packBytes
        ..installed['bn'] = _FakeStore.packBytes
        ..installed['hi'] = _FakeStore.packBytes;
      await _pumpPage(tester, store);
      expect(find.text('Ready — 3.0 MB on disk'), findsNWidgets(3));

      await tester.tap(find.text('Remove models'));
      await _settle(tester);

      expect(store.installed, isEmpty);
      expect(find.widgetWithText(TextButton, 'Download'), findsNWidgets(3));
    });

    testWidgets('disposing mid-download ignores the late result', (
      tester,
    ) async {
      final store = _FakeStore()..gate = Completer<void>();
      await _pumpPage(tester, store);
      await tester.tap(find.widgetWithText(TextButton, 'Download').first);
      await tester.pump();

      await tester.pumpWidget(const MaterialApp(home: SizedBox()));
      store.gate!.complete();
      await _settle(tester);

      expect(tester.takeException(), isNull);
      expect(store.ensured, <String>['en']);
      expect(store.disposeCalls, 0, reason: 'injected store stays owned');
    });

    testWidgets('disposing mid-download-all stops the loop', (tester) async {
      final store = _FakeStore()..gate = Completer<void>();
      await _pumpPage(tester, store);
      await tester.tap(find.text('Download all'));
      await tester.pump();

      await tester.pumpWidget(const MaterialApp(home: SizedBox()));
      store.gate!.complete();
      await _settle(tester);

      expect(tester.takeException(), isNull);
      expect(
        store.ensured,
        <String>['en'],
        reason: 'no further packs start once the page is gone',
      );
    });
  });
}

// ------------------------------------------------------------------ helpers

const String _failedText = 'Download failed. Check your connection and tap Retry.';
const String _incompleteText = 'Download did not finish. Tap Retry.';
const String _checkText = 'Could not check this pack. Tap Retry.';

/// Fake pack storage: never touches the network or the native library.
class _FakeStore implements VoiceModelStore {
  static const int packBytes = 3 * 1024 * 1024;

  final Map<String, int> installed = <String, int>{};
  final List<String> ensured = <String>[];
  Completer<void>? gate;
  Completer<void>? checkGate;
  Object? ensureError;
  Object? checkError;
  bool ensureWritesFile = true;
  int disposeCalls = 0;

  @override
  int libraryVersion() => 10;

  @override
  Future<int?> installedSize(String code, {required int libraryVersion}) async {
    if (checkGate != null) await checkGate!.future;
    if (checkError != null) throw checkError!;
    return installed[code];
  }

  @override
  Future<void> ensureSpeech(String code, {required int libraryVersion}) async {
    ensured.add(code);
    if (gate != null) await gate!.future;
    if (ensureError != null) throw ensureError!;
    if (ensureWritesFile) installed[code] = packBytes;
  }

  @override
  Future<void> uninstall(String code, {required int libraryVersion}) async {
    installed.remove(code);
  }

  @override
  void dispose() => disposeCalls++;
}

Future<void> _pumpPage(WidgetTester tester, _FakeStore store) async {
  tester.view.physicalSize = const Size(900, 3200);
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  await tester.pumpWidget(
    MaterialApp(
      home: VoiceSettingsPage(
        settings: const SettingsModel(voiceEngine: 'offline'),
        onRequestMic: () async => true,
        onChanged: (_) async {},
        modelStore: store,
      ),
    ),
  );
  await _settle(tester);
}

/// Pumps a few frames so completed futures flush. The page can show a
/// spinner, so pumpAndSettle would never return.
Future<void> _settle(WidgetTester tester) async {
  for (var i = 0; i < 8; i++) {
    await tester.pump();
  }
}
