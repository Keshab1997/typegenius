import 'package:flutter_test/flutter_test.dart';
import 'package:typegenius/core/settings/settings_model.dart';
import 'package:typegenius/features/settings/pages/voice_page.dart';

void main() {
  test('voice page shows the locale the keyboard really uses', () {
    expect(voiceLocaleTag(AppLanguage.english), 'en-IN');
    expect(voiceLocaleTag(AppLanguage.bengali), 'bn-IN');
    expect(voiceLocaleTag(AppLanguage.hindi), 'hi-IN');
  });
}
