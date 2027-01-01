import 'package:material_ui/material_ui.dart';

import '../../../core/widgets/tg_components.dart';

class PrivacySettingsPage extends StatelessWidget {
  const PrivacySettingsPage({super.key});

  // Messaging mirrors PRIVACY.md exactly — edit both together.
  static const _onDevice = <(IconData, String)>[
    (
      Icons.keyboard,
      'Your typing stays on your phone. Keystrokes are never sent to AI.',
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
  ];

  static const _aiAndCredentials = <(IconData, String)>[
    (
      Icons.auto_awesome,
      'Text is sent to your AI Key Hub only when you explicitly tap an '
          'AI Magic action, and only the text you chose (selection or current '
          'field text).',
    ),
    (
      Icons.key,
      'The AI Key Hub Connected App token for this build is injected at '
          'build time (CI secret to dart-define): it is not entered in '
          'Settings, never committed to git, and never written to logs. Like '
          'any API-client token embedded in an app binary it can be extracted '
          'from the APK, so the hub scopes it with a daily quota.',
    ),
  ];

  static const _voiceAndControls = <(IconData, String)>[
    (
      Icons.mic,
      'Voice typing uses Android\'s system speech recogniser by default. '
          'If you choose the offline engine (tinyasr), audio is processed '
          'entirely on-device and never leaves the phone.',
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

    Widget commitmentCard(String title, List<(IconData, String)> items) =>
        Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            TgSectionHeader(title),
            Card(
              child: Padding(
                padding: const EdgeInsets.fromLTRB(16, 16, 16, 4),
                child: Column(
                  children: <Widget>[
                    for (final (icon, text) in items)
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

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
      children: <Widget>[
        // Header.
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Row(
              children: <Widget>[
                TgIconBadge(
                  icon: Icons.privacy_tip_outlined,
                  color: scheme.primary,
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: <Widget>[
                      Semantics(
                        header: true,
                        child: Text(
                          'Privacy commitments',
                          style: Theme.of(context).textTheme.titleMedium
                              ?.copyWith(fontWeight: FontWeight.w700),
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        'What never leaves your phone',
                        style: TextStyle(
                          fontSize: 13,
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
        const SizedBox(height: 4),
        commitmentCard('On-device by default', _onDevice),
        commitmentCard('AI & credentials', _aiAndCredentials),
        commitmentCard('Voice & your controls', _voiceAndControls),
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
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
      children: <Widget>[
        // Header.
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Row(
              children: <Widget>[
                TgIconBadge(icon: Icons.auto_awesome, color: scheme.primary),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: <Widget>[
                      Semantics(
                        header: true,
                        child: Text(
                          'TypeGenius AI',
                          style: Theme.of(context).textTheme.titleMedium
                              ?.copyWith(fontWeight: FontWeight.w700),
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        'com.keshabstudios.typegenius',
                        style: TextStyle(
                          fontSize: 13,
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

        // What it is.
        TgSectionHeader('What it is'),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Text(
              'Flutter settings app + native Kotlin InputMethodService '
              'keyboard. AI features run through your existing AI Key Hub '
              'gateway (POST /functions/v1/ai-chat) using the Connected '
              'App baked into this build at compile time — no provider '
              'keys in source.',
              style: TextStyle(color: scheme.onSurfaceVariant, height: 1.4),
            ),
          ),
        ),

        // Languages & offline data.
        TgSectionHeader('Languages & offline data'),
        TgSettingsGroup(
          children: <Widget>[
            const TgSettingsTile(
              icon: Icons.translate,
              title: 'Languages',
              subtitle: 'English · বাংলা · हिन्दी',
            ),
            const TgSettingsTile(
              icon: Icons.offline_bolt_outlined,
              title: 'Offline word lists',
              subtitle: 'Hermit Dave · CC BY-SA 4.0',
            ),
          ],
        ),
      ],
    );
  }
}
