import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';

/// Locale the keyboard passes to speech recognition (mirrors the Kotlin side).
String voiceLocaleTag(AppLanguage language) => switch (language) {
  AppLanguage.english => 'en-IN',
  AppLanguage.bengali => 'bn-IN',
  AppLanguage.hindi => 'hi-IN',
};

class VoiceSettingsPage extends StatelessWidget {
  const VoiceSettingsPage({
    super.key,
    required this.settings,
    required this.onRequestMic,
  });

  final SettingsModel settings;
  final Future<bool> Function() onRequestMic;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Text(
              'Voice typing uses Android\'s built-in speech recognition and '
              'works without AI Key Hub. Microphone permission is asked only '
              'when you tap the mic key — nothing is recorded in the background.\n\n'
              'For the best Bengali typing, turn on “Google Voice Typing” in '
              'Android keyboard settings. The mic key then opens it and '
              'returns here when you finish.',
              style: TextStyle(color: scheme.onSurfaceVariant, height: 1.4),
            ),
          ),
        ),
        const SizedBox(height: 12),
        Card(
          child: ListTile(
            leading: Icon(Icons.mic_none, color: scheme.primary),
            title: const Text('Speech language'),
            subtitle: Text(
              '${settings.language.label} (${voiceLocaleTag(settings.language)}) — follows the keyboard language',
            ),
          ),
        ),
        const SizedBox(height: 14),
        FilledButton.icon(
          icon: const Icon(Icons.mic),
          label: const Text('Allow microphone'),
          onPressed: () async {
            final granted = await onRequestMic();
            if (!context.mounted) return;
            ScaffoldMessenger.of(context).showSnackBar(
              SnackBar(
                content: Text(
                  granted
                      ? 'Microphone allowed. Tap 🎤 on the keyboard to dictate.'
                      : 'Microphone not allowed yet — Android will ask you.',
                ),
              ),
            );
          },
        ),
      ],
    );
  }
}
