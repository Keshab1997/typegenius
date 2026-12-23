import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';

class ClipboardSettingsPage extends StatelessWidget {
  const ClipboardSettingsPage({
    super.key,
    required this.settings,
    required this.onChanged,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Card(
          child: SwitchListTile(
            title: const Text('Save clipboard history on this device'),
            subtitle: const Text('Never uploaded automatically'),
            value: settings.clipboardHistoryEnabled,
            onChanged: (v) =>
                onChanged(settings.copyWith(clipboardHistoryEnabled: v)),
          ),
        ),
        const SizedBox(height: 12),
        Text(
          'Auto-expire unpinned clips',
          style: Theme.of(context).textTheme.titleSmall,
        ),
        const SizedBox(height: 8),
        SegmentedButton<int>(
          segments: const <ButtonSegment<int>>[
            ButtonSegment(value: 0, label: Text('Never')),
            ButtonSegment(value: 1, label: Text('1 hour')),
            ButtonSegment(value: 24, label: Text('24 hours')),
          ],
          selected: <int>{settings.clipboardExpiryHours},
          onSelectionChanged: (v) =>
              onChanged(settings.copyWith(clipboardExpiryHours: v.first)),
        ),
        const SizedBox(height: 14),
        if (settings.pinnedClips.isNotEmpty) ...<Widget>[
          Text('Pinned clips', style: Theme.of(context).textTheme.titleSmall),
          const SizedBox(height: 6),
          Card(
            child: Column(
              children: <Widget>[
                for (final (i, item) in settings.pinnedClips.indexed)
                  Column(
                    children: <Widget>[
                      ListTile(
                        leading: Icon(
                          Icons.push_pin,
                          size: 19,
                          color: scheme.primary,
                        ),
                        title: Text(
                          item,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                        ),
                        trailing: IconButton(
                          icon: const Icon(Icons.close, size: 18),
                          tooltip: 'Unpin',
                          onPressed: () {
                            final next = List<String>.from(settings.pinnedClips)
                              ..removeAt(i);
                            onChanged(settings.copyWith(pinnedClips: next));
                          },
                        ),
                      ),
                      if (i < settings.pinnedClips.length - 1)
                        const Divider(height: 1, indent: 56),
                    ],
                  ),
              ],
            ),
          ),
          const SizedBox(height: 14),
        ],
        if (settings.clipboardHistory.isEmpty)
          Card(
            child: Padding(
              padding: const EdgeInsets.all(20),
              child: Text(
                'No clipboard history yet. Copy something, then open the '
                'clipboard panel on the keyboard.',
                style: TextStyle(color: scheme.onSurfaceVariant),
              ),
            ),
          )
        else ...<Widget>[
          Card(
            child: Column(
              children: <Widget>[
                for (final (i, item) in settings.clipboardHistory.indexed)
                  Column(
                    children: <Widget>[
                      ListTile(
                        leading: const Icon(Icons.content_paste, size: 19),
                        title: Text(
                          item,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                        ),
                        trailing: IconButton(
                          icon: const Icon(Icons.close, size: 18),
                          tooltip: 'Delete clip',
                          onPressed: () {
                            final next = List<String>.from(
                              settings.clipboardHistory,
                            )..removeAt(i);
                            onChanged(
                              settings.copyWith(clipboardHistory: next),
                            );
                          },
                        ),
                      ),
                      if (i < settings.clipboardHistory.length - 1)
                        const Divider(height: 1, indent: 56),
                    ],
                  ),
              ],
            ),
          ),
          const SizedBox(height: 12),
          FilledButton.icon(
            icon: const Icon(Icons.delete_outline),
            label: const Text('Clear clipboard history'),
            onPressed: () => onChanged(
              settings.copyWith(clipboardHistory: const <String>[]),
            ),
          ),
        ],
      ],
    );
  }
}
