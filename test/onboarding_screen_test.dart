import 'dart:async';
import 'dart:io';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/features/onboarding/onboarding_screen.dart';
import 'package:typegenius/platform/ime_bridge.dart';

/// IME bridge whose status checks can be made to throw, to exercise the
/// page's visible retry state (the real bridge fails soft to false, which
/// hides the difference between "off" and "unknown").
class _FlakyImeBridge extends ImeBridge {
  _FlakyImeBridge();

  bool fail = false;

  @override
  Future<bool> isKeyboardEnabled() async {
    if (fail) throw PlatformException(code: 'status_unavailable');
    return true;
  }

  @override
  Future<bool> isKeyboardSelected() async => true;

  @override
  Future<void> openKeyboardSettings() async {}

  @override
  Future<void> showKeyboardPicker() async {}
}

/// Loads the SDK's real Roboto so narrow-layout assertions use device text
/// metrics instead of the 1em-wide Ahem test font. Mirrors
/// test/responsive_a11y_test.dart; missing files are skipped.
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
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.keshabstudios.typegenius/ime');
  bool enabled = false;
  bool selected = false;
  final calls = <String>[];

  setUp(() {
    enabled = false;
    selected = false;
    calls.clear();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          calls.add(call.method);
          if (call.method == 'isImeEnabled') return enabled;
          if (call.method == 'isImeSelected') return selected;
          return null;
        });
  });
  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  Future<void> mount(
    WidgetTester tester,
    List<SettingsModel> saved, {
    SettingsModel settings = const SettingsModel(),
    ImeBridge? imeBridge,
    Future<void> Function(SettingsModel)? onChanged,
    bool narrow = false,
  }) async {
    Widget home = OnboardingScreen(
      settings: settings,
      imeBridge: imeBridge ?? const ImeBridge(),
      onChanged: onChanged ?? (value) async => saved.add(value),
    );
    if (narrow) {
      home = MediaQuery(
        data: const MediaQueryData(textScaler: TextScaler.linear(1.3)),
        child: home,
      );
    }
    await tester.pumpWidget(MaterialApp(home: home));
    await tester.pumpAndSettle();
  }

  testWidgets('welcome and skip retain saved choices', (tester) async {
    final saved = <SettingsModel>[];
    await mount(tester, saved);
    expect(find.text('TypeGenius AI'), findsOneWidget);
    expect(find.text('Continue'), findsOneWidget);
    expect(find.text('বাংলা'), findsOneWidget);
    await tester.tap(find.text('Skip'));
    expect(saved.single.onboardingDone, isTrue);
  });

  testWidgets('live IME setup refreshes on resume and shows All set', (
    tester,
  ) async {
    final saved = <SettingsModel>[];
    await mount(tester, saved);
    await tester.tap(find.text('Continue'));
    await tester.pumpAndSettle();
    expect(calls, containsAll(<String>['isImeEnabled', 'isImeSelected']));
    await tester.tap(find.text('Open keyboard settings'));
    await tester.pump();
    expect(calls, contains('openInputMethodSettings'));
    enabled = true;
    selected = true;
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pumpAndSettle();
    expect(find.text('All set'), findsOneWidget);
  });

  testWidgets('language and theme cards persist on completion', (tester) async {
    final saved = <SettingsModel>[];
    await mount(tester, saved);
    for (var i = 0; i < 2; i++) {
      await tester.tap(find.text('Continue'));
      await tester.pumpAndSettle();
    }
    await tester.tap(find.text('Bengali'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Continue'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Dark'));
    await tester.tap(find.text('Dark'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Get started'));
    expect(saved.single.language, AppLanguage.bengali);
    expect(saved.single.themeMode, ThemeMode.dark);
    expect(saved.single.onboardingDone, isTrue);
  });

  testWidgets('IME status failure shows a retry state and recovers', (
    tester,
  ) async {
    final saved = <SettingsModel>[];
    final bridge = _FlakyImeBridge()..fail = true;
    await mount(tester, saved, imeBridge: bridge);
    await tester.tap(find.text('Continue'));
    await tester.pumpAndSettle();

    // Unknown status must not be presented as a known setup state.
    expect(find.text("Couldn't check your keyboard status."), findsOneWidget);
    expect(find.text('Retry'), findsOneWidget);
    expect(find.text('All set'), findsNothing);
    expect(find.text('Enabled'), findsNothing);

    bridge.fail = false;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.text("Couldn't check your keyboard status."), findsNothing);
    expect(find.text('All set'), findsOneWidget);

    // A later failed refresh (e.g. on resume) clears the stale "All set".
    bridge.fail = true;
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pumpAndSettle();
    expect(find.text('All set'), findsNothing);
    expect(find.text("Couldn't check your keyboard status."), findsOneWidget);
  });

  testWidgets('repeated finish taps save only once', (tester) async {
    final saved = <SettingsModel>[];
    var calls = 0;
    final gate = Completer<void>();
    await mount(
      tester,
      saved,
      onChanged: (value) async {
        calls++;
        await gate.future;
        saved.add(value);
      },
    );
    for (var i = 0; i < 3; i++) {
      await tester.tap(find.text('Continue'));
      await tester.pumpAndSettle();
    }

    await tester.tap(find.text('Get started'));
    await tester.pump();
    expect(calls, 1);

    // Repeat taps on both finish actions while saving are ignored.
    await tester.tap(find.text('Get started'), warnIfMissed: false);
    await tester.pump();
    await tester.tap(find.text('Skip'), warnIfMissed: false);
    await tester.pump();
    expect(calls, 1);

    gate.complete();
    await tester.pumpAndSettle();
    expect(saved, hasLength(1));
    expect(saved.single.onboardingDone, isTrue);

    // Completion stays latched after the save lands.
    await tester.tap(find.text('Get started'), warnIfMissed: false);
    await tester.pump();
    expect(calls, 1);
    expect(saved, hasLength(1));
  });

  testWidgets('a failed save shows an error and can be retried', (
    tester,
  ) async {
    final saved = <SettingsModel>[];
    var calls = 0;
    await mount(
      tester,
      saved,
      onChanged: (value) async {
        calls++;
        if (calls == 1) throw StateError('disk full');
        saved.add(value);
      },
    );
    for (var i = 0; i < 3; i++) {
      await tester.tap(find.text('Continue'));
      await tester.pumpAndSettle();
    }

    await tester.tap(find.text('Get started'));
    await tester.pumpAndSettle();
    expect(calls, 1);
    expect(saved, isEmpty);
    expect(find.text("Couldn't save your choices. Try again."), findsOneWidget);

    await tester.tap(find.text('Get started'));
    await tester.pumpAndSettle();
    expect(calls, 2);
    expect(saved, hasLength(1));
    expect(find.text("Couldn't save your choices. Try again."), findsNothing);
  });

  testWidgets('skip preserves existing language and theme choices', (
    tester,
  ) async {
    final saved = <SettingsModel>[];
    await mount(
      tester,
      saved,
      settings: const SettingsModel(
        language: AppLanguage.hindi,
        themeMode: ThemeMode.dark,
        bnInputMode: 'native',
        hiInputMode: 'native',
      ),
    );
    await tester.tap(find.text('Skip'));
    expect(saved.single.language, AppLanguage.hindi);
    expect(saved.single.themeMode, ThemeMode.dark);
    expect(saved.single.bnInputMode, 'native');
    expect(saved.single.hiInputMode, 'native');
    expect(saved.single.onboardingDone, isTrue);
  });

  testWidgets('language picked after theme still saves both choices', (
    tester,
  ) async {
    final saved = <SettingsModel>[];
    await mount(tester, saved);
    for (var i = 0; i < 2; i++) {
      await tester.tap(find.text('Continue'));
      await tester.pumpAndSettle();
    }
    await tester.tap(find.text('Bengali'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Continue'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Dark'));
    await tester.tap(find.text('Dark'));
    await tester.pumpAndSettle();

    // Navigate back to the language page via its dot, then change the
    // language; the theme choice made afterwards must survive.
    await tester.tap(find.bySemanticsLabel('Page 3 of 4'));
    await tester.pumpAndSettle();
    expect(find.text('Pick your language'), findsOneWidget);
    await tester.tap(find.text('Hindi'));
    await tester.pumpAndSettle();
    await tester.tap(find.bySemanticsLabel('Page 4 of 4'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Get started'));
    expect(saved.single.language, AppLanguage.hindi);
    expect(saved.single.themeMode, ThemeMode.dark);
    expect(saved.single.onboardingDone, isTrue);
  });

  testWidgets('narrow layout fits without overflow and keeps a page counter', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 640);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final saved = <SettingsModel>[];
    await mount(tester, saved, narrow: true);
    expect(tester.takeException(), isNull, reason: 'welcome @320px overflow');
    expect(find.text('1 / 4'), findsOneWidget);
    final continueRect = tester.getRect(
      find.widgetWithText(FilledButton, 'Continue'),
    );
    expect(continueRect.right, lessThanOrEqualTo(320));
    expect(continueRect.height, greaterThanOrEqualTo(48));

    await tester.tap(find.text('Continue'));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull, reason: 'enable @320px overflow');
    expect(find.text('2 / 4'), findsOneWidget);
    expect(find.text('Open keyboard settings'), findsOneWidget);

    await tester.tap(find.text('Continue'));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull, reason: 'language @320px overflow');
    expect(find.text('3 / 4'), findsOneWidget);

    await tester.tap(find.text('Continue'));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull, reason: 'theme @320px overflow');
    expect(find.text('4 / 4'), findsOneWidget);
    final getStartedRect = tester.getRect(
      find.widgetWithText(FilledButton, 'Get started'),
    );
    expect(getStartedRect.right, lessThanOrEqualTo(320));

    await tester.ensureVisible(find.text('Dark'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Dark'));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull, reason: 'theme pick @320px');

    await tester.tap(find.text('Get started'));
    await tester.pumpAndSettle();
    expect(saved.single.themeMode, ThemeMode.dark);
    expect(saved.single.onboardingDone, isTrue);
  });
}
