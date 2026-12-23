import 'package:flutter_test/flutter_test.dart';
import 'package:typegenius/core/input/transliteration.dart';

void main() {
  const t = TransliterationService();

  test('Bengali dictionary sentence from the spec example', () {
    expect(t.toBengali('ami bhalo achi'), 'আমি ভালো আছি');
  });

  test('Bengali Roman typing converts common words', () {
    expect(t.toBengali('ami aj office jabo na'), 'আমি আজ অফিস যাব না');
    expect(
      t.toBengali('tumi kemon acho'.replaceAll('acho', 'achi')),
      'তুমি কেমন আছি',
    );
  });

  test('punctuation and spacing are preserved', () {
    expect(t.toBengali('ami bhalo achi.'), 'আমি ভালো আছি.');
  });

  test('Hindi dictionary sentence', () {
    expect(
      t.toHindi('main aaj office nahi jaunga'),
      'मैं आज ऑफ़िस नहीं जाऊँगा',
    );
    expect(t.toHindi('main theek hoon'), 'मैं ठीक हूँ');
  });

  test('phonetic fallback: bhaat -> ভাত / भात', () {
    expect(t.toBengali('bhaat'), 'ভাত');
    expect(t.toHindi('bhaat'), 'भात');
  });

  test('case-insensitive dictionary lookup', () {
    expect(t.toBengali('Ami Bhalo Achi'), 'আমি ভালো আছি');
  });
}
