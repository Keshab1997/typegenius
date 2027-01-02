import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:typegenius/app/typegenius_app.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/core/settings/settings_repository.dart';

void main() {
  testWidgets('onboarding shows when not completed', (tester) async {
    await tester.pumpWidget(
      TypeGeniusApp(
        repository: InMemorySettingsRepository(),
        initialSettings: const SettingsModel(),
      ),
    );
    await tester.pump();
    expect(find.text('TypeGenius AI'), findsOneWidget);
    expect(find.text('Continue'), findsOneWidget);
  });

  testWidgets('home dashboard shows when onboarding done', (tester) async {
    await tester.pumpWidget(
      TypeGeniusApp(
        repository: InMemorySettingsRepository(),
        initialSettings: const SettingsModel(onboardingDone: true),
      ),
    );
    await tester.pumpAndSettle();
    final scrollable = find.byType(Scrollable).first;
    await tester.scrollUntilVisible(
      find.text('Try your keyboard'),
      300,
      scrollable: scrollable,
    );
    expect(find.text('Try your keyboard'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('Dashboard'),
      300,
      scrollable: scrollable,
    );
    expect(find.text('Dashboard'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.textContaining('AI actions used'),
      300,
      scrollable: scrollable,
    );
    expect(find.textContaining('AI actions used'), findsOneWidget);
  });

  testWidgets('clipboard item can be deleted individually in settings', (
    tester,
  ) async {
    final repo = InMemorySettingsRepository(
      const SettingsModel(
        onboardingDone: true,
        clipboardHistory: <String>['alpha clip', 'beta clip'],
      ),
    );
    await tester.pumpWidget(
      TypeGeniusApp(repository: repo, initialSettings: repo.value),
    );
    await tester.pump();
    await tester.tap(find.byIcon(Icons.settings));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Clipboard'));
    await tester.pumpAndSettle();
    expect(find.text('alpha clip'), findsOneWidget);
    expect(find.text('beta clip'), findsOneWidget);
    await tester.tap(find.byTooltip('Delete clip').first);
    await tester.pumpAndSettle();
    expect(find.text('alpha clip'), findsNothing);
    expect(find.text('beta clip'), findsOneWidget);
    expect(repo.value.clipboardHistory, <String>['beta clip']);
  });

  testWidgets('settings AI page can be opened from quick settings', (
    tester,
  ) async {
    await tester.pumpWidget(
      TypeGeniusApp(
        repository: InMemorySettingsRepository(),
        initialSettings: const SettingsModel(onboardingDone: true),
      ),
    );
    await tester.pump();
    await tester.tap(find.byIcon(Icons.settings));
    await tester.pumpAndSettle();
    expect(find.text('AI settings'), findsOneWidget);
    await tester.tap(find.text('AI settings'));
    await tester.pumpAndSettle();
    // Credentials are build-time config, never Settings fields.
    expect(find.text('App token'), findsNothing);
    expect(find.text('AI Key Hub URL'), findsNothing);
    expect(find.textContaining('configured at build time'), findsOneWidget);
    expect(find.text('Model'), findsOneWidget);
    expect(find.byType(TextField), findsWidgets);
  });
}
