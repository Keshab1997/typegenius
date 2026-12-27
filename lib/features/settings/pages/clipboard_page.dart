import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';
import '../../../core/widgets/tg_components.dart';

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
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
      children: <Widget>[
        // Pinned clips — shown first so they stay in the viewport.
        if (settings.pinnedClips.isNotEmpty) ...<Widget>[
          TgSectionHeader(
            'Pinned',
            trailing: Text(
              '${settings.pinnedClips.length}',
              style: Theme.of(context).textTheme.labelMedium?.copyWith(
                color: scheme.primary,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
          TgSettingsGroup(
            children: <Widget>[
              for (final (i, item) in settings.pinnedClips.indexed)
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
            ],
          ),
          const SizedBox(height: 12),
        ],

        // Recent clips. One destructive action only: the danger-outlined
        // button below the list (no duplicate "Clear all" in the header).
        const TgSectionHeader('Recent'),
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
          TgSettingsGroup(
            children: <Widget>[
              for (final (i, item) in settings.clipboardHistory.indexed)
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
                      final next = List<String>.from(settings.clipboardHistory)
                        ..removeAt(i);
                      onChanged(settings.copyWith(clipboardHistory: next));
                    },
                  ),
                ),
            ],
          ),
          const SizedBox(height: 12),
          OutlinedButton.icon(
            icon: const Icon(Icons.delete_outline),
            label: const Text('Clear clipboard history'),
            style: OutlinedButton.styleFrom(
              foregroundColor: scheme.error,
              side: BorderSide(color: scheme.error),
            ),
            onPressed: () => onChanged(
              settings.copyWith(clipboardHistory: const <String>[]),
            ),
          ),
          const SizedBox(height: 12),
        ],

        // Local-only privacy note.
        Card(
          child: Padding(
            padding: const EdgeInsets.all(14),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Icon(Icons.shield_outlined, size: 20, color: scheme.primary),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(
                    'Clipboard history is stored only on this device, is '
                    'never uploaded automatically, and stays private until '
                    'you delete it.',
                    style: TextStyle(
                      fontSize: 12.5,
                      height: 1.35,
                      color: scheme.onSurfaceVariant,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 6),

        // Capture toggle.
        TgSectionHeader('Capture'),
        TgSettingsGroup(
          children: <Widget>[
            SwitchListTile(
              title: const Text('Save clipboard history on this device'),
              subtitle: const Text('Never uploaded automatically'),
              value: settings.clipboardHistoryEnabled,
              onChanged: (v) =>
                  onChanged(settings.copyWith(clipboardHistoryEnabled: v)),
            ),
          ],
        ),

        // Auto-expiry.
        TgSectionHeader('Auto-expire unpinned clips'),
        FittedBox(
          fit: BoxFit.scaleDown,
          alignment: Alignment.centerLeft,
          child: SegmentedButton<int>(
            segments: const <ButtonSegment<int>>[
              ButtonSegment(value: 0, label: Text('Never')),
              ButtonSegment(value: 1, label: Text('1 hour')),
              ButtonSegment(value: 24, label: Text('24 hours')),
            ],
            selected: <int>{settings.clipboardExpiryHours},
            onSelectionChanged: (v) =>
                onChanged(settings.copyWith(clipboardExpiryHours: v.first)),
          ),
        ),
      ],
    );
  }
}
