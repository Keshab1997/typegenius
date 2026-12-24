import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/core/theme/app_theme.dart';
import 'package:typegenius/features/home/home_screen.dart';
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

void main() {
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
      final size = tester.getSize(find.byWidget(element.widget));
      expect(
        size.height,
        greaterThanOrEqualTo(TgTokens.minTapTarget - 0.01),
        reason: '${element.widget} is smaller than 44px',
      );
    }
  });
}
