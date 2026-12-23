import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';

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
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Card(
          child: Column(
            children: <Widget>[
              SwitchListTile(
                title: const Text('Word suggestions'),
                subtitle: const Text('Predictive words above the keyboard'),
                value: settings.suggestions,
                onChanged: (v) => onChanged(settings.copyWith(suggestions: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Autocorrect suggestions'),
                subtitle: const Text(
                  'Offered in the suggestion row — never applied silently',
                ),
                value: settings.autocorrect,
                onChanged: (v) => onChanged(settings.copyWith(autocorrect: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Number row'),
                value: settings.numberRow,
                onChanged: (v) => onChanged(settings.copyWith(numberRow: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Haptic feedback'),
                value: settings.haptics,
                onChanged: (v) => onChanged(settings.copyWith(haptics: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Key sound'),
                value: settings.sound,
                onChanged: (v) => onChanged(settings.copyWith(sound: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Key popup preview'),
                subtitle: const Text('Gboard-style bubble on key press'),
                value: settings.keyPreview,
                onChanged: (v) => onChanged(settings.copyWith(keyPreview: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Glide typing'),
                subtitle: const Text('Swipe across keys to type words'),
                value: settings.glideTyping,
                onChanged: (v) => onChanged(settings.copyWith(glideTyping: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Auto-capitalize'),
                subtitle: const Text('Capitalize the start of sentences'),
                value: settings.autoCap,
                onChanged: (v) => onChanged(settings.copyWith(autoCap: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Double-space period'),
                subtitle: const Text('Two quick spaces insert ". " or "। "'),
                value: settings.doubleSpacePeriod,
                onChanged: (v) =>
                    onChanged(settings.copyWith(doubleSpacePeriod: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 12, 16, 8),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    Text(
                      'Haptic strength: ${settings.hapticStrengthMs} ms',
                      style: Theme.of(context).textTheme.bodyLarge,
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
            ],
          ),
        ),
        const SizedBox(height: 16),
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: <Widget>[
            Text(
              'Shortcut macros',
              style: Theme.of(context).textTheme.titleMedium,
            ),
            TextButton.icon(
              icon: const Icon(Icons.add, size: 18),
              label: const Text('Add'),
              onPressed: () => _showAddMacroDialog(context, settings),
            ),
          ],
        ),
        const SizedBox(height: 4),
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
