import 'package:material_ui/material_ui.dart';

import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/tg_components.dart';
import '../../settings/settings_screen.dart';

/// Quick-navigation tile grid (Languages, Appearance, Clipboard, Voice typing,
/// Privacy). Each tile pairs a [TgIconBadge] with its label and routes into the
/// matching [SettingsPage] — same destinations as before, richer presentation.
///
/// The column count is responsive (2 on narrow phones, 3 on regular
/// phones, 4 on wide/tablet widths) so tiles stay comfortably tappable
/// and labels are not truncated on small screens, and each tile exposes
/// a single "Open <label> settings" button semantics label.
class QuickNavGrid extends StatelessWidget {
  const QuickNavGrid({super.key, required this.onOpen});

  final ValueChanged<SettingsPage> onOpen;

  static const List<_QuickNavEntry> _entries = <_QuickNavEntry>[
    _QuickNavEntry(
      icon: Icons.language,
      label: 'Languages',
      color: AppPalette.accent,
      page: SettingsPage.languages,
    ),
    _QuickNavEntry(
      icon: Icons.palette_outlined,
      label: 'Appearance',
      color: AppPalette.secondaryAccent,
      page: SettingsPage.appearance,
    ),
    _QuickNavEntry(
      icon: Icons.content_paste_outlined,
      label: 'Clipboard',
      color: AppPalette.success,
      page: SettingsPage.clipboard,
    ),
    _QuickNavEntry(
      icon: Icons.mic_none,
      label: 'Voice typing',
      color: AppPalette.warning,
      page: SettingsPage.voice,
    ),
    _QuickNavEntry(
      icon: Icons.privacy_tip_outlined,
      label: 'Privacy',
      color: AppPalette.danger,
      page: SettingsPage.privacy,
    ),
  ];

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(
      builder: (context, constraints) {
        final width = constraints.maxWidth;
        final crossAxisCount = width >= 600
            ? 4
            : width >= 360
            ? 3
            : 2;
        final childAspectRatio = crossAxisCount == 2
            ? 1.55
            : crossAxisCount == 4
            ? 1.3
            : 1.05;
        return GridView.count(
          crossAxisCount: crossAxisCount,
          shrinkWrap: true,
          physics: const NeverScrollableScrollPhysics(),
          mainAxisSpacing: TgTokens.spaceSm,
          crossAxisSpacing: TgTokens.spaceSm,
          childAspectRatio: childAspectRatio,
          children: <Widget>[
            for (final entry in _entries)
              _QuickNavTile(entry: entry, onTap: () => onOpen(entry.page)),
          ],
        );
      },
    );
  }
}

class _QuickNavEntry {
  const _QuickNavEntry({
    required this.icon,
    required this.label,
    required this.color,
    required this.page,
  });

  final IconData icon;
  final String label;
  final Color color;
  final SettingsPage page;
}

class _QuickNavTile extends StatelessWidget {
  const _QuickNavTile({required this.entry, required this.onTap});

  final _QuickNavEntry entry;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Semantics(
      container: true,
      button: true,
      label: 'Open ${entry.label} settings',
      onTap: onTap,
      child: ExcludeSemantics(
        child: Tooltip(
          message: 'Open ${entry.label} settings',
          child: Material(
            color: scheme.surfaceContainerHighest.withValues(alpha: 0.45),
            borderRadius: BorderRadius.circular(TgTokens.radiusMd),
            child: InkWell(
              onTap: onTap,
              borderRadius: BorderRadius.circular(TgTokens.radiusMd),
              child: Container(
                constraints: const BoxConstraints(
                  minHeight: TgTokens.minTapTarget,
                ),
                padding: const EdgeInsets.all(TgTokens.spaceSm + 2),
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(TgTokens.radiusMd),
                  border: Border.all(
                    color: scheme.outlineVariant.withValues(alpha: 0.5),
                  ),
                ),
                child: Column(
                  mainAxisAlignment: MainAxisAlignment.center,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    TgIconBadge(icon: entry.icon, color: entry.color, size: 34),
                    const SizedBox(height: TgTokens.spaceSm),
                    Text(
                      entry.label,
                      style: Theme.of(context).textTheme.labelMedium
                          ?.copyWith(fontWeight: FontWeight.w600),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
