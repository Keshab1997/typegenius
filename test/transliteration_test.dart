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

  test('phonetic fallback joins consonant clusters with a virama', () {
    // "mitra" is in neither dictionary: মি + ত্ + র / मि + त् + र.
    expect(t.toBengali('mitra'), 'মিত্র');
    expect(t.toHindi('mitra'), 'मित्र');
    expect(t.toBengali('sristi'), 'সৃষ্টি');
    expect(t.toHindi('krishna'), 'कृष्ण');
  });

  test('phonetic fallback handles au and oi vowel signs', () {
    expect(t.toBengali('kaur'), 'কৌর');
    expect(t.toHindi('kaur'), 'कौर');
    expect(t.toBengali('koi'), 'কৈ');
    expect(t.toHindi('koi'), 'कै');
  });

  test('phonetic fallback handles the chh digraph', () {
    // Without the digraph these would start with च / চ + হ.
    expect(t.toHindi('chhal'), 'छल');
    expect(t.toBengali('chhal'), 'ছল');
    expect(t.toBengali('chhoto bari'), 'ছোট বাড়ি');
  });

  test('independent oo is the long-u vowel in both scripts', () {
    expect(t.toBengali('oo'), 'ঊ');
    expect(t.toHindi('oo'), 'ऊ');
  });

  test('Bengali dictionary covers everyday additions', () {
    expect(t.toBengali('ami ekhane achi'), 'আমি এখানে আছি');
    expect(t.toBengali('tumi kothay keno'), 'তুমি কোথায় কেন');
  });

  test('Hindi dictionary covers everyday additions', () {
    expect(t.toHindi('main bahar gaya'), 'मैं बाहर गया');
    expect(t.toHindi('yeh kaisa hai'), 'यह कैसा है');
  });

  test('Hindi case-insensitive dictionary lookup', () {
    expect(t.toHindi('Main Theek Hoon'), 'मैं ठीक हूँ');
  });

  test('punctuation, spacing and digits are preserved', () {
    expect(t.toBengali('ami, tumi; se!'), 'আমি, তুমি; সে!');
    expect(t.toHindi('main 2 din se...'), 'मैं 2 दिन से...');
    expect(t.toBengali('ami2'), 'আমি2');
  });

  test('empty, punctuation-only and native-script input pass through', () {
    expect(t.toBengali(''), '');
    expect(t.toHindi('?!'), '?!');
    expect(t.toBengali('আমি ভালো'), 'আমি ভালো');
    expect(t.toHindi('मैं ठीक'), 'मैं ठीक');
  });

  test('unknown words fall back phonetically and keep apostrophes', () {
    expect(t.toBengali("ma'er"), contains("'"));
  });
}
