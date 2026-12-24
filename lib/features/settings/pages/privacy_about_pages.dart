import 'package:material_ui/material_ui.dart';

class PrivacySettingsPage extends StatelessWidget {
  const PrivacySettingsPage({super.key});

  static const _commitments = <(IconData, String)>[
    (
      Icons.keyboard,
      'Your typing stays on your phone. Keystrokes are never sent to AI.',
    ),
    (
      Icons.auto_awesome,
      'Text is sent to your AI Key Hub only when you explicitly tap an '
          'AI Magic action, and only the text you chose (selection or current '
          'field text).',
    ),
    (
      Icons.lock_outline,
      'In password fields and fields marked “no personalized learning”, '
          'AI actions, suggestions learning and clipboard capture are disabled.',
    ),
    (
      Icons.content_paste,
      'Clipboard history is stored only on this device, is never uploaded '
          'automatically, and can be cleared any time in Settings > Clipboard.',
    ),
    (
      Icons.key,
      'The AI Key Hub Connected App token for this build is injected at '
          'build time (CI secret to dart-define): it is not entered in '
          'Settings, never committed to git, and never written to logs. Like '
          'any API-client token embedded in an app binary it can be extracted '
          'from the APK, so the hub scopes it with a daily quota.',
    ),
    (
      Icons.mic,
      'Voice typing uses Android\'s system speech recogniser; audio is '
          'handled by Android/Google services per your device settings.',
    ),
    (
      Icons.delete_sweep,
      'Clear local history any time: Settings > Clipboard > Clear '
          'clipboard history.',
    ),
  ];

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Text(
          'TypeGenius AI privacy commitments',
          style: Theme.of(context).textTheme.titleMedium
              ?.copyWith(fontWeight: FontWeight.w600),
        ),
        const SizedBox(height: 12),
        Card(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 4),
            child: Column(
              children: <Widget>[
                for (final (icon, text) in _commitments)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 14),
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: <Widget>[
                        Icon(icon, size: 19, color: scheme.primary),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Text(
                            text,
                            style: const TextStyle(height: 1.35),
                          ),
                        ),
                      ],
                    ),
                  ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}

class AboutSettingsPage extends StatelessWidget {
  const AboutSettingsPage({super.key});

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Card(
          child: Padding(
            padding: const EdgeInsets.all(20),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Row(
                  children: <Widget>[
                    Container(
                      width: 44,
                      height: 44,
                      decoration: BoxDecoration(
                        color: scheme.primary.withValues(alpha: 0.14),
                        borderRadius: BorderRadius.circular(12),
                      ),
                      child: Icon(Icons.auto_awesome, color: scheme.primary),
                    ),
                    const SizedBox(width: 12),
                    const Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: <Widget>[
                        Text(
                          'TypeGenius AI',
                          style: TextStyle(
                            fontSize: 18,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                        Text('com.keshabstudios.typegenius'),
                      ],
                    ),
                  ],
                ),
                const SizedBox(height: 14),
                Text(
                  'Flutter settings app + native Kotlin InputMethodService '
                  'keyboard. AI features run through your existing AI Key Hub '
                  'gateway (POST /functions/v1/ai-chat) using the Connected '
                  'App baked into this build at compile time — no provider '
                  'keys in source.',
                  style: TextStyle(color: scheme.onSurfaceVariant, height: 1.4),
                ),
                const SizedBox(height: 12),
                const Text('Languages: English · বাংলা · हिन्दी'),
                const SizedBox(height: 8),
                Text(
                  'Offline word lists: FrequencyWords by Hermit Dave '
                  '(OpenSubtitles 2018), CC BY-SA 4.0.',
                  style: TextStyle(
                    color: scheme.onSurfaceVariant,
                    fontSize: 12,
                  ),
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}
