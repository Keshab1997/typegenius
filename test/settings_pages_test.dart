import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/features/settings/pages/ai_settings_page.dart';
import 'package:typegenius/features/settings/pages/typing_page.dart';
import 'package:typegenius/core/widgets/keyboard_preview.dart';
import 'package:typegenius/core/widgets/tg_components.dart';
import 'package:typegenius/features/settings/settings_screen.dart';
import 'package:typegenius/platform/ime_bridge.dart';

class _FakeImeBridge extends ImeBridge {
  bool micRequested = false;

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
  Future<bool> requestMicrophonePermission() async {
    micRequested = true;
    return true;
  }
}

Widget _wrap(Widget child) => MaterialApp(home: child);

Widget _screen(
  SettingsModel settings,
  ValueChanged<SettingsModel> onChanged, {
  required SettingsPage page,
  ImeBridge? imeBridge,
}) => SettingsScreen(
  settings: settings,
  onChanged: (next) async => onChanged(next),
  imeBridge: imeBridge ?? _FakeImeBridge(),
  initialPage: page,
);

void main() {
  _registerSettingsRegressionTests();
  testWidgets('Appearance shows a live KeyboardPreview and accent swatches', (
    tester,
  ) async {
    var current = const SettingsModel();
    await tester.pumpWidget(
      _wrap(
        _screen(
          current,
          (next) => current = next,
          page: SettingsPage.appearance,
        ),
      ),
    );
    expect(find.byType(KeyboardPreview), findsOneWidget);
    for (final label in <String>[
      'Accent Purple',
      'Accent Electric blue',
      'Accent Rose',
      'Accent Emerald',
      'Accent Amber',
    ]) {
      expect(find.bySemanticsLabel(label), findsOneWidget, reason: label);
    }
    await tester.ensureVisible(find.bySemanticsLabel('Accent Emerald'));
    await tester.pumpAndSettle();
    await tester.tap(find.bySemanticsLabel('Accent Emerald'));
    await tester.pump();
    expect(current.accentColorValue, 0xFF10B981);
  });

  testWidgets('Appearance keyboard height slider shows a percent value label', (
    tester,
  ) async {
    var current = const SettingsModel();
    await tester.pumpWidget(
      _wrap(
        _screen(
          current,
          (next) => current = next,
          page: SettingsPage.appearance,
        ),
      ),
    );
    await tester.scrollUntilVisible(
      find.text('100%'),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('100%'), findsOneWidget);
    expect(find.byType(Slider), findsOneWidget);
    await tester.ensureVisible(find.byType(Slider));
    await tester.pumpAndSettle();
    await tester.drag(find.byType(Slider), const Offset(120, 0));
    await tester.pumpAndSettle();
    await tester.drag(find.byType(Slider), const Offset(80, 0));
    await tester.pumpAndSettle();
    expect(current.keyboardHeightFactor, greaterThan(1.0));
  });

  testWidgets('AI page shows status pill, usage stats and model fields', (
    tester,
  ) async {
    const initial = SettingsModel(
      aiUsageCount: 12,
      lastAiModel: 'hub/balanced',
    );
    await tester.pumpWidget(
      _wrap(_screen(initial, (_) {}, page: SettingsPage.ai)),
    );
    expect(find.byType(TgStatusPill), findsWidgets);
    expect(find.text('Not configured'), findsOneWidget);
    expect(find.textContaining('configured at build time'), findsOneWidget);
    expect(find.text('Model'), findsOneWidget);
    expect(find.byType(TextField), findsWidgets);
    // Credentials are build-time config, never Settings fields.
    expect(find.text('App token'), findsNothing);
    expect(find.text('AI Key Hub URL'), findsNothing);
    // Usage stats tiles.
    await tester.scrollUntilVisible(
      find.text('AI actions used'),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('AI actions used'), findsOneWidget);
    expect(find.text('12 on this device'), findsOneWidget);
    expect(find.text('Last model'), findsOneWidget);
    // The same value is shown in the usage tile and in the Model field.
    expect(find.text('hub/balanced'), findsWidgets);
  });

  testWidgets('AI status pill flips to Configured when a build token exists', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(
        _screen(
          const SettingsModel(appToken: 'build-token'),
          (_) {},
          page: SettingsPage.ai,
        ),
      ),
    );
    expect(find.text('Configured'), findsOneWidget);
    expect(find.text('Not configured'), findsNothing);
  });

  testWidgets('Typing page keeps switch wiring with On/Off value labels', (
    tester,
  ) async {
    var current = const SettingsModel();
    await tester.pumpWidget(
      _wrap(
        _screen(current, (next) => current = next, page: SettingsPage.typing),
      ),
    );
    expect(find.text('On'), findsWidgets);
    expect(find.text('Off'), findsOneWidget); // sound defaults to off
    expect(find.text('Haptic strength'), findsOneWidget);
    expect(find.text('18 ms'), findsOneWidget);
    await tester.ensureVisible(find.byType(Switch).last);
    await tester.pumpAndSettle();
    await tester.tap(find.byType(Switch).last); // number row
    await tester.pump();
    expect(current.numberRow, isFalse);
    // Re-render with the new settings (stand-in for the parent app).
    await tester.pumpWidget(
      _wrap(
        _screen(current, (next) => current = next, page: SettingsPage.typing),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Off'), findsNWidgets(2));
    expect(current.suggestions, isTrue); // untouched switches stay wired
    expect(current.hapticStrengthMs, 18);
  });

  testWidgets('Clipboard page shows pinned/recent sections and privacy note', (
    tester,
  ) async {
    const initial = SettingsModel(
      clipboardHistory: <String>['one clip', 'two clip'],
      pinnedClips: <String>['keep me'],
    );
    await tester.pumpWidget(
      _wrap(_screen(initial, (_) {}, page: SettingsPage.clipboard)),
    );
    expect(
      find.textContaining('only on this device'),
      findsOneWidget,
      reason: 'local-only privacy note',
    );
    expect(find.text('PINNED'), findsOneWidget);
    expect(find.text('RECENT'), findsOneWidget);
    expect(find.byTooltip('Delete clip'), findsNWidgets(2));
    expect(find.byTooltip('Unpin'), findsOneWidget);
    // One destructive action only — the danger-outlined button below.
    expect(find.text('Clear all'), findsNothing);
    await tester.scrollUntilVisible(
      find.text('Clear clipboard history'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('Clear clipboard history'), findsOneWidget);
  });

  testWidgets('Languages page shows native labels and layout toggles', (
    tester,
  ) async {
    var current = const SettingsModel();
    await tester.pumpWidget(
      _wrap(
        _screen(
          current,
          (next) => current = next,
          page: SettingsPage.languages,
        ),
      ),
    );
    expect(find.text('English'), findsOneWidget);
    expect(find.text('বাংলা'), findsOneWidget);
    expect(find.text('हिन्दी'), findsOneWidget);
    await tester.tap(find.text('বাংলা (কখ)'));
    await tester.pump();
    expect(current.bnInputMode, 'native');
    await tester.tap(find.text('বাংলা'));
    await tester.pump();
    expect(current.language, AppLanguage.bengali);
  });

  testWidgets('Voice page shows locale status and requests mic permission', (
    tester,
  ) async {
    final bridge = _FakeImeBridge();
    await tester.pumpWidget(
      _wrap(
        _screen(
          const SettingsModel(language: AppLanguage.bengali),
          (_) {},
          page: SettingsPage.voice,
          imeBridge: bridge,
        ),
      ),
    );
    expect(
      find.bySemanticsLabel('Microphone status: Not checked'),
      findsOneWidget,
    );
    expect(find.text('Not checked'), findsOneWidget);
    await _scrollTo(tester, 'Allow microphone');
    expect(find.textContaining('bn-IN'), findsWidgets);
    await tester.tap(find.text('Allow microphone'));
    await tester.pumpAndSettle();
    expect(bridge.micRequested, isTrue);
    await _scrollTo(tester, 'Allowed', delta: -300);
    expect(find.text('Allowed'), findsOneWidget);
    // Flush the snackbar's auto-dismiss timer.
    await tester.pump(const Duration(seconds: 5));
    await tester.pumpAndSettle();
  });

  testWidgets('Privacy page leads with an icon badge and exact commitments', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(_screen(const SettingsModel(), (_) {}, page: SettingsPage.privacy)),
    );
    expect(find.byType(TgIconBadge), findsWidgets);
    expect(find.text('Privacy commitments'), findsOneWidget);
    expect(
      find.textContaining('Keystrokes are never sent to AI'),
      findsOneWidget,
    );
    expect(find.textContaining('never uploaded automatically'), findsOneWidget);
    expect(find.textContaining('injected at build time'), findsOneWidget);
  });

  testWidgets('About page shows the icon badge header and package id', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(_screen(const SettingsModel(), (_) {}, page: SettingsPage.about)),
    );
    expect(find.byType(TgIconBadge), findsWidgets);
    expect(find.text('TypeGenius AI'), findsOneWidget);
    expect(find.text('com.keshabstudios.typegenius'), findsOneWidget);
    expect(find.text('WHAT IT IS'), findsOneWidget);
  });
}

class FlakyMicImeBridge extends _FakeImeBridge {
  int calls = 0;

  @override
  Future<bool> requestMicrophonePermission() async {
    calls++;
    if (calls == 1) throw StateError('system prompt unavailable');
    return true;
  }
}

/// Forces a narrow phone-sized viewport (320 x 640 logical px).
void _useNarrowView(WidgetTester tester) {
  tester.view.physicalSize = const Size(320, 640);
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

/// Scrolls a lazily built ListView until [text] is actually on screen, so
/// taps land on the widget instead of outside the 800x600 test viewport.
Future<void> _scrollTo(
  WidgetTester tester,
  String text, {
  double delta = 300,
}) async {
  await tester.scrollUntilVisible(
    find.text(text),
    delta,
    scrollable: find.byType(Scrollable).first,
  );
  await tester.ensureVisible(find.text(text));
  await tester.pumpAndSettle();
}

FilledButton _saveButton(WidgetTester tester) => tester.widget<FilledButton>(
  find.widgetWithText(FilledButton, 'Save AI settings'),
);

void _registerSettingsRegressionTests() {
  group('input validation', () {
    test('AI model and provider accept hub ids and reject junk', () {
      expect(validateAiModel(''), isNull);
      expect(validateAiModel('auto'), isNull);
      expect(validateAiModel('hub/balanced'), isNull);
      expect(validateAiModel('llama-3.1:8b'), isNull);
      expect(validateAiModel('bad model!'), isNotNull);
      expect(validateAiModel('a' * 65), contains('64'));
      expect(validateAiProvider('openai'), isNull);
      expect(validateAiProvider('<script>'), isNotNull);
    });

    test('custom prompt chip fields are required and bounded', () {
      expect(validatePromptLabel('  '), 'Enter a label.');
      expect(validatePromptLabel('Hinglish → EN'), isNull);
      expect(validatePromptLabel('x' * 33), contains('32'));
      expect(validatePromptText(''), 'Enter an instruction.');
      expect(validatePromptText('x' * 501), contains('500'));
    });

    test('macro trigger rejects spaces and empty expansion', () {
      expect(validateMacroTrigger('omw'), isNull);
      expect(validateMacroTrigger('on my way'), contains('spaces'));
      expect(validateMacroTrigger(''), isNotNull);
      expect(validateMacroExpansion('On my way!'), isNull);
      expect(validateMacroExpansion(' '), isNotNull);
    });
  });

  testWidgets('AI page blocks save and shows an error for an invalid model', (
    tester,
  ) async {
    SettingsModel? saved;
    await tester.pumpWidget(
      _wrap(
        _screen(
          const SettingsModel(),
          (next) => saved = next,
          page: SettingsPage.ai,
        ),
      ),
    );
    await _scrollTo(tester, 'Save AI settings');
    expect(_saveButton(tester).onPressed, isNotNull);
    await tester.enterText(find.byType(TextField).first, 'bad model!');
    await tester.pump();
    expect(
      find.text('Use letters, numbers and / . _ : - only.'),
      findsOneWidget,
    );
    expect(_saveButton(tester).onPressed, isNull);
    expect(saved, isNull);
  });

  testWidgets('AI page saves a valid model and provider', (tester) async {
    SettingsModel? saved;
    await tester.pumpWidget(
      _wrap(
        _screen(
          const SettingsModel(),
          (next) => saved = next,
          page: SettingsPage.ai,
        ),
      ),
    );
    await tester.enterText(find.byType(TextField).first, 'hub/speed');
    await tester.enterText(find.byType(TextField).at(1), 'openai');
    await tester.pump();
    await _scrollTo(tester, 'Save AI settings');
    await tester.tap(find.text('Save AI settings'));
    await tester.pump();
    expect(saved?.model, 'hub/speed');
    expect(saved?.provider, 'openai');
    await tester.pump(const Duration(seconds: 5));
    await tester.pumpAndSettle();
  });

  testWidgets('AI warm ping failure shows a safe message and a Retry button', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(_screen(const SettingsModel(), (_) {}, page: SettingsPage.ai)),
    );
    await _scrollTo(tester, 'Test connection (warm ping)');
    await tester.tap(find.text('Test connection (warm ping)'));
    await tester.pumpAndSettle();
    expect(find.textContaining('warm ping failed'), findsOneWidget);
    expect(find.text('Retry'), findsOneWidget);
    // Retry runs the same check again and stays in a safe retryable state.
    await _scrollTo(tester, 'Retry');
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.textContaining('warm ping failed'), findsOneWidget);
    expect(find.text('Retry'), findsOneWidget);
    expect(find.textContaining('Exception'), findsNothing);
  });

  testWidgets('AI write test never leaks raw exception text', (tester) async {
    await tester.pumpWidget(
      _wrap(_screen(const SettingsModel(), (_) {}, page: SettingsPage.ai)),
    );
    await _scrollTo(tester, 'Test: Fix Grammar sample');
    await tester.tap(find.text('Test: Fix Grammar sample'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Unexpected error'), findsNothing);
    expect(find.textContaining('AiHubException'), findsNothing);
  });

  testWidgets('custom prompt dialog validates before saving', (tester) async {
    SettingsModel? saved;
    await tester.pumpWidget(
      _wrap(
        _screen(
          const SettingsModel(),
          (next) => saved = next,
          page: SettingsPage.ai,
        ),
      ),
    );
    await _scrollTo(tester, 'Add');
    await tester.tap(find.text('Add'));
    await tester.pumpAndSettle();
    final dialogFields = find.descendant(
      of: find.byType(AlertDialog),
      matching: find.byType(TextField),
    );
    await tester.enterText(dialogFields.at(0), '   ');
    await tester.pump();
    expect(find.text('Enter a label.'), findsOneWidget);
    FilledButton save() => tester.widget<FilledButton>(
      find.descendant(
        of: find.byType(AlertDialog),
        matching: find.widgetWithText(FilledButton, 'Save'),
      ),
    );
    expect(save().onPressed, isNull);

    await tester.enterText(dialogFields.at(0), 'Short BN Reply');
    await tester.enterText(dialogFields.at(1), 'Reply briefly in Bengali');
    await tester.pump();
    expect(save().onPressed, isNotNull);
    await tester.tap(find.widgetWithText(FilledButton, 'Save').last);
    await tester.pumpAndSettle();
    expect(saved?.customAiPrompts.single.label, 'Short BN Reply');
    expect(saved?.customAiPrompts.single.prompt, 'Reply briefly in Bengali');
  });

  testWidgets('macro dialog rejects spaces in the shortcut', (tester) async {
    SettingsModel? saved;
    await tester.pumpWidget(
      _wrap(
        _screen(
          const SettingsModel(),
          (next) => saved = next,
          page: SettingsPage.typing,
        ),
      ),
    );
    await _scrollTo(tester, 'Add');
    await tester.tap(find.text('Add'));
    await tester.pumpAndSettle();
    final dialogFields = find.descendant(
      of: find.byType(AlertDialog),
      matching: find.byType(TextField),
    );
    await tester.enterText(dialogFields.at(0), 'on my way');
    await tester.enterText(dialogFields.at(1), 'On my way!');
    await tester.pump();
    expect(find.text('Shortcuts cannot contain spaces.'), findsOneWidget);
    await tester.tap(find.widgetWithText(FilledButton, 'Save').last);
    await tester.pump();
    expect(saved, isNull);

    await tester.enterText(dialogFields.at(0), 'omw');
    await tester.pump();
    await tester.tap(find.widgetWithText(FilledButton, 'Save').last);
    await tester.pumpAndSettle();
    expect(saved?.macros.single.trigger, 'omw');
    expect(saved?.macros.single.expansion, 'On my way!');
  });

  testWidgets('accent swatches and theme presets have 48dp tap targets', (
    tester,
  ) async {
    await tester.pumpWidget(
      _wrap(
        _screen(const SettingsModel(), (_) {}, page: SettingsPage.appearance),
      ),
    );
    final swatch = tester.getSize(find.bySemanticsLabel('Accent Rose'));
    expect(swatch.width, greaterThanOrEqualTo(48));
    expect(swatch.height, greaterThanOrEqualTo(48));
    await tester.ensureVisible(find.bySemanticsLabel('Theme Ocean'));
    await tester.pumpAndSettle();
    final preset = tester.getSize(find.bySemanticsLabel('Theme Ocean'));
    expect(preset.height, greaterThanOrEqualTo(48));
  });

  testWidgets('voice mic request failure is safe and retryable', (
    tester,
  ) async {
    final bridge = FlakyMicImeBridge();
    await tester.pumpWidget(
      _wrap(
        _screen(
          const SettingsModel(),
          (_) {},
          page: SettingsPage.voice,
          imeBridge: bridge,
        ),
      ),
    );
    await _scrollTo(tester, 'Allow microphone');
    await tester.tap(find.text('Allow microphone'));
    await tester.pumpAndSettle();
    expect(
      find.text(
        'Could not reach the microphone permission prompt. Please retry.',
      ),
      findsOneWidget,
    );
    expect(find.textContaining('system prompt unavailable'), findsNothing);
    await _scrollTo(tester, 'Retry');
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(bridge.calls, 2);
    await _scrollTo(tester, 'Allowed', delta: -300);
    expect(find.text('Allowed'), findsOneWidget);
    await tester.pump(const Duration(seconds: 5));
    await tester.pumpAndSettle();
  });

  for (final page in SettingsPage.values) {
    testWidgets('${page.name} page does not overflow on a 320dp phone', (
      tester,
    ) async {
      _useNarrowView(tester);
      await tester.pumpWidget(
        _wrap(_screen(const SettingsModel(), (_) {}, page: page)),
      );
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull);
    });
  }
}
