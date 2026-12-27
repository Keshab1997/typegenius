import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/tg_components.dart';

/// Locale the keyboard passes to speech recognition (mirrors the Kotlin side).
String voiceLocaleTag(AppLanguage language) => switch (language) {
  AppLanguage.english => 'en-IN',
  AppLanguage.bengali => 'bn-IN',
  AppLanguage.hindi => 'hi-IN',
};

class VoiceSettingsPage extends StatefulWidget {
  const VoiceSettingsPage({
    super.key,
    required this.settings,
    required this.onRequestMic,
  });

  final SettingsModel settings;
  final Future<bool> Function() onRequestMic;

  @override
  State<VoiceSettingsPage> createState() => _VoiceSettingsPageState();
}

class _VoiceSettingsPageState extends State<VoiceSettingsPage> {
  /// null = not checked yet, true = granted, false = denied.
  bool? _micGranted;

  /// True while the permission request is in flight; disables the button so
  /// a double tap cannot open two system prompts.
  bool _requesting = false;

  /// Set when the request itself failed; the user can retry safely.
  String? _requestError;

  SettingsModel get settings => widget.settings;

  Future<void> _requestMic() async {
    if (_requesting) return;
    setState(() {
      _requesting = true;
      _requestError = null;
    });
    try {
      final granted = await widget.onRequestMic();
      if (!mounted) return;
      setState(() {
        _micGranted = granted;
        _requesting = false;
      });
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            granted
                ? 'Microphone allowed. Tap 🎤 on the keyboard to dictate.'
                : 'Microphone not allowed yet — Android will ask you.',
          ),
        ),
      );
    } catch (_) {
      if (!mounted) return;
      setState(() {
        _requesting = false;
        _requestError =
            'Could not reach the microphone permission prompt. Please retry.';
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final locale = voiceLocaleTag(settings.language);

    final (pillLabel, pillColor, pillIcon) = switch (_micGranted) {
      true => ('Allowed', AppPalette.success, Icons.mic_none),
      false => ('Blocked', AppPalette.danger, Icons.mic_off),
      null => ('Not checked', AppPalette.warning, Icons.mic_none),
    };

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
      children: <Widget>[
        // Header with live mic-permission status pill.
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Row(
                  children: <Widget>[
                    TgIconBadge(icon: Icons.mic_none, color: scheme.primary),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Text(
                        'Voice typing',
                        style: Theme.of(context).textTheme.titleMedium
                            ?.copyWith(fontWeight: FontWeight.w700),
                      ),
                    ),
                    Semantics(
                      container: true,
                      label: 'Microphone status: $pillLabel',
                      child: ExcludeSemantics(
                        child: TgStatusPill(
                          label: pillLabel,
                          color: pillColor,
                          icon: pillIcon,
                        ),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 12),
                Text(
                  'Voice typing uses Android\'s built-in speech recognition and '
                  'works without AI Key Hub. Microphone permission is asked only '
                  'when you tap the mic key — nothing is recorded in the background.\n\n'
                  'For the best Bengali typing, turn on “Google Voice Typing” in '
                  'Android keyboard settings. The mic key then opens it and '
                  'returns here when you finish.',
                  style: TextStyle(color: scheme.onSurfaceVariant, height: 1.4),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),

        // Real recognition locale the keyboard will use.
        TgSectionHeader('Recognition language'),
        TgSettingsGroup(
          children: <Widget>[
            TgSettingsTile(
              icon: Icons.translate,
              title: settings.language.label,
              subtitle: 'Follows keyboard language',
              trailing: Container(
                padding: const EdgeInsets.symmetric(
                  horizontal: 10,
                  vertical: 5,
                ),
                decoration: BoxDecoration(
                  color: scheme.primary.withValues(alpha: 0.12),
                  borderRadius: BorderRadius.circular(TgTokens.radiusLg),
                  border: Border.all(
                    color: scheme.primary.withValues(alpha: 0.30),
                  ),
                ),
                child: Text(
                  locale,
                  style: TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w700,
                    color: scheme.primary,
                  ),
                ),
              ),
            ),
          ],
        ),
        const SizedBox(height: 18),
        FilledButton.icon(
          icon: const Icon(Icons.mic),
          label: Text(_requesting ? 'Requesting…' : 'Allow microphone'),
          onPressed: _requesting ? null : _requestMic,
        ),
        if (_requestError != null) ...<Widget>[
          const SizedBox(height: 10),
          Semantics(
            liveRegion: true,
            child: Text(_requestError!, style: TextStyle(color: scheme.error)),
          ),
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              icon: const Icon(Icons.refresh, size: 18),
              label: const Text('Retry'),
              onPressed: _requesting ? null : _requestMic,
            ),
          ),
        ],
      ],
    );
  }
}
