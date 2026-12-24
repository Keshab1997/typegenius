import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/features/onboarding/onboarding_screen.dart';
import 'package:typegenius/platform/ime_bridge.dart';

void main() {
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

  Future<void> mount(WidgetTester tester, List<SettingsModel> saved) async {
    await tester.pumpWidget(
      MaterialApp(
        home: OnboardingScreen(
          settings: const SettingsModel(),
          imeBridge: const ImeBridge(),
          onChanged: (value) async => saved.add(value),
        ),
      ),
    );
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
}
