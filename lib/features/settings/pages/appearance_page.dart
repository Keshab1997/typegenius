import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';

class AppearanceSettingsPage extends StatelessWidget {
  const AppearanceSettingsPage({
    super.key,
    required this.settings,
    required this.onChanged,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;

  @override
  Widget build(BuildContext context) {
    const accents = <(String, Color)>[
      ('Purple', Color(0xFF8B5CF6)),
      ('Electric blue', Color(0xFF38BDF8)),
      ('Rose', Color(0xFFF43F5E)),
      ('Emerald', Color(0xFF10B981)),
      ('Amber', Color(0xFFF59E0B)),
    ];
    final previewDark = Theme.of(context).brightness == Brightness.dark;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Text('Theme', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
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
        const SizedBox(height: 12),
        Card(
          child: Column(
            children: <Widget>[
              SwitchListTile(
                title: const Text('AMOLED true black'),
                subtitle: const Text('Pure #000000 background in dark mode'),
                value: settings.amoledDark,
                onChanged: (v) => onChanged(settings.copyWith(amoledDark: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Key borders'),
                subtitle: const Text('Subtle outline around each keycap'),
                value: settings.keyBorders,
                onChanged: (v) => onChanged(settings.copyWith(keyBorders: v)),
              ),
            ],
          ),
        ),
        const SizedBox(height: 16),
        Text('Theme preset', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: <Widget>[
            for (final (id, label) in const <(String, String)>[
              ('default', 'Default'),
              ('amoled', 'AMOLED'),
              ('ocean', 'Ocean'),
              ('forest', 'Forest'),
              ('sunset', 'Sunset'),
            ])
              ChoiceChip(
                label: Text(label),
                selected: settings.themePreset == id,
                onSelected: (_) => onChanged(
                  settings.copyWith(
                    themePreset: id,
                    amoledDark: id == 'amoled',
                  ),
                ),
              ),
          ],
        ),
        const SizedBox(height: 16),
        Text('One-handed mode', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
        SegmentedButton<String>(
          segments: const <ButtonSegment<String>>[
            ButtonSegment(value: 'OFF', label: Text('Off')),
            ButtonSegment(value: 'LEFT', label: Text('Left')),
            ButtonSegment(value: 'RIGHT', label: Text('Right')),
          ],
          selected: <String>{settings.oneHandedMode},
          onSelectionChanged: (v) =>
              onChanged(settings.copyWith(oneHandedMode: v.first)),
        ),
        const SizedBox(height: 18),
        Text('Accent colour', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: <Widget>[
            for (final (name, color) in accents)
              ChoiceChip(
                avatar: Container(
                  width: 12,
                  height: 12,
                  decoration: BoxDecoration(
                    color: color,
                    shape: BoxShape.circle,
                  ),
                ),
                label: Text(name),
                selected: settings.accentColorValue == color.toARGB32(),
                onSelected: (_) => onChanged(
                  settings.copyWith(accentColorValue: color.toARGB32()),
                ),
              ),
          ],
        ),
        const SizedBox(height: 20),
        Text(
          'Keyboard height: ${settings.keyboardHeightFactor.toStringAsFixed(2)}×',
          style: Theme.of(context).textTheme.titleMedium,
        ),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          children: <Widget>[
            for (final (label, factor) in const <(String, double)>[
              ('Short', 0.88),
              ('Normal', 1.00),
              ('Tall', 1.15),
            ])
              ChoiceChip(
                label: Text(label),
                selected:
                    (settings.keyboardHeightFactor <= 0.93 &&
                        label == 'Short') ||
                    (settings.keyboardHeightFactor >= 1.08 &&
                        label == 'Tall') ||
                    (settings.keyboardHeightFactor > 0.93 &&
                        settings.keyboardHeightFactor < 1.08 &&
                        label == 'Normal'),
                onSelected: (_) =>
                    onChanged(settings.copyWith(keyboardHeightFactor: factor)),
              ),
          ],
        ),
        Slider(
          value: settings.keyboardHeightFactor,
          min: 0.85,
          max: 1.35,
          divisions: 10,
          label: '${settings.keyboardHeightFactor.toStringAsFixed(2)}×',
          onChanged: (v) =>
              onChanged(settings.copyWith(keyboardHeightFactor: v)),
        ),
        const SizedBox(height: 4),
        // Live preview matching the Gboard-inspired native IME palette.
        Container(
          decoration: BoxDecoration(
            color: previewDark
                ? (settings.amoledDark ? Colors.black : const Color(0xFF202124))
                : const Color(0xFFF0F1F5),
            borderRadius: BorderRadius.circular(14),
            border: Border.all(
              color: previewDark
                  ? const Color(0xFF303134)
                  : const Color(0xFFD9DCE3),
            ),
          ),
          padding: const EdgeInsets.all(10),
          child: Column(
            children: <Widget>[
              for (final (idx, row) in <List<String>>[
                <String>['q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p'],
                <String>['a', 's', 'd', 'f', 'g', 'h', 'j', 'k', 'l'],
              ].indexed)
                Padding(
                  padding: EdgeInsets.symmetric(horizontal: idx == 1 ? 14 : 0),
                  child: Row(
                    children: <Widget>[
                      for (final key in row)
                        Expanded(
                          child: Container(
                            margin: const EdgeInsets.symmetric(
                              horizontal: 2,
                              vertical: 3,
                            ),
                            padding: const EdgeInsets.symmetric(vertical: 10),
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                              color: previewDark
                                  ? (settings.amoledDark
                                        ? const Color(0xFF18181B)
                                        : const Color(0xFF3C4043))
                                  : Colors.white,
                              borderRadius: BorderRadius.circular(6),
                              border: settings.keyBorders
                                  ? Border.all(
                                      color: previewDark
                                          ? Colors.white.withValues(alpha: 0.22)
                                          : Colors.black.withValues(
                                              alpha: 0.14,
                                            ),
                                    )
                                  : null,
                            ),
                            child: Text(
                              key,
                              style: TextStyle(
                                color: previewDark
                                    ? Colors.white
                                    : const Color(0xFF202124),
                              ),
                            ),
                          ),
                        ),
                    ],
                  ),
                ),
              const SizedBox(height: 3),
              Row(
                children: <Widget>[
                  Expanded(
                    flex: 2,
                    child: Container(
                      margin: const EdgeInsets.symmetric(horizontal: 2),
                      padding: const EdgeInsets.symmetric(vertical: 9),
                      alignment: Alignment.center,
                      decoration: BoxDecoration(
                        color: previewDark
                            ? const Color(0xFF303134)
                            : const Color(0xFFD9DCE3),
                        borderRadius: BorderRadius.circular(6),
                      ),
                      child: Text(
                        '?123',
                        style: TextStyle(
                          fontSize: 12,
                          color: previewDark
                              ? Colors.white
                              : const Color(0xFF202124),
                        ),
                      ),
                    ),
                  ),
                  Expanded(
                    flex: 5,
                    child: Container(
                      margin: const EdgeInsets.symmetric(horizontal: 2),
                      padding: const EdgeInsets.symmetric(vertical: 9),
                      alignment: Alignment.center,
                      decoration: BoxDecoration(
                        color: previewDark
                            ? const Color(0xFF3C4043)
                            : Colors.white,
                        borderRadius: BorderRadius.circular(6),
                      ),
                      child: Text(
                        settings.language.nativeLabel,
                        style: TextStyle(
                          fontSize: 12,
                          color: previewDark
                              ? const Color(0xFFBDC1C6)
                              : const Color(0xFF5F6368),
                        ),
                      ),
                    ),
                  ),
                  Expanded(
                    flex: 2,
                    child: Container(
                      margin: const EdgeInsets.symmetric(horizontal: 2),
                      padding: const EdgeInsets.symmetric(vertical: 9),
                      alignment: Alignment.center,
                      decoration: BoxDecoration(
                        color: Color(
                          settings.accentColorValue == 0xFF8B5CF6
                              ? 0xFF7C3AED
                              : settings.accentColorValue,
                        ),
                        borderRadius: BorderRadius.circular(6),
                      ),
                      child: const Icon(
                        Icons.keyboard_return,
                        size: 16,
                        color: Colors.white,
                      ),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ],
    );
  }
}
