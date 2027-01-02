import 'package:material_ui/material_ui.dart';

import '../../../core/input/suggestions.dart';
import '../../../core/input/transliteration.dart';
import '../../../core/settings/settings_model.dart';
import '../../../core/theme/app_theme.dart';

/// "Try your keyboard" sandbox card.
///
/// A single [TextField] (shared [TextEditingController]) with a language
/// selector, an offline native-script preview for Roman input, and offline
/// suggestions for the word at the cursor. Tapping a sample chip drops its
/// text into the field so the user can preview typing behaviour without
/// leaving the app.
///
/// Everything here is on-device: [TransliterationService] and
/// [SuggestionEngine] only. No network or AI call is made.
class SandboxCard extends StatefulWidget {
  const SandboxCard({
    super.key,
    required this.controller,
    this.language = AppLanguage.english,
    this.onLanguageChanged,
  });

  final TextEditingController controller;

  /// Language the sandbox starts in. Changing it from the parent updates
  /// the selector; user taps are reported through [onLanguageChanged].
  final AppLanguage language;

  final ValueChanged<AppLanguage>? onLanguageChanged;

  @override
  State<SandboxCard> createState() => _SandboxCardState();
}

class _SandboxCardState extends State<SandboxCard> {
  final FocusNode _focus = FocusNode();
  late AppLanguage _language = widget.language;

  static const TransliterationService _translit = TransliterationService();
  static const SuggestionEngine _suggestions = SuggestionEngine();
  static const int _maxSuggestions = 3;

  /// The word immediately before the cursor: letters, marks or digits.
  /// Punctuation and spaces end the word, so `tom,` yields no word and
  /// suggestion taps never swallow surrounding punctuation.
  static final RegExp _wordBeforeCursor = RegExp(
    r'[\p{L}\p{M}\p{N}]+$',
    unicode: true,
  );

  static const List<String> _samples = <String>[
    '25*4=',
    'today',
    'ami bhalo achi',
    'namaste',
  ];

  @override
  void initState() {
    super.initState();
    _focus.addListener(_onFocusChange);
    widget.controller.addListener(_onTextChanged);
  }

  @override
  void didUpdateWidget(covariant SandboxCard oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.controller != widget.controller) {
      oldWidget.controller.removeListener(_onTextChanged);
      widget.controller.addListener(_onTextChanged);
    }
    if (oldWidget.language != widget.language) {
      _language = widget.language;
    }
  }

  @override
  void dispose() {
    _focus.removeListener(_onFocusChange);
    widget.controller.removeListener(_onTextChanged);
    _focus.dispose();
    // The controller is owned by the home screen — do not dispose it here.
    super.dispose();
  }

  void _onFocusChange() => setState(() {});

  void _onTextChanged() => setState(() {});

  void _selectLanguage(AppLanguage language) {
    if (language == _language) return;
    setState(() => _language = language);
    widget.onLanguageChanged?.call(language);
  }

  /// Native-script form of [text] for the selected language. English
  /// input is returned unchanged.
  String _toNative(String text, AppLanguage language) {
    switch (language) {
      case AppLanguage.bengali:
        return _translit.toBengali(text);
      case AppLanguage.hindi:
        return _translit.toHindi(text);
      case AppLanguage.english:
        return text;
    }
  }

  /// The word ending at a collapsed cursor, or null when there is no such
  /// word (range selection, cursor at start, or cursor after punctuation).
  ({int start, int end, String word})? _currentWord(TextEditingValue value) {
    final selection = value.selection;
    if (!selection.isValid || !selection.isCollapsed) return null;
    final cursor = selection.baseOffset;
    if (cursor <= 0 || cursor > value.text.length) return null;
    final match = _wordBeforeCursor.firstMatch(value.text.substring(0, cursor));
    if (match == null) return null;
    return (start: match.start, end: cursor, word: match.group(0)!);
  }

  /// Offline suggestions for the word at the cursor, in the selected
  /// language. Bengali and Hindi query with the native form of the Roman
  /// word so candidates match the native preview.
  List<String> _suggestionsFor(TextEditingValue value) {
    final current = _currentWord(value);
    if (current == null) return const <String>[];
    final query = _toNative(current.word, _language);
    return _suggestions.suggest(
      query,
      language: _language,
      limit: _maxSuggestions,
    );
  }

  /// Replaces only the word before the cursor with [suggestion]. Text
  /// before and after the word, punctuation, and the cursor position after
  /// the inserted word are all preserved. Nothing else is rewritten.
  void _applySuggestion(String suggestion) {
    final value = widget.controller.value;
    final current = _currentWord(value);
    if (current == null) return;
    final newText = value.text.replaceRange(
      current.start,
      current.end,
      suggestion,
    );
    widget.controller.value = TextEditingValue(
      text: newText,
      selection: TextSelection.collapsed(
        offset: current.start + suggestion.length,
      ),
    );
    if (!_focus.hasFocus) _focus.requestFocus();
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final focused = _focus.hasFocus;
    final value = widget.controller.value;
    final text = value.text;

    // Native preview only when it adds something: non-English language and
    // the text contains Roman letters that actually transliterate.
    final preview = _language == AppLanguage.english
        ? null
        : _toNative(text, _language);
    final showPreview =
        preview != null &&
        preview.trim().isNotEmpty &&
        preview != text &&
        RegExp('[A-Za-z]').hasMatch(text);

    final suggestionWords = _suggestionsFor(value);

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(TgTokens.spaceMd),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Text(
              'Try your keyboard',
              style: Theme.of(context).textTheme.titleSmall
                  ?.copyWith(fontWeight: FontWeight.w700),
            ),
            const SizedBox(height: 2),
            Text(
              'Tap a chip or type to preview your keyboard',
              style: TextStyle(fontSize: 12, color: scheme.onSurfaceVariant),
            ),
            const SizedBox(height: TgTokens.spaceSm),
            Wrap(
              spacing: TgTokens.spaceSm,
              runSpacing: TgTokens.spaceSm,
              children: <Widget>[
                for (final language in AppLanguage.values)
                  ChoiceChip(
                    key: ValueKey<String>('sandbox-lang-${language.code}'),
                    label: Text(
                      language.nativeLabel,
                      style: const TextStyle(fontSize: 12),
                    ),
                    selected: language == _language,
                    materialTapTargetSize: MaterialTapTargetSize.padded,
                    onSelected: (selected) {
                      if (selected) _selectLanguage(language);
                    },
                  ),
              ],
            ),
            const SizedBox(height: TgTokens.spaceSm),
            AnimatedContainer(
              duration: TgTokens.durationFast,
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(TgTokens.radiusMd),
                border: Border.all(
                  // Keep the field boundary visible unfocused too, so
                  // the tap target is discoverable without relying on
                  // the hint text alone.
                  color: focused
                      ? scheme.primary
                      : scheme.outlineVariant.withValues(alpha: 0.5),
                  width: 2,
                ),
              ),
              child: TextField(
                controller: widget.controller,
                focusNode: _focus,
                maxLines: 2,
                minLines: 1,
                decoration: InputDecoration(
                  hintText: 'Tap here to test typing, Bangla/Hindi or AI…',
                  prefixIcon: Icon(
                    Icons.edit_outlined,
                    color: focused ? scheme.primary : scheme.onSurfaceVariant,
                  ),
                  isDense: true,
                  border: InputBorder.none,
                  enabledBorder: InputBorder.none,
                  focusedBorder: InputBorder.none,
                  contentPadding: const EdgeInsets.symmetric(
                    horizontal: TgTokens.spaceMd,
                    vertical: TgTokens.spaceSm,
                  ),
                ),
              ),
            ),
            if (showPreview) ...<Widget>[
              const SizedBox(height: TgTokens.spaceXs),
              Text(
                'Preview: $preview',
                key: const ValueKey<String>('sandbox-native-preview'),
                style: TextStyle(fontSize: 13, color: scheme.onSurfaceVariant),
              ),
            ],
            if (suggestionWords.isNotEmpty) ...<Widget>[
              const SizedBox(height: TgTokens.spaceSm),
              Wrap(
                spacing: TgTokens.spaceSm,
                runSpacing: TgTokens.spaceSm,
                children: <Widget>[
                  for (final word in suggestionWords)
                    ActionChip(
                      key: ValueKey<String>('sandbox-suggestion-$word'),
                      materialTapTargetSize: MaterialTapTargetSize.padded,
                      label: Text(word, style: const TextStyle(fontSize: 12)),
                      tooltip: 'Replace word with "$word"',
                      onPressed: () => _applySuggestion(word),
                    ),
                ],
              ),
            ],
            const SizedBox(height: TgTokens.spaceSm),
            Wrap(
              spacing: TgTokens.spaceSm,
              runSpacing: TgTokens.spaceSm,
              children: <Widget>[
                for (final sample in _samples)
                  ActionChip(
                    // No compact density and generous label padding: the
                    // chip's own ink target keeps the 44px minimum without
                    // changing its compact look.
                    materialTapTargetSize: MaterialTapTargetSize.padded,
                    padding: const EdgeInsets.symmetric(
                      horizontal: TgTokens.spaceSm,
                      vertical: TgTokens.spaceMd + 3,
                    ),
                    avatar: Icon(
                      Icons.flash_on_outlined,
                      size: 15,
                      color: scheme.primary,
                    ),
                    label: Text(sample, style: const TextStyle(fontSize: 12)),
                    tooltip: 'Insert "$sample"',
                    onPressed: () {
                      widget.controller
                        ..text = sample
                        ..selection = TextSelection.collapsed(
                          offset: sample.length,
                        );
                      if (!_focus.hasFocus) _focus.requestFocus();
                    },
                  ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
