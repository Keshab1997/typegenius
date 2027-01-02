import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:typegenius/core/input/suggestions.dart';
import 'package:typegenius/core/input/transliteration.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/features/home/widgets/sandbox_card.dart';

const TransliterationService _translit = TransliterationService();
const SuggestionEngine _engine = SuggestionEngine();

Widget _host({
  required TextEditingController controller,
  AppLanguage language = AppLanguage.english,
  ValueChanged<AppLanguage>? onLanguageChanged,
}) {
  return MaterialApp(
    home: Scaffold(
      body: SingleChildScrollView(
        child: SandboxCard(
          controller: controller,
          language: language,
          onLanguageChanged: onLanguageChanged,
        ),
      ),
    ),
  );
}

const String _suggestionPrefix = 'sandbox-suggestion-';

/// Labels of the suggestion chips currently shown, in display order.
List<String> _suggestionLabels(WidgetTester tester) {
  final finder = find.byWidgetPredicate(
    (w) =>
        w.key is ValueKey<String> &&
        (w.key! as ValueKey<String>).value.startsWith(_suggestionPrefix),
  );
  return <String>[
    for (final element in finder.evaluate())
      (element.widget.key! as ValueKey<String>).value.substring(
        _suggestionPrefix.length,
      ),
  ];
}

Finder _nativePreview() =>
    find.byKey(const ValueKey<String>('sandbox-native-preview'));

/// Places the text and a collapsed cursor exactly at [cursor].
void _setText(TextEditingController controller, String text, int cursor) {
  controller.value = TextEditingValue(
    text: text,
    selection: TextSelection.collapsed(offset: cursor),
  );
}

void main() {
  group('language selector', () {
    testWidgets('starts on the given language and marks it selected', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(
        _host(controller: controller, language: AppLanguage.hindi),
      );
      await tester.pumpAndSettle();

      final hindi = tester.widget<ChoiceChip>(
        find.byKey(const ValueKey<String>('sandbox-lang-hi')),
      );
      final english = tester.widget<ChoiceChip>(
        find.byKey(const ValueKey<String>('sandbox-lang-en')),
      );
      expect(hindi.selected, isTrue);
      expect(english.selected, isFalse);
    });

    testWidgets('tapping a language reports it and updates the selector', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      final reported = <AppLanguage>[];
      await tester.pumpWidget(
        _host(controller: controller, onLanguageChanged: reported.add),
      );
      await tester.pumpAndSettle();

      await tester.tap(find.text('বাংলা'));
      await tester.pumpAndSettle();

      expect(reported, <AppLanguage>[AppLanguage.bengali]);
      final bengali = tester.widget<ChoiceChip>(
        find.byKey(const ValueKey<String>('sandbox-lang-bn')),
      );
      expect(bengali.selected, isTrue);
    });

    testWidgets('re-tapping the selected language reports nothing', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      final reported = <AppLanguage>[];
      await tester.pumpWidget(
        _host(controller: controller, onLanguageChanged: reported.add),
      );
      await tester.pumpAndSettle();

      await tester.tap(find.text('English'));
      await tester.pumpAndSettle();
      expect(reported, isEmpty);
    });

    testWidgets('a parent language change is reflected in the selector', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(_host(controller: controller));
      await tester.pumpAndSettle();

      await tester.pumpWidget(
        _host(controller: controller, language: AppLanguage.bengali),
      );
      await tester.pumpAndSettle();

      final bengali = tester.widget<ChoiceChip>(
        find.byKey(const ValueKey<String>('sandbox-lang-bn')),
      );
      expect(bengali.selected, isTrue);
    });

    testWidgets('switching language keeps the typed text', (tester) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(_host(controller: controller));
      await tester.enterText(find.byType(TextField), 'namaste');
      await tester.pump();

      await tester.tap(find.text('हिन्दी'));
      await tester.pumpAndSettle();

      expect(controller.text, 'namaste');
    });
  });

  group('native preview', () {
    testWidgets('Bengali Roman input previews through TransliterationService', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(
        _host(controller: controller, language: AppLanguage.bengali),
      );
      await tester.enterText(find.byType(TextField), 'ami bhalo');
      await tester.pump();

      final expected = _translit.toBengali('ami bhalo');
      expect(expected, isNot('ami bhalo'));
      expect(find.text('Preview: $expected'), findsOneWidget);
      expect(expected, matches(RegExp('[\u0980-\u09FF]')));
    });

    testWidgets('Hindi Roman input previews through TransliterationService', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(
        _host(controller: controller, language: AppLanguage.hindi),
      );
      await tester.enterText(find.byType(TextField), 'namaste');
      await tester.pump();

      final expected = _translit.toHindi('namaste');
      expect(find.text('Preview: $expected'), findsOneWidget);
      expect(expected, matches(RegExp('[\u0900-\u097F]')));
    });

    testWidgets('English shows no native preview', (tester) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(_host(controller: controller));
      await tester.enterText(find.byType(TextField), 'ami bhalo');
      await tester.pump();

      expect(_nativePreview(), findsNothing);
    });

    testWidgets('no preview when the text is already native script', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(
        _host(controller: controller, language: AppLanguage.bengali),
      );
      await tester.enterText(find.byType(TextField), 'আমি ভালো');
      await tester.pump();

      expect(_nativePreview(), findsNothing);
    });
  });

  group('offline suggestions', () {
    testWidgets('English suggestions come from SuggestionEngine', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(_host(controller: controller));
      await tester.enterText(find.byType(TextField), 'wor');
      await tester.pump();

      final expected = _engine.suggest(
        'wor',
        language: AppLanguage.english,
        limit: 3,
      );
      expect(expected, isNotEmpty);
      expect(_suggestionLabels(tester), expected);
    });

    testWidgets('Bengali suggestions query the native form of the word', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(
        _host(controller: controller, language: AppLanguage.bengali),
      );
      await tester.enterText(find.byType(TextField), 'ami');
      await tester.pump();

      final expected = _engine.suggest(
        _translit.toBengali('ami'),
        language: AppLanguage.bengali,
        limit: 3,
      );
      expect(_suggestionLabels(tester), expected);
    });

    testWidgets('no suggestions when the cursor follows punctuation', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(_host(controller: controller));
      await tester.enterText(find.byType(TextField), 'tom,');
      await tester.pump();

      expect(_suggestionLabels(tester), isEmpty);
    });

    testWidgets('no suggestions for a range selection', (tester) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(_host(controller: controller));
      controller.value = const TextEditingValue(
        text: 'hello wor',
        selection: TextSelection(baseOffset: 0, extentOffset: 5),
      );
      await tester.pump();

      expect(_suggestionLabels(tester), isEmpty);
    });

    testWidgets('typing never autocorrects the text', (tester) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(_host(controller: controller));
      await tester.enterText(find.byType(TextField), 'teh');
      await tester.pump();

      expect(controller.text, 'teh');
    });
  });

  group('suggestion insertion', () {
    testWidgets('replaces only the word at the cursor and keeps punctuation', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(_host(controller: controller));
      // Cursor sits right after "wor" (index 10), before the "!".
      _setText(controller, 'hello, wor!', 10);
      await tester.pump();

      final suggestion = _engine
          .suggest('wor', language: AppLanguage.english, limit: 3)
          .first;
      await tester.tap(
        find.byKey(ValueKey<String>('$_suggestionPrefix$suggestion')),
      );
      await tester.pump();

      expect(controller.text, 'hello, $suggestion!');
      expect(controller.selection.isCollapsed, isTrue);
      expect(controller.selection.baseOffset, 7 + suggestion.length);
    });

    testWidgets('a mid-word cursor keeps the text after it', (tester) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(_host(controller: controller));
      // Cursor after "wor" inside "world": the "ld" must survive.
      _setText(controller, 'hello world', 9);
      await tester.pump();

      final suggestion = _engine
          .suggest('wor', language: AppLanguage.english, limit: 3)
          .first;
      await tester.tap(
        find.byKey(ValueKey<String>('$_suggestionPrefix$suggestion')),
      );
      await tester.pump();

      expect(controller.text, 'hello ${suggestion}ld');
      expect(controller.selection.baseOffset, 6 + suggestion.length);
    });

    testWidgets('Bengali suggestion replaces the Roman word only', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await tester.pumpWidget(
        _host(controller: controller, language: AppLanguage.bengali),
      );
      _setText(controller, 'bhalo ami', 9);
      await tester.pump();

      final suggestion = _engine
          .suggest(
            _translit.toBengali('ami'),
            language: AppLanguage.bengali,
            limit: 3,
          )
          .first;
      await tester.tap(
        find.byKey(ValueKey<String>('$_suggestionPrefix$suggestion')),
      );
      await tester.pump();

      expect(controller.text, 'bhalo $suggestion');
      expect(controller.selection.baseOffset, 6 + suggestion.length);
    });
  });

  testWidgets('sample chips still write into the controller', (tester) async {
    final controller = TextEditingController();
    addTearDown(controller.dispose);
    await tester.pumpWidget(_host(controller: controller));
    await tester.pumpAndSettle();

    await tester.tap(find.text('namaste'));
    await tester.pump();

    expect(controller.text, 'namaste');
    expect(controller.selection.baseOffset, 'namaste'.length);
  });
}
