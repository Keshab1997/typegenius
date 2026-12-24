import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';
import '../../../core/widgets/tg_components.dart';

class TypingSettingsPage extends StatelessWidget {
  const TypingSettingsPage({
    super.key,
    required this.settings,
    required this.onChanged,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;

    Widget switchRow({
      required String title,
      String? subtitle,
      required bool value,
      required ValueChanged<bool> onChanged,
    }) {
      return Padding(
        padding: const EdgeInsets.fromLTRB(16, 8, 12, 8),
        child: Row(
          children: <Widget>[
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Text(
                    title,
                    style: const TextStyle(fontWeight: FontWeight.w500),
                  ),
                  if (subtitle != null) ...<Widget>[
                    const SizedBox(height: 2),
                    Text(
                      subtitle,
                      style: TextStyle(
                        fontSize: 12.5,
                        color: scheme.onSurfaceVariant,
                      ),
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(width: 10),
            Text(
              value ? 'On' : 'Off',
              style: TextStyle(
                fontSize: 12,
                fontWeight: FontWeight.w700,
                letterSpacing: 0.2,
                color: value ? scheme.primary : scheme.onSurfaceVariant,
              ),
            ),
            const SizedBox(width: 8),
            Switch(value: value, onChanged: onChanged),
          ],
        ),
      );
    }

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
      children: <Widget>[
        // Suggestions & correction.
        TgSectionHeader('Suggestions & correction'),
        TgSettingsGroup(
          children: <Widget>[
            switchRow(
              title: 'Word suggestions',
              subtitle: 'Predictive words above the keyboard',
              value: settings.suggestions,
              onChanged: (v) => onChanged(settings.copyWith(suggestions: v)),
            ),
            switchRow(
              title: 'Autocorrect suggestions',
              subtitle:
                  'Offered in the suggestion row — never applied silently',
              value: settings.autocorrect,
              onChanged: (v) => onChanged(settings.copyWith(autocorrect: v)),
            ),
            switchRow(
              title: 'Auto-capitalize',
              subtitle: 'Capitalize the start of sentences',
              value: settings.autoCap,
              onChanged: (v) => onChanged(settings.copyWith(autoCap: v)),
            ),
            switchRow(
              title: 'Double-space period',
              subtitle: 'Two quick spaces insert ". " or "। "',
              value: settings.doubleSpacePeriod,
              onChanged: (v) =>
                  onChanged(settings.copyWith(doubleSpacePeriod: v)),
            ),
          ],
        ),

        // Keys, feedback & layout.
        TgSectionHeader('Keys & feedback'),
        TgSettingsGroup(
          children: <Widget>[
            switchRow(
              title: 'Key popup preview',
              subtitle: 'Gboard-style bubble on key press',
              value: settings.keyPreview,
              onChanged: (v) => onChanged(settings.copyWith(keyPreview: v)),
            ),
            switchRow(
              title: 'Glide typing',
              subtitle: 'Swipe across keys to type words',
              value: settings.glideTyping,
              onChanged: (v) => onChanged(settings.copyWith(glideTyping: v)),
            ),
            switchRow(
              title: 'Haptic feedback',
              value: settings.haptics,
              onChanged: (v) => onChanged(settings.copyWith(haptics: v)),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 4, 16, 10),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: <Widget>[
                      Text(
                        'Haptic strength',
                        style: Theme.of(context).textTheme.bodyMedium,
                      ),
                      Text(
                        '${settings.hapticStrengthMs} ms',
                        style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                          fontWeight: FontWeight.w700,
                          color: settings.haptics
                              ? scheme.primary
                              : scheme.onSurfaceVariant,
                        ),
                      ),
                    ],
                  ),
                  Slider(
                    value: settings.hapticStrengthMs.toDouble(),
                    min: 10,
                    max: 40,
                    divisions: 6,
                    label: '${settings.hapticStrengthMs} ms',
                    onChanged: settings.haptics
                        ? (v) => onChanged(
                            settings.copyWith(hapticStrengthMs: v.round()),
                          )
                        : null,
                  ),
                ],
              ),
            ),
            switchRow(
              title: 'Key sound',
              value: settings.sound,
              onChanged: (v) => onChanged(settings.copyWith(sound: v)),
            ),
            switchRow(
              title: 'Number row',
              value: settings.numberRow,
              onChanged: (v) => onChanged(settings.copyWith(numberRow: v)),
            ),
          ],
        ),

        // Shortcut macros (existing behaviour unchanged).
        TgSectionHeader(
          'Shortcut macros',
          trailing: TextButton.icon(
            icon: const Icon(Icons.add, size: 18),
            label: const Text('Add'),
            onPressed: () => _showAddMacroDialog(context, settings),
          ),
        ),
        Card(
          child: settings.macros.isEmpty
              ? const Padding(
                  padding: EdgeInsets.all(16),
                  child: Text(
                    'No shortcuts yet. Example: "omw" → "On my way!". '
                    'Synced live with the keyboard Snippets panel.',
                  ),
                )
              : Column(
                  children: <Widget>[
                    for (final (i, m) in settings.macros.indexed)
                      Column(
                        children: <Widget>[
                          ListTile(
                            leading: const Icon(Icons.bolt, size: 20),
                            title: Text(m.trigger),
                            subtitle: Text(
                              m.expansion,
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis,
                            ),
                            trailing: IconButton(
                              icon: const Icon(Icons.delete_outline, size: 18),
                              tooltip: 'Delete shortcut',
                              onPressed: () {
                                final next = List<TextMacroEntry>.from(
                                  settings.macros,
                                )..removeAt(i);
                                onChanged(settings.copyWith(macros: next));
                              },
                            ),
                          ),
                          if (i < settings.macros.length - 1)
                            const Divider(height: 1, indent: 56),
                        ],
                      ),
                  ],
                ),
        ),
      ],
    );
  }

  Future<void> _showAddMacroDialog(
    BuildContext context,
    SettingsModel settings,
  ) async {
    final triggerCtrl = TextEditingController();
    final expansionCtrl = TextEditingController();
    final result = await showDialog<TextMacroEntry>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Add shortcut macro'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: <Widget>[
            TextField(
              controller: triggerCtrl,
              decoration: const InputDecoration(
                labelText: 'Shortcut (e.g. omw)',
              ),
              autocorrect: false,
            ),
            const SizedBox(height: 10),
            TextField(
              controller: expansionCtrl,
              decoration: const InputDecoration(
                labelText: 'Expands to (e.g. On my way!)',
              ),
              maxLines: 2,
            ),
          ],
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () {
              final t = triggerCtrl.text.trim();
              final e = expansionCtrl.text.trim();
              if (t.isNotEmpty && e.isNotEmpty) {
                Navigator.of(ctx).pop(TextMacroEntry(trigger: t, expansion: e));
              }
            },
            child: const Text('Save'),
          ),
        ],
      ),
    );
    triggerCtrl.dispose();
    expansionCtrl.dispose();
    if (result != null) {
      final next = List<TextMacroEntry>.from(settings.macros)
        ..removeWhere(
          (m) => m.trigger.toLowerCase() == result.trigger.toLowerCase(),
        )
        ..add(result);
      onChanged(settings.copyWith(macros: next));
    }
  }
}
