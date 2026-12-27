import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';
import '../../../core/widgets/tg_components.dart';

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
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
      children: <Widget>[
        Text(
          'Keyboard language — switch any time with the 🌐 key on the keyboard.',
          style: TextStyle(color: scheme.onSurfaceVariant),
        ),
        const SizedBox(height: 6),

        // Per-language cards — native script shown large.
        TgSectionHeader('Keyboard language'),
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
                    value: language,
                    title: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: <Widget>[
                        Text(
                          language.nativeLabel,
                          style: const TextStyle(
                            fontSize: 20,
                            fontWeight: FontWeight.w700,
                            height: 1.2,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          '${language.label} · ${language.localeTag}',
                          style: TextStyle(
                            fontSize: 12.5,
                            color: scheme.onSurfaceVariant,
                          ),
                        ),
                      ],
                    ),
                  ),
              ],
            ),
          ),
        ),

        // Bengali layout mode.
        TgSectionHeader('Bengali layout'),
        FittedBox(
          fit: BoxFit.scaleDown,
          alignment: Alignment.centerLeft,
          child: SegmentedButton<String>(
            segments: const <ButtonSegment<String>>[
              ButtonSegment(value: 'phonetic', label: Text('বাংলা (Abc)')),
              ButtonSegment(value: 'native', label: Text('বাংলা (কখ)')),
            ],
            selected: <String>{settings.bnInputMode},
            onSelectionChanged: (v) =>
                onChanged(settings.copyWith(bnInputMode: v.first)),
          ),
        ),

        // Hindi layout mode.
        TgSectionHeader('Hindi layout'),
        FittedBox(
          fit: BoxFit.scaleDown,
          alignment: Alignment.centerLeft,
          child: SegmentedButton<String>(
            segments: const <ButtonSegment<String>>[
              ButtonSegment(value: 'phonetic', label: Text('हिन्दी (Abc)')),
              ButtonSegment(value: 'native', label: Text('हिन्दी (कख)')),
            ],
            selected: <String>{settings.hiInputMode},
            onSelectionChanged: (v) =>
                onChanged(settings.copyWith(hiInputMode: v.first)),
          ),
        ),

        const SizedBox(height: 6),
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
