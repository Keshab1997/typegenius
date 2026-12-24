import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/tg_components.dart';

/// Redesigned "Dashboard" stat grid.
///
/// Each tile pairs a [TgIconBadge] with its value; the AI Key Hub tile swaps
/// the value for a [TgStatusPill] (Configured / Not configured). The heading
/// label "Dashboard" is preserved verbatim for the smoke tests.
class DashboardGrid extends StatelessWidget {
  const DashboardGrid({super.key, required this.settings});

  final SettingsModel settings;

  static String _formatPreset(String preset) {
    if (preset == 'amoled') return 'AMOLED';
    if (preset.isEmpty) return 'Default';
    return '${preset[0].toUpperCase()}${preset.substring(1)}';
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;

    return Card(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.all(TgTokens.spaceMd),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Text(
              'Dashboard',
              style: Theme.of(context).textTheme.titleMedium
                  ?.copyWith(fontWeight: FontWeight.w700),
            ),
            const SizedBox(height: 2),
            Text(
              'Your keyboard at a glance',
              style: TextStyle(fontSize: 12, color: scheme.onSurfaceVariant),
            ),
            const SizedBox(height: TgTokens.spaceMd),
            // Two-column auto-sizing stat rows avoid fixed-aspect-ratio
            // overflows on narrow phones or enlarged text scales, and the
            // AI Key Hub spans full width so there is no orphan grid cell.
            _StatRow(
              left: _StatTile(
                icon: Icons.translate,
                label: 'Language',
                value:
                    '${settings.language.label} · ${settings.language.nativeLabel}',
              ),
              right: _StatTile(
                icon: Icons.palette_outlined,
                label: 'Theme preset',
                value: _formatPreset(settings.themePreset),
              ),
            ),
            const SizedBox(height: TgTokens.spaceSm),
            _StatRow(
              left: _StatTile(
                icon: Icons.shortcut_outlined,
                label: 'Shortcut macros',
                value: '${settings.macros.length}',
              ),
              right: _StatTile(
                icon: Icons.auto_awesome,
                label: 'AI model',
                value: '${settings.model} · ${settings.tier}',
              ),
            ),
            const SizedBox(height: TgTokens.spaceSm),
            _StatRow(
              left: _StatTile(
                icon: Icons.bolt_outlined,
                label: 'AI actions used',
                value: '${settings.aiUsageCount}',
              ),
              right: _StatTile(
                icon: Icons.history_outlined,
                label: 'Last AI model',
                value: settings.lastAiModel.isEmpty
                    ? '—'
                    : settings.lastAiModel,
              ),
            ),
            const SizedBox(height: TgTokens.spaceSm),
            _KeyHubTile(configured: settings.hasAiConfig),
          ],
        ),
      ),
    );
  }
}

class _StatRow extends StatelessWidget {
  const _StatRow({required this.left, required this.right});

  final Widget left;
  final Widget right;

  @override
  Widget build(BuildContext context) {
    return IntrinsicHeight(
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: <Widget>[
          Expanded(child: left),
          const SizedBox(width: TgTokens.spaceSm),
          Expanded(child: right),
        ],
      ),
    );
  }
}

class _StatTile extends StatelessWidget {
  const _StatTile({
    required this.icon,
    required this.label,
    required this.value,
  });

  final IconData icon;
  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.all(TgTokens.spaceSm + 2),
      decoration: BoxDecoration(
        color: scheme.surfaceContainerHighest.withValues(alpha: 0.45),
        borderRadius: BorderRadius.circular(TgTokens.radiusMd),
        border: Border.all(color: scheme.outlineVariant.withValues(alpha: 0.5)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisAlignment: MainAxisAlignment.center,
        children: <Widget>[
          TgIconBadge(icon: icon, size: 32),
          const SizedBox(height: TgTokens.spaceSm),
          Text(
            value,
            style: Theme.of(context).textTheme.titleSmall
                ?.copyWith(fontWeight: FontWeight.w700),
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
          ),
          const SizedBox(height: 2),
          Text(
            label,
            style: TextStyle(fontSize: 11.5, color: scheme.onSurfaceVariant),
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
          ),
        ],
      ),
    );
  }
}

class _KeyHubTile extends StatelessWidget {
  const _KeyHubTile({required this.configured});

  final bool configured;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final color = configured ? AppPalette.success : AppPalette.warning;
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: TgTokens.spaceMd,
        vertical: TgTokens.spaceSm + 2,
      ),
      decoration: BoxDecoration(
        color: scheme.surfaceContainerHighest.withValues(alpha: 0.45),
        borderRadius: BorderRadius.circular(TgTokens.radiusMd),
        border: Border.all(color: scheme.outlineVariant.withValues(alpha: 0.5)),
      ),
      child: Row(
        children: <Widget>[
          TgIconBadge(icon: Icons.key_outlined, color: color, size: 34),
          const SizedBox(width: TgTokens.spaceMd),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Text(
                  'AI Key Hub',
                  style: Theme.of(context).textTheme.titleSmall
                      ?.copyWith(fontWeight: FontWeight.w700),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
                Text(
                  configured
                      ? 'Ready for AI Magic actions'
                      : 'Build-time key missing',
                  style: TextStyle(
                    fontSize: 11.5,
                    color: scheme.onSurfaceVariant,
                  ),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
              ],
            ),
          ),
          const SizedBox(width: TgTokens.spaceSm),
          TgStatusPill(
            label: configured ? 'Configured' : 'Not configured',
            color: color,
          ),
        ],
      ),
    );
  }
}
