import '../settings/settings_model.dart';

/// Token-budget policy for keyboard rewrites. Kept as integer constants so
/// the estimate never goes through a (potentially huge) double.
const int _minTokens = 256;
const int _maxTokens = 1024;
const int _promptHeadroom = 128;

/// Rune count at which `ceil(runes / 2) + _promptHeadroom` reaches
/// [_maxTokens]; counting beyond it cannot change the answer.
const int _saturationRunes = (_maxTokens - _promptHeadroom) * 2 - 1;

/// The AI Magic writing actions offered in the keyboard panel.
enum AiAction {
  fixGrammar('Fix Grammar', 'typegenius_fix_grammar'),
  improve('Improve Writing', 'typegenius_improve'),
  rewrite('Rewrite Text', 'typegenius_rewrite'),
  professional('Make Professional', 'typegenius_professional'),
  friendly('Make Friendly', 'typegenius_friendly'),
  shorter('Make Shorter', 'typegenius_shorter'),
  longer('Make Longer', 'typegenius_longer'),
  translate('Translate', 'typegenius_translate'),
  generateReply('Generate Reply', 'typegenius_reply'),
  summarize('Summarize', 'typegenius_summarize');

  const AiAction(this.label, this.feature);

  final String label;

  /// Sent as the native endpoint's `feature` field (≤64 chars server-side).
  final String feature;

  String systemPrompt({required AppLanguage targetLanguage}) {
    const base =
        'You are the writing assistant inside TypeGenius AI keyboard. '
        'Return ONLY the resulting text: no quotes, no preamble, no '
        'explanation. Preserve the meaning and any names, numbers and links.';
    final target = targetLanguage.nativeLabel;
    return switch (this) {
      AiAction.fixGrammar =>
        '$base Fix grammar, spelling and punctuation. Keep the original '
            'language and script. If the input is Roman Bengali or Roman '
            'Hindi (Latin letters), rewrite it in the correct native script.',
      AiAction.improve =>
        '$base Improve clarity, flow and word choice while keeping the '
            'original language, script and tone.',
      AiAction.rewrite =>
        '$base Rewrite the text differently while keeping the same meaning, '
            'language and script.',
      AiAction.professional =>
        '$base Rewrite it in a polished professional tone, in the same '
            'language and script as the input.',
      AiAction.friendly =>
        '$base Rewrite it warmly and friendly, in the same language and '
            'script as the input.',
      AiAction.shorter =>
        '$base Make it noticeably shorter while keeping the key meaning, '
            'in the same language and script.',
      AiAction.longer =>
        '$base Expand it with helpful detail while keeping the same '
            'meaning, in the same language and script.',
      AiAction.translate =>
        '$base Translate the input into $target. Detect the source language '
            'yourself. If the input is Roman Bengali (e.g. "ami aj office '
            'jabo na") treat it as Bengali, and Roman Hindi as Hindi. '
            'Output in the correct native script for $target.',
      AiAction.generateReply =>
        '$base Write a suitable reply to the input message. Reply in the '
            'same language and script as the input (prefer $target when '
            'the input language is ambiguous). Keep it natural and brief.',
      AiAction.summarize =>
        '$base Summarize the input in one or two short sentences, in the '
            'same language and script as the input.',
    };
  }

  int maxTokensFor(String input) {
    // Count Unicode scalar values, not UTF-16 code units: Bengali/Hindi
    // text with combining marks, emoji (surrogate pairs) and mixed-script
    // input must not be charged double for a single character.
    //
    // Counting stops as soon as the budget saturates, so a very long paste
    // stays bounded in work and cannot overflow the estimate arithmetic.
    final iterator = input.runes.iterator;
    var runes = 0;
    while (runes < _saturationRunes && iterator.moveNext()) {
      runes++;
    }
    // Integer ceil(runes / 2), plus headroom for the system prompt and the
    // hub's reply. Keyboard rewrites are short; the hub clamps to 16384
    // anyway, and this side keeps the established 256–1024 bounds.
    final estimated = (runes + 1) ~/ 2 + _promptHeadroom;
    if (estimated < _minTokens) return _minTokens;
    if (estimated > _maxTokens) return _maxTokens;
    return estimated;
  }
}

/// Builds the `messages` array for the native AI Key Hub endpoint.
List<Map<String, String>> buildAiMessages(
  AiAction action,
  String input, {
  required AppLanguage targetLanguage,
}) {
  final text = input.trim();
  if (text.isEmpty) {
    throw ArgumentError.value(input, 'input', 'AI input must not be empty.');
  }
  return <Map<String, String>>[
    <String, String>{
      'role': 'system',
      'content': action.systemPrompt(targetLanguage: targetLanguage),
    },
    <String, String>{'role': 'user', 'content': text},
  ];
}
