import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';

class LanguagesSettingsPage extends StatelessWidget {
  const LanguagesSettingsPage({
    super.key,
    required this.settings,
    required this.onChanged,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Text(
          'Keyboard language — switch any time with the 🌐 key on the keyboard.',
          style: TextStyle(color: scheme.onSurfaceVariant),
        ),
        const SizedBox(height: 12),
        Card(
          child: RadioGroup<AppLanguage>(
            groupValue: settings.language,
            onChanged: (v) {
              if (v != null) onChanged(settings.copyWith(language: v));
            },
            child: Column(
              children: <Widget>[
                for (final language in AppLanguage.values)
                  RadioListTile<AppLanguage>(
                    title: Text('${language.label} · ${language.nativeLabel}'),
                    subtitle: Text(language.localeTag),
                    value: language,
                  ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 14),
        Text('Bengali layout', style: Theme.of(context).textTheme.titleSmall),
        const SizedBox(height: 8),
        SegmentedButton<String>(
          segments: const <ButtonSegment<String>>[
            ButtonSegment(value: 'phonetic', label: Text('বাংলা (Abc)')),
            ButtonSegment(value: 'native', label: Text('বাংলা (কখ)')),
          ],
          selected: <String>{settings.bnInputMode},
          onSelectionChanged: (v) =>
              onChanged(settings.copyWith(bnInputMode: v.first)),
        ),
        const SizedBox(height: 14),
        Text('Hindi layout', style: Theme.of(context).textTheme.titleSmall),
        const SizedBox(height: 8),
        SegmentedButton<String>(
          segments: const <ButtonSegment<String>>[
            ButtonSegment(value: 'phonetic', label: Text('हिन्दी (Abc)')),
            ButtonSegment(value: 'native', label: Text('हिन्दी (कख)')),
          ],
          selected: <String>{settings.hiInputMode},
          onSelectionChanged: (v) =>
              onChanged(settings.copyWith(hiInputMode: v.first)),
        ),
        const SizedBox(height: 14),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(14),
            child: Text(
              'Bengali and Hindi support both Roman phonetic typing (e.g. '
              '"ami bhalo achi", "main theek hoon") and direct native keys '
              '(কখ / कख). English digits stay on the top row with Bengali/Hindi '
              'digits on long-press. Long-press period (.) for "।" (danda).',
              style: TextStyle(color: scheme.onSurfaceVariant, height: 1.4),
            ),
          ),
        ),
      ],
    );
  }
}
