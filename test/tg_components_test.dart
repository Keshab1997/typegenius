import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/core/theme/app_theme.dart';
import 'package:typegenius/core/widgets/keyboard_preview.dart';
import 'package:typegenius/core/widgets/tg_components.dart';

Widget _wrap(Widget child, {Brightness brightness = Brightness.dark}) {
  return MaterialApp(
    theme: buildTypeGeniusTheme(
      brightness: brightness,
      accent: AppPalette.accent,
    ),
    home: Scaffold(
      body: SingleChildScrollView(
        child: Padding(padding: const EdgeInsets.all(16), child: child),
      ),
    ),
  );
}

void main() {
  testWidgets('TgSectionHeader renders upper-cased label and trailing', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(const TgSectionHeader('Keyboard', trailing: Icon(Icons.add))),
    );
    expect(find.text('KEYBOARD'), findsOneWidget);
    expect(find.byIcon(Icons.add), findsOneWidget);
  });

  testWidgets('TgSettingsTile shows chevron only when tappable', (
    tester,
  ) async {
    var tapped = 0;
    await tester.pumpWidget(
      _wrap(
        Column(
          children: <Widget>[
            TgSettingsTile(
              icon: Icons.language,
              title: 'Languages',
              subtitle: 'English',
              onTap: () => tapped++,
            ),
            const TgSettingsTile(icon: Icons.lock, title: 'Static row'),
          ],
        ),
      ),
    );
    expect(find.byIcon(Icons.chevron_right), findsOneWidget);
    await tester.tap(find.text('Languages'));
    expect(tapped, 1);
  });

  testWidgets('TgSettingsGroup renders dividers between children', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(
        const TgSettingsGroup(
          children: <Widget>[
            TgSettingsTile(icon: Icons.palette, title: 'One'),
            TgSettingsTile(icon: Icons.mic, title: 'Two'),
            TgSettingsTile(icon: Icons.lock, title: 'Three'),
          ],
        ),
      ),
    );
    expect(find.byType(Divider), findsNWidgets(2));
  });

  testWidgets('TgStatusPill renders dot variant and icon variant', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(
        const Column(
          children: <Widget>[
            TgStatusPill(label: 'Active', color: AppPalette.success),
            TgStatusPill(
              label: 'AI ready',
              color: AppPalette.accent,
              icon: Icons.auto_awesome,
            ),
          ],
        ),
      ),
    );
    expect(find.text('Active'), findsOneWidget);
    expect(find.text('AI ready'), findsOneWidget);
    expect(find.byIcon(Icons.auto_awesome), findsOneWidget);
  });

  testWidgets('TgHeroCard builds in both brightnesses', (tester) async {
    for (final brightness in Brightness.values) {
      await tester.pumpWidget(
        _wrap(
          const TgHeroCard(child: Text('Hero content')),
          brightness: brightness,
        ),
      );
      expect(find.text('Hero content'), findsOneWidget);
    }
  });

  testWidgets('KeyboardPreview renders keys and respects number row toggle', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(const KeyboardPreview(settings: SettingsModel())),
    );
    expect(find.text('q'), findsOneWidget);
    expect(find.text('English'), findsOneWidget);
    expect(find.text('1'), findsOneWidget); // number row on by default

    await tester.pumpWidget(
      _wrap(const KeyboardPreview(settings: SettingsModel(numberRow: false))),
    );
    expect(find.text('1'), findsNothing);
    expect(find.text('q'), findsOneWidget);
  });

  testWidgets('KeyboardPreview is inert (ignores pointer input)', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(const KeyboardPreview(settings: SettingsModel())),
    );
    expect(find.byType(IgnorePointer), findsWidgets);
  });

  test('AMOLED theme uses true-black scaffold background', () {
    final amoled = buildTypeGeniusTheme(
      brightness: Brightness.dark,
      accent: AppPalette.accent,
      amoled: true,
    );
    expect(amoled.scaffoldBackgroundColor, Colors.black);
    final normal = buildTypeGeniusTheme(
      brightness: Brightness.dark,
      accent: AppPalette.accent,
    );
    expect(normal.scaffoldBackgroundColor, AppPalette.darkBackground);
  });
}
