import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/tg_components.dart';

/// Quick settings switches card — Haptic feedback, Key sound, Number row.
///
/// Each switch writes back through the supplied [onChanged] using
/// [SettingsModel.copyWith] so state ownership stays in the app shell.
class QuickSettingsCard extends StatelessWidget {
  const QuickSettingsCard({
    super.key,
    required this.settings,
    required this.onChanged,
    required this.onOpenAi,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;
  final VoidCallback onOpenAi;

  @override
  Widget build(BuildContext context) {
    return Card(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: TgTokens.spaceXs),
        child: Column(
          children: <Widget>[
            SwitchListTile(
              secondary: const TgIconBadge(icon: Icons.vibration, size: 36),
              title: const Text('Haptic feedback'),
              subtitle: const Text('Subtle tap on every key press'),
              value: settings.haptics,
              onChanged: (v) => onChanged(settings.copyWith(haptics: v)),
            ),
            SwitchListTile(
              secondary: const TgIconBadge(
                icon: Icons.volume_up_outlined,
                size: 36,
              ),
              title: const Text('Key sound'),
              subtitle: const Text('Play a soft click while typing'),
              value: settings.sound,
              onChanged: (v) => onChanged(settings.copyWith(sound: v)),
            ),
            SwitchListTile(
              secondary: const TgIconBadge(icon: Icons.pin_outlined, size: 36),
              title: const Text('Number row'),
              subtitle: const Text('Show 1–0 above the letter keys'),
              value: settings.numberRow,
              onChanged: (v) => onChanged(settings.copyWith(numberRow: v)),
            ),
            const Divider(height: 1),
            TgSettingsTile(
              icon: Icons.auto_awesome,
              iconColor: AppPalette.accent,
              title: 'AI settings',
              // Privacy-safe AI status only: configured or not, never
              // any hub URL, app id or token value.
              subtitle: settings.hasAiConfig
                  ? 'Configured · AI only on AI Magic tap'
                  : 'Not configured · tap to review',
              onTap: onOpenAi,
            ),
          ],
        ),
      ),
    );
  }
}
