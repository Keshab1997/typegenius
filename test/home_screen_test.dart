import 'dart:io';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/core/theme/app_theme.dart';
import 'package:typegenius/features/home/home_screen.dart';
import 'package:typegenius/features/home/widgets/dashboard_grid.dart';
import 'package:typegenius/features/settings/settings_screen.dart';
import 'package:typegenius/platform/ime_bridge.dart';

const MethodChannel _imeChannel = MethodChannel(
  'com.keshabstudios.typegenius/ime',
);

/// Records the method names the app sends to the native IME side.
class _ImeLog {
  final List<String> calls = <String>[];
  bool enabled = false;
  bool selected = false;
}

/// Programmatic [ImeBridge] for status-refresh scenarios the method
/// channel mock cannot express (a throwing bridge, or a state flip
/// between refreshes).
class _FakeBridge extends ImeBridge {
  bool enabled = false;
  bool selected = false;
  bool fail = false;
  int openSettingsCalls = 0;
  int pickerCalls = 0;

  @override
  Future<bool> isKeyboardEnabled() async {
    if (fail) throw StateError('status read unavailable');
    return enabled;
  }

  @override
  Future<bool> isKeyboardSelected() async {
    if (fail) throw StateError('status read unavailable');
    return selected;
  }

  @override
  Future<void> openKeyboardSettings() async {
    openSettingsCalls++;
  }

  @override
  Future<void> showKeyboardPicker() async {
    pickerCalls++;
  }
}

Widget _wrap(
  Widget child, {
  Brightness brightness = Brightness.light,
  bool amoled = false,
}) {
  return MaterialApp(
    theme: buildTypeGeniusTheme(
      brightness: brightness,
      accent: AppPalette.accent,
      amoled: amoled,
    ),
    home: child,
  );
}

Future<_ImeLog> _mockIme(
  WidgetTester tester, {
  bool enabled = false,
  bool selected = false,
}) async {
  final log = _ImeLog()
    ..enabled = enabled
    ..selected = selected;
  tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(_imeChannel, (
    call,
  ) async {
    log.calls.add(call.method);
    switch (call.method) {
      case 'isImeEnabled':
        return log.enabled;
      case 'isImeSelected':
        return log.selected;
      default:
        return null;
    }
  });
  addTearDown(
    () => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
      _imeChannel,
      null,
    ),
  );
  return log;
}

/// Scrolls the home [ListView] until [finder]'s widget is on screen.
Future<void> _scrollTo(WidgetTester tester, Finder finder) async {
  final view = tester.view.physicalSize / tester.view.devicePixelRatio;
  final origin = Offset(view.width / 2, view.height * 0.75);

  bool visible() {
    final found = finder.evaluate();
    if (found.isEmpty) return false;
    final box = found.first.renderObject! as RenderBox;
    if (!box.hasSize) return false;
    final dy = box.localToGlobal(Offset.zero).dy;
    return dy >= 0 && dy + box.size.height <= view.height;
  }

  for (var i = 0; i < 16 && !visible(); i++) {
    await tester.dragFrom(origin, const Offset(0, -200));
    await tester.pumpAndSettle();
  }
}

/// Drags the home list to the very bottom, building every section.
Future<void> _scrollToBottom(WidgetTester tester) async {
  final view = tester.view.physicalSize / tester.view.devicePixelRatio;
  final origin = Offset(view.width / 2, view.height * 0.75);
  for (var i = 0; i < 14; i++) {
    await tester.dragFrom(origin, const Offset(0, -260));
    await tester.pumpAndSettle();
  }
}

/// Loads the SDK's real Roboto so text metrics match a device (the
/// Ahem fallback font would overflow rows that fit fine with Roboto).
/// Mirrors test/responsive_a11y_test.dart; missing files are skipped.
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
  testWidgets('keeps the strings the app-level smoke tests assert', (
    tester,
  ) async {
    await _mockIme(tester);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Dashboard'), findsWidgets);
    expect(find.text('Try your keyboard'), findsOneWidget);
    expect(find.textContaining('AI actions used'), findsWidgets);
    expect(find.byIcon(Icons.settings), findsOneWidget);
  });

  testWidgets('setup hero: not enabled shows primary CTA and step indicator', (
    tester,
  ) async {
    final log = await _mockIme(tester);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Keyboard not enabled yet'), findsOneWidget);
    expect(find.text('Not enabled'), findsOneWidget);
    expect(find.text('Enable keyboard'), findsOneWidget);
    expect(find.text('1'), findsWidgets);
    expect(find.text('Enable'), findsWidgets);

    await tester.tap(find.text('Enable keyboard'));
    await tester.pump();
    expect(log.calls, contains('openInputMethodSettings'));
  });

  testWidgets('setup hero: enabled but not selected uses select CTA', (
    tester,
  ) async {
    final log = await _mockIme(tester, enabled: true);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Enabled — select to use'), findsOneWidget);
    expect(find.text('Enabled'), findsWidgets);

    await tester.tap(find.widgetWithText(FilledButton, 'Select keyboard'));
    await tester.pump();
    expect(log.calls, contains('showKeyboardPicker'));
  });

  testWidgets('setup hero: active state shows success message', (tester) async {
    await _mockIme(tester, enabled: true, selected: true);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('TypeGenius AI is active'), findsOneWidget);
    expect(find.text('Active'), findsWidgets);
    expect(
      find.text('Active — your keyboard is ready everywhere'),
      findsOneWidget,
    );
    expect(find.text('Enable keyboard'), findsNothing);
  });

  testWidgets('sandbox sample chips write into the shared controller', (
    tester,
  ) async {
    await _mockIme(tester);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    for (final sample in <String>[
      '25*4=',
      'today',
      'ami bhalo achi',
      'namaste',
    ]) {
      expect(find.text(sample), findsOneWidget);
    }

    await tester.tap(find.text('ami bhalo achi'));
    await tester.pump();

    final field = tester.widget<TextField>(find.byType(TextField));
    expect(field.controller?.text, 'ami bhalo achi');
  });

  testWidgets('dashboard renders every stat label plus Key Hub pill', (
    tester,
  ) async {
    await _mockIme(tester);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(
            onboardingDone: true,
            aiUsageCount: 7,
            lastAiModel: 'gemini-2.0-flash',
            hubUrl: 'https://hub.example',
            appId: 'app',
            appToken: 'token',
          ),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    for (final label in <String>[
      'Language',
      'Theme preset',
      'Shortcut macros',
      'AI model',
      'AI actions used',
      'Last AI model',
      'AI Key Hub',
    ]) {
      expect(find.text(label), findsWidgets, reason: 'missing $label');
    }
    expect(find.text('Configured'), findsWidgets);
    expect(find.text('7'), findsOneWidget);
    expect(find.text('gemini-2.0-flash'), findsOneWidget);
  });

  testWidgets('AI Key Hub pill reads Not configured without a config', (
    tester,
  ) async {
    await _mockIme(tester);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Not configured'), findsWidgets);
  });

  testWidgets('quick settings switches report copyWith updates', (
    tester,
  ) async {
    await _mockIme(tester);
    final captured = <SettingsModel>[];
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (next) async => captured.add(next),
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    await _scrollTo(tester, find.text('Haptic feedback'));
    expect(find.text('Haptic feedback'), findsOneWidget);
    expect(find.text('Key sound'), findsOneWidget);
    expect(find.text('Number row'), findsOneWidget);

    await _scrollTo(tester, find.text('Key sound'));
    await tester.tap(find.text('Key sound'));
    await tester.pump();
    expect(captured, isNotEmpty);
    expect(captured.last.sound, isTrue);
    expect(captured.last.haptics, isTrue); // untouched fields preserved
  });

  testWidgets('AI settings tile opens SettingsPage.ai', (tester) async {
    await _mockIme(tester);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    final tile = find.text('AI settings');
    await _scrollTo(tester, tile);
    await tester.tap(tile);
    await tester.pumpAndSettle();

    final screen = tester.widget<SettingsScreen>(find.byType(SettingsScreen));
    expect(screen.initialPage, SettingsPage.ai);
  });

  testWidgets('quick nav tiles open the matching settings page', (
    tester,
  ) async {
    await _mockIme(tester);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    for (final entry in <(String, SettingsPage)>[
      ('Languages', SettingsPage.languages),
      ('Appearance', SettingsPage.appearance),
      ('Clipboard', SettingsPage.clipboard),
      ('Voice typing', SettingsPage.voice),
      ('Privacy', SettingsPage.privacy),
    ]) {
      final finder = find.descendant(
        of: find.byType(HomeScreen),
        matching: find.text(entry.$1),
      );
      await _scrollTo(tester, finder);
      await tester.tap(finder);
      await tester.pumpAndSettle();
      final screen = tester.widget<SettingsScreen>(find.byType(SettingsScreen));
      expect(screen.initialPage, entry.$2);
      Navigator.of(tester.element(find.byType(SettingsScreen))).pop();
      await tester.pumpAndSettle();
    }
  });

  testWidgets('keyboard preview is rendered on home', (tester) async {
    await _mockIme(tester);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();
    await _scrollTo(tester, find.text('Keyboard preview'));
    expect(find.text('Keyboard preview'), findsOneWidget);
  });

  testWidgets('renders in light, dark and AMOLED without error', (
    tester,
  ) async {
    for (final variant in <(Brightness, bool)>[
      (Brightness.light, false),
      (Brightness.dark, false),
      (Brightness.dark, true),
    ]) {
      await _mockIme(tester, enabled: true, selected: true);
      await tester.pumpWidget(
        _wrap(
          HomeScreen(
            settings: const SettingsModel(onboardingDone: true),
            onChanged: (_) async {},
            imeBridge: const ImeBridge(),
          ),
          brightness: variant.$1,
          amoled: variant.$2,
        ),
      );
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull);
      expect(find.text('Dashboard'), findsWidgets);
    }
  });

  testWidgets('every tappable control meets the 44px minimum target', (
    tester,
  ) async {
    await _mockIme(tester);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    for (final element in find.byType(InkWell).evaluate()) {
      // Material chips put the padded hit target around a smaller InkWell.
      // Measure that outer chip target rather than its visual ink child.
      final actionChip = find
          .ancestor(
            of: find.byWidget(element.widget),
            matching: find.byType(ActionChip),
          )
          .evaluate();
      final choiceChip = find
          .ancestor(
            of: find.byWidget(element.widget),
            matching: find.byType(ChoiceChip),
          )
          .evaluate();
      final target = actionChip.isNotEmpty
          ? find.byWidget(actionChip.single.widget)
          : choiceChip.isNotEmpty
          ? find.byWidget(choiceChip.single.widget)
          : find.byWidget(element.widget);
      final size = tester.getSize(target);
      expect(
        size.height,
        greaterThanOrEqualTo(TgTokens.minTapTarget - 0.01),
        reason: '$target is smaller than 44px',
      );
    }
  });

  testWidgets('enabled-not-selected shows exactly one Select action', (
    tester,
  ) async {
    await _mockIme(tester, enabled: true);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Select keyboard'), findsOneWidget);
    expect(
      find.widgetWithText(FilledButton, 'Select keyboard'),
      findsOneWidget,
    );
  });

  testWidgets('failed status refresh shows an error hero, never active, '
      'and Retry recovers', (tester) async {
    final bridge = _FakeBridge()
      ..enabled = true
      ..selected = true
      ..fail = true;
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: bridge,
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(tester.takeException(), isNull);
    expect(find.text('Status unknown'), findsOneWidget);
    expect(find.text('Could not check keyboard status'), findsOneWidget);
    expect(find.text('Retry'), findsOneWidget);
    expect(find.text('TypeGenius AI is active'), findsNothing);
    expect(find.text('Active'), findsNothing);
    expect(find.text('Enable keyboard'), findsNothing);
    expect(find.text('Select keyboard'), findsNothing);

    bridge.fail = false;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();

    expect(find.text('TypeGenius AI is active'), findsOneWidget);
    expect(find.text('Retry'), findsNothing);
  });

  testWidgets('selected-without-enabled is never shown as active', (
    tester,
  ) async {
    await _mockIme(tester, enabled: false, selected: true);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Keyboard not enabled yet'), findsOneWidget);
    expect(find.text('TypeGenius AI is active'), findsNothing);
    expect(find.text('Active'), findsNothing);
    expect(find.text('Enable keyboard'), findsOneWidget);
  });

  testWidgets('returning from settings with a failed reload still '
      'refreshes keyboard status safely', (tester) async {
    final bridge = _FakeBridge()
      ..enabled = true
      ..selected = true;
    var reloadCalls = 0;
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: bridge,
          onReload: () async {
            reloadCalls++;
            throw StateError('reload failed');
          },
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('TypeGenius AI is active'), findsOneWidget);

    await tester.tap(find.byIcon(Icons.settings));
    await tester.pumpAndSettle();
    expect(find.byType(SettingsScreen), findsOneWidget);

    bridge.fail = true;
    Navigator.of(tester.element(find.byType(SettingsScreen))).pop();
    await tester.pumpAndSettle();

    expect(reloadCalls, 1);
    expect(find.text('Status unknown'), findsOneWidget);
    expect(find.text('TypeGenius AI is active'), findsNothing);
    expect(tester.takeException(), isNull);
  });

  testWidgets('dashboard shows privacy-safe status, no secrets, and '
      'does not repeat the English language name', (tester) async {
    await tester.pumpWidget(
      _wrap(
        const DashboardGrid(
          settings: SettingsModel(
            onboardingDone: true,
            language: AppLanguage.bengali,
            clipboardHistoryEnabled: false,
            suggestions: true,
            autocorrect: false,
            hubUrl: 'https://hub.example',
            appId: 'secret-app',
            appToken: 'secret-token-123',
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Privacy'), findsOneWidget);
    expect(find.text('Clipboard history off'), findsOneWidget);
    expect(find.text('Typing aids'), findsOneWidget);
    expect(find.textContaining('Suggestions on'), findsOneWidget);
    expect(find.textContaining('Autocorrect off'), findsOneWidget);
    expect(find.text('Bengali · বাংলা'), findsOneWidget);
    // Configuration material is never rendered on the dashboard.
    expect(find.textContaining('secret-token'), findsNothing);
    expect(find.textContaining('hub.example'), findsNothing);
    expect(find.textContaining('secret-app'), findsNothing);

    await tester.pumpWidget(
      _wrap(const DashboardGrid(settings: SettingsModel())),
    );
    await tester.pumpAndSettle();
    expect(find.text('English'), findsOneWidget);
    expect(find.text('English · English'), findsNothing);
  });

  testWidgets('each quick-settings switch reports its own field', (
    tester,
  ) async {
    await _mockIme(tester);
    final captured = <SettingsModel>[];
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (next) async => captured.add(next),
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    await _scrollTo(tester, find.text('Haptic feedback'));
    await tester.tap(find.text('Haptic feedback'));
    await tester.pump();
    await _scrollTo(tester, find.text('Key sound'));
    await tester.tap(find.text('Key sound'));
    await tester.pump();
    await _scrollTo(tester, find.text('Number row'));
    await tester.tap(find.text('Number row'));
    await tester.pump();

    expect(captured, hasLength(3));
    expect(captured[0].haptics, isFalse);
    expect(captured[0].sound, isFalse); // untouched field preserved
    expect(captured[1].sound, isTrue);
    expect(captured[1].haptics, isTrue); // untouched field preserved
    expect(captured[2].numberRow, isFalse);
    expect(captured[2].haptics, isTrue); // untouched field preserved
  });

  testWidgets('quick settings AI tile surfaces configured status safely', (
    tester,
  ) async {
    await _mockIme(tester);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(
            onboardingDone: true,
            hubUrl: 'https://hub.example',
            appId: 'app',
            appToken: 'secret-token-123',
          ),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();
    await _scrollTo(tester, find.text('AI settings'));
    expect(find.text('AI settings'), findsOneWidget);
    expect(find.textContaining('AI only on AI Magic tap'), findsOneWidget);
    expect(find.textContaining('secret-token'), findsNothing);

    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();
    await _scrollTo(tester, find.text('AI settings'));
    expect(
      find.textContaining('Not configured · tap to review'),
      findsOneWidget,
    );
  });

  testWidgets('narrow layout: stacked tiles, two-column nav, no overflow', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 640);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    await _mockIme(tester, enabled: true);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Dashboard'), findsWidgets);

    // The lazy ListView only builds the nav grid near the bottom.
    await _scrollToBottom(tester);
    final grid = tester.widget<GridView>(find.byType(GridView));
    expect(
      (grid.gridDelegate as SliverGridDelegateWithFixedCrossAxisCount)
          .crossAxisCount,
      2,
    );
    expect(find.text('Voice typing'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('wide layout caps content width and uses four nav columns', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(900, 900);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    await _mockIme(tester, enabled: true, selected: true);
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(onboardingDone: true),
          onChanged: (_) async {},
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(tester.getSize(find.byType(ListView)).width, 640);
    expect(find.text('Dashboard'), findsWidgets);

    // The lazy ListView only builds the nav grid near the bottom.
    await _scrollToBottom(tester);
    final grid = tester.widget<GridView>(find.byType(GridView));
    expect(
      (grid.gridDelegate as SliverGridDelegateWithFixedCrossAxisCount)
          .crossAxisCount,
      4,
    );
    expect(tester.takeException(), isNull);
  });

  testWidgets('sandbox language follows settings and persists changes', (
    tester,
  ) async {
    await _mockIme(tester);
    final captured = <SettingsModel>[];
    await tester.pumpWidget(
      _wrap(
        HomeScreen(
          settings: const SettingsModel(
            onboardingDone: true,
            language: AppLanguage.hindi,
            aiUsageCount: 5,
          ),
          onChanged: (next) async => captured.add(next),
          imeBridge: const ImeBridge(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    final hindi = tester.widget<ChoiceChip>(
      find.byKey(const ValueKey<String>('sandbox-lang-hi')),
    );
    expect(hindi.selected, isTrue);

    await tester.tap(find.text('বাংলা'));
    await tester.pumpAndSettle();

    expect(captured, hasLength(1));
    expect(captured.single.language, AppLanguage.bengali);
    // Other settings are carried over untouched.
    expect(captured.single.aiUsageCount, 5);
    expect(captured.single.onboardingDone, isTrue);
  });
}
