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
    await tester.pump();
    expect(find.text('Dashboard'), findsOneWidget);
    expect(find.textContaining('AI actions used'), findsOneWidget);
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
