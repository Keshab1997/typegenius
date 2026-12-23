import 'package:material_ui/material_ui.dart';

import '../../core/settings/settings_model.dart';
import '../../platform/ime_bridge.dart';
import '../settings/settings_screen.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({
    super.key,
    required this.settings,
    required this.onChanged,
    required this.imeBridge,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;
  final ImeBridge imeBridge;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  bool _enabled = false;
  bool _selected = false;

  @override
  void initState() {
    super.initState();
    _refreshStatus();
  }

  Future<void> _refreshStatus() async {
    final enabled = await widget.imeBridge.isKeyboardEnabled();
    final selected = await widget.imeBridge.isKeyboardSelected();
    if (!mounted) return;
    setState(() {
      _enabled = enabled;
      _selected = selected;
    });
  }

  Future<void> _openSettings([SettingsPage? page]) async {
    await Navigator.of(context).push<void>(
      MaterialPageRoute<void>(
        builder: (_) => SettingsScreen(
          settings: widget.settings,
          onChanged: widget.onChanged,
          imeBridge: widget.imeBridge,
          initialPage: page ?? SettingsPage.root,
        ),
      ),
    );
    await _refreshStatus();
  }

  @override
  Widget build(BuildContext context) {
    final settings = widget.settings;
    return Scaffold(
      appBar: AppBar(
        title: const Text('TypeGenius AI'),
        actions: <Widget>[
          IconButton(
            icon: const Icon(Icons.settings),
            tooltip: 'Settings',
            onPressed: () => _openSettings(),
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: <Widget>[
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Row(
                    children: <Widget>[
                      Icon(
                        _selected
                            ? Icons.keyboard
                            : _enabled
                            ? Icons.keyboard_outlined
                            : Icons.keyboard_hide_outlined,
                        color: Theme.of(context).colorScheme.primary,
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Text(
                          _selected
                              ? 'TypeGenius AI is your active keyboard'
                              : _enabled
                              ? 'TypeGenius AI is enabled — select it to use it'
                              : 'Keyboard not enabled yet',
                          style: Theme.of(context).textTheme.titleMedium,
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 12),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: <Widget>[
                      FilledButton(
                        onPressed: widget.imeBridge.openKeyboardSettings,
                        child: const Text('Enable keyboard'),
                      ),
                      OutlinedButton(
                        onPressed: widget.imeBridge.showKeyboardPicker,
                        child: const Text('Select keyboard'),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 16),
          _InfoCard(
            title: 'Dashboard',
            rows: <(String, String)>[
              (
                'Language',
                '${settings.language.label} · ${settings.language.nativeLabel}',
              ),
              ('AI model', settings.model),
              ('AI tier', settings.tier),
              ('AI actions used (this device)', '${settings.aiUsageCount}'),
              (
                'Last AI model',
                settings.lastAiModel.isEmpty ? '—' : settings.lastAiModel,
              ),
              (
                'AI Key Hub',
                settings.hasAiConfig ? 'Configured' : 'Not configured',
              ),
            ],
          ),
          const SizedBox(height: 16),
          _InfoCard(
            title: 'Quick settings',
            rows: const <(String, String)>[],
            children: <Widget>[
              SwitchListTile(
                title: const Text('Haptic feedback'),
                value: settings.haptics,
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(haptics: v)),
              ),
              SwitchListTile(
                title: const Text('Key sound'),
                value: settings.sound,
                onChanged: (v) => widget.onChanged(settings.copyWith(sound: v)),
              ),
              SwitchListTile(
                title: const Text('Number row'),
                value: settings.numberRow,
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(numberRow: v)),
              ),
              ListTile(
                leading: const Icon(Icons.auto_awesome),
                title: const Text('AI settings'),
                subtitle: Text(
                  settings.hasAiConfig
                      ? settings.effectiveHubUrl
                      : 'AI not configured in this build',
                ),
                trailing: const Icon(Icons.chevron_right),
                onTap: () => _openSettings(SettingsPage.ai),
              ),
            ],
          ),
          const SizedBox(height: 16),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: <Widget>[
              ActionChip(
                avatar: const Icon(Icons.language, size: 18),
                label: const Text('Languages'),
                onPressed: () => _openSettings(SettingsPage.languages),
              ),
              ActionChip(
                avatar: const Icon(Icons.palette_outlined, size: 18),
                label: const Text('Appearance'),
                onPressed: () => _openSettings(SettingsPage.appearance),
              ),
              ActionChip(
                avatar: const Icon(Icons.content_paste_outlined, size: 18),
                label: const Text('Clipboard'),
                onPressed: () => _openSettings(SettingsPage.clipboard),
              ),
              ActionChip(
                avatar: const Icon(Icons.mic_none, size: 18),
                label: const Text('Voice typing'),
                onPressed: () => _openSettings(SettingsPage.voice),
              ),
              ActionChip(
                avatar: const Icon(Icons.privacy_tip_outlined, size: 18),
                label: const Text('Privacy'),
                onPressed: () => _openSettings(SettingsPage.privacy),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _InfoCard extends StatelessWidget {
  const _InfoCard({required this.title, required this.rows, this.children});

  final String title;
  final List<(String, String)> rows;
  final List<Widget>? children;

  @override
  Widget build(BuildContext context) {
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Text(title, style: Theme.of(context).textTheme.titleMedium),
            const SizedBox(height: 8),
            for (final row in rows)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 4),
                child: Row(
                  children: <Widget>[
                    Expanded(child: Text(row.$1)),
                    Flexible(
                      child: Text(
                        row.$2,
                        textAlign: TextAlign.end,
                        style: const TextStyle(fontWeight: FontWeight.w600),
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                  ],
                ),
              ),
            ...?children,
          ],
        ),
      ),
    );
  }
}
