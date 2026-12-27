import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/keyboard_preview.dart';
import '../../../core/widgets/tg_components.dart';

class AppearanceSettingsPage extends StatelessWidget {
  const AppearanceSettingsPage({
    super.key,
    required this.settings,
    required this.onChanged,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;

  static const _accents = <(String, Color)>[
    ('Purple', Color(0xFF8B5CF6)),
    ('Electric blue', Color(0xFF38BDF8)),
    ('Rose', Color(0xFFF43F5E)),
    ('Emerald', Color(0xFF10B981)),
    ('Amber', Color(0xFFF59E0B)),
  ];

  static const _presets = <(String, String, Color)>[
    ('default', 'Default', AppPalette.accent),
    ('amoled', 'AMOLED', Colors.black),
    ('ocean', 'Ocean', AppPalette.oceanAccent),
    ('forest', 'Forest', AppPalette.forestAccent),
    ('sunset', 'Sunset', AppPalette.sunsetAccent),
  ];

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final percent = (settings.keyboardHeightFactor * 100).round();

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
      children: <Widget>[
        // -----------------------------------------------------------------
        // Live preview — reflects preset / accent / key borders / number row
        // / height factor / one-handed mode exactly like the native IME.
        // -----------------------------------------------------------------
        Card(
          child: Padding(
            padding: const EdgeInsets.all(12),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Row(
                  children: <Widget>[
                    Expanded(
                      child: Text(
                        'Live preview',
                        style: Theme.of(context).textTheme.titleSmall,
                      ),
                    ),
                    const SizedBox(width: 8),
                    TgStatusPill(
                      label: 'Updates instantly',
                      color: scheme.primary,
                      icon: Icons.visibility_outlined,
                    ),
                  ],
                ),
                const SizedBox(height: 10),
                KeyboardPreview(settings: settings),
              ],
            ),
          ),
        ),
        const SizedBox(height: 8),

        // Accent colour swatches.
        TgSectionHeader('Accent colour'),
        Wrap(
          spacing: 6,
          runSpacing: 6,
          crossAxisAlignment: WrapCrossAlignment.center,
          children: <Widget>[
            for (final (name, color) in _accents)
              _AccentSwatch(
                name: name,
                color: color,
                selected: settings.accentColorValue == color.toARGB32(),
                onTap: () => onChanged(
                  settings.copyWith(accentColorValue: color.toARGB32()),
                ),
              ),
          ],
        ),

        // Theme preset cards.
        TgSectionHeader('Theme preset'),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: <Widget>[
            for (final (id, label, dot) in _presets)
              _PresetCard(
                label: label,
                dot: dot,
                selected: settings.themePreset == id,
                onTap: () => onChanged(
                  settings.copyWith(
                    themePreset: id,
                    amoledDark: id == 'amoled',
                  ),
                ),
              ),
          ],
        ),

        // Theme mode selector.
        TgSectionHeader('Theme mode'),
        Card(
          child: RadioGroup<ThemeMode>(
            groupValue: settings.themeMode,
            onChanged: (v) {
              if (v != null) onChanged(settings.copyWith(themeMode: v));
            },
            child: Column(
              children: <Widget>[
                for (final mode in ThemeMode.values)
                  RadioListTile<ThemeMode>(
                    title: Text(switch (mode) {
                      ThemeMode.dark => 'Dark',
                      ThemeMode.light => 'Light',
                      ThemeMode.system => 'System default',
                    }),
                    value: mode,
                  ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 4),

        // AMOLED + key borders.
        TgSectionHeader('Keyboard surface'),
        TgSettingsGroup(
          children: <Widget>[
            SwitchListTile(
              title: const Text('AMOLED true black'),
              subtitle: const Text('Pure #000000 background in dark mode'),
              value: settings.amoledDark,
              onChanged: (v) => onChanged(settings.copyWith(amoledDark: v)),
            ),
            SwitchListTile(
              title: const Text('Key borders'),
              subtitle: const Text('Subtle outline around each keycap'),
              value: settings.keyBorders,
              onChanged: (v) => onChanged(settings.copyWith(keyBorders: v)),
            ),
          ],
        ),

        // One-handed mode.
        TgSectionHeader('One-handed mode'),
        FittedBox(
          fit: BoxFit.scaleDown,
          alignment: Alignment.centerLeft,
          child: SegmentedButton<String>(
            segments: const <ButtonSegment<String>>[
              ButtonSegment(value: 'OFF', label: Text('Off')),
              ButtonSegment(value: 'LEFT', label: Text('Left')),
              ButtonSegment(value: 'RIGHT', label: Text('Right')),
            ],
            selected: <String>{settings.oneHandedMode},
            onSelectionChanged: (v) =>
                onChanged(settings.copyWith(oneHandedMode: v.first)),
          ),
        ),

        // Keyboard height.
        TgSectionHeader('Keyboard height'),
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: <Widget>[
            Text('Height', style: Theme.of(context).textTheme.titleSmall),
            Text(
              '$percent%',
              style: Theme.of(context).textTheme.titleSmall?.copyWith(
                color: scheme.primary,
                fontWeight: FontWeight.w700,
              ),
            ),
          ],
        ),
        Slider(
          value: settings.keyboardHeightFactor,
          min: 0.85,
          max: 1.35,
          divisions: 10,
          label: '$percent%',
          semanticFormatterCallback: (v) => '${(v * 100).round()} percent',
          onChanged: (v) =>
              onChanged(settings.copyWith(keyboardHeightFactor: v)),
        ),
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: <Widget>[
            Text(
              '85%',
              style: TextStyle(fontSize: 11.5, color: scheme.onSurfaceVariant),
            ),
            Text(
              '135%',
              style: TextStyle(fontSize: 11.5, color: scheme.onSurfaceVariant),
            ),
          ],
        ),
      ],
    );
  }
}

/// Circular accent swatch with a selected ring and an accessibility label.
class _AccentSwatch extends StatelessWidget {
  const _AccentSwatch({
    required this.name,
    required this.color,
    required this.selected,
    required this.onTap,
  });

  final String name;
  final Color color;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: 'Accent $name',
      selected: selected,
      button: true,
      excludeSemantics: true,
      child: GestureDetector(
        onTap: onTap,
        behavior: HitTestBehavior.opaque,
        child: SizedBox(
          width: 48,
          height: 48,
          child: Center(
            child: Container(
              padding: const EdgeInsets.all(3),
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                border: Border.all(
                  color: selected ? color : Colors.transparent,
                  width: 2.5,
                ),
              ),
              child: Container(
                width: 30,
                height: 30,
                decoration: BoxDecoration(
                  color: color,
                  shape: BoxShape.circle,
                  border: Border.all(
                    color: Colors.black.withValues(alpha: 0.10),
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// Visual theme-preset card: colour dot + label + selected border.
class _PresetCard extends StatelessWidget {
  const _PresetCard({
    required this.label,
    required this.dot,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final Color dot;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Semantics(
      label: 'Theme $label',
      button: true,
      selected: selected,
      excludeSemantics: true,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(TgTokens.radiusMd),
        child: Container(
          constraints: const BoxConstraints(minHeight: 48),
          alignment: Alignment.center,
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
          decoration: BoxDecoration(
            color: selected
                ? scheme.primary.withValues(alpha: 0.10)
                : Colors.transparent,
            borderRadius: BorderRadius.circular(TgTokens.radiusMd),
            border: Border.all(
              color: selected ? scheme.primary : scheme.outlineVariant,
              width: selected ? 2 : 1,
            ),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: <Widget>[
              Container(
                width: 14,
                height: 14,
                decoration: BoxDecoration(
                  color: dot,
                  shape: BoxShape.circle,
                  border: Border.all(
                    color: Colors.black.withValues(alpha: 0.15),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              Text(
                label,
                style: TextStyle(
                  fontSize: 13.5,
                  fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                  color: selected ? scheme.primary : null,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
