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
    this.onReload,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;
  final ImeBridge imeBridge;
  final Future<void> Function()? onReload;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  final TextEditingController _sandboxController = TextEditingController();
  bool _enabled = false;
  bool _selected = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _refreshStatus();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _sandboxController.dispose();
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _refreshStatus();
    }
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
    await widget.onReload?.call();
    await _refreshStatus();
  }

  @override
  Widget build(BuildContext context) {
    final settings = widget.settings;
    final scheme = Theme.of(context).colorScheme;
    final statusColor = _selected
        ? const Color(0xFF10B981)
        : _enabled
        ? const Color(0xFFF59E0B)
        : scheme.primary;

    return Scaffold(
      appBar: AppBar(
        title: const Text(
          'TypeGenius AI',
          style: TextStyle(fontWeight: FontWeight.w700),
        ),
        actions: <Widget>[
          IconButton(
            icon: const Icon(Icons.settings),
            tooltip: 'Settings',
            onPressed: () => _openSettings(),
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 4, 16, 24),
        children: <Widget>[
          Card(
            child: Padding(
              padding: const EdgeInsets.all(14),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Row(
                    children: <Widget>[
                      Container(
                        width: 40,
                        height: 40,
                        decoration: BoxDecoration(
                          color: statusColor.withValues(alpha: 0.14),
                          borderRadius: BorderRadius.circular(12),
                        ),
                        child: Icon(
                          _selected
                              ? Icons.keyboard
                              : _enabled
                              ? Icons.keyboard_outlined
                              : Icons.keyboard_hide_outlined,
                          color: statusColor,
                          size: 22,
                        ),
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: <Widget>[
                            Text(
                              _selected
                                  ? 'TypeGenius AI is active'
                                  : _enabled
                                  ? 'Enabled — select to use'
                                  : 'Keyboard not enabled yet',
                              style: Theme.of(context).textTheme.titleMedium
                                  ?.copyWith(fontWeight: FontWeight.w600),
                            ),
                            Text(
                              _selected
                                  ? 'Ready in every app on this phone'
                                  : '2 quick steps to switch keyboards',
                              style: TextStyle(
                                fontSize: 12.5,
                                color: scheme.onSurfaceVariant,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 12),
                  Row(
                    children: <Widget>[
                      Expanded(
                        child: FilledButton(
                          onPressed: widget.imeBridge.openKeyboardSettings,
                          child: const Text('Enable keyboard'),
                        ),
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: OutlinedButton(
                          onPressed: widget.imeBridge.showKeyboardPicker,
                          child: const Text('Select keyboard'),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 10),
          Card(
            child: Padding(
              padding: const EdgeInsets.all(12),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Text(
                    'Try your keyboard',
                    style: Theme.of(context).textTheme.titleSmall
                        ?.copyWith(fontWeight: FontWeight.w600),
                  ),
                  const SizedBox(height: 8),
                  TextField(
                    controller: _sandboxController,
                    maxLines: 2,
                    minLines: 1,
                    decoration: const InputDecoration(
                      hintText: 'Tap here to test typing, Bangla/Hindi or AI…',
                      isDense: true,
                      contentPadding: EdgeInsets.symmetric(
                        horizontal: 12,
                        vertical: 12,
                      ),
                    ),
                  ),
                  const SizedBox(height: 8),
                  Wrap(
                    spacing: 6,
                    runSpacing: 4,
                    children: <Widget>[
                      for (final sample in const <String>[
                        '25*4=',
                        'today',
                        'ami bhalo achi',
                        'namaste',
                      ])
                        ActionChip(
                          visualDensity: VisualDensity.compact,
                          label: Text(
                            sample,
                            style: const TextStyle(fontSize: 11.5),
                          ),
                          onPressed: () {
                            _sandboxController.text = sample;
                            _sandboxController.selection =
                                TextSelection.collapsed(offset: sample.length);
                          },
                        ),
                    ],
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 12),
          _InfoCard(
            title: 'Dashboard',
            rows: <(String, String)>[
              (
                'Language',
                '${settings.language.label} · ${settings.language.nativeLabel}',
              ),
              ('Theme preset', settings.themePreset),
              ('Shortcut macros', '${settings.macros.length}'),
              ('AI model', '${settings.model} · ${settings.tier}'),
              ('AI actions used', '${settings.aiUsageCount}'),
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
          const SizedBox(height: 12),
          Card(
            child: Padding(
              padding: const EdgeInsets.symmetric(vertical: 8),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Padding(
                    padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
                    child: Text(
                      'Quick settings',
                      style: Theme.of(context).textTheme.titleMedium
                          ?.copyWith(fontWeight: FontWeight.w600),
                    ),
                  ),
                  SwitchListTile(
                    dense: true,
                    title: const Text('Haptic feedback'),
                    value: settings.haptics,
                    onChanged: (v) =>
                        widget.onChanged(settings.copyWith(haptics: v)),
                  ),
                  SwitchListTile(
                    dense: true,
                    title: const Text('Key sound'),
                    value: settings.sound,
                    onChanged: (v) =>
                        widget.onChanged(settings.copyWith(sound: v)),
                  ),
                  SwitchListTile(
                    dense: true,
                    title: const Text('Number row'),
                    value: settings.numberRow,
                    onChanged: (v) =>
                        widget.onChanged(settings.copyWith(numberRow: v)),
                  ),
                  const Divider(height: 8, indent: 16, endIndent: 16),
                  ListTile(
                    dense: true,
                    leading: Icon(Icons.auto_awesome, color: scheme.primary),
                    title: const Text('AI settings'),
                    subtitle: Text(
                      settings.hasAiConfig
                          ? 'Configured · ${settings.effectiveAppId}'
                          : 'AI not configured in this build',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                    ),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () => _openSettings(SettingsPage.ai),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 12),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: <Widget>[
              ActionChip(
                avatar: const Icon(Icons.language, size: 17),
                label: const Text('Languages'),
                onPressed: () => _openSettings(SettingsPage.languages),
              ),
              ActionChip(
                avatar: const Icon(Icons.palette_outlined, size: 17),
                label: const Text('Appearance'),
                onPressed: () => _openSettings(SettingsPage.appearance),
              ),
              ActionChip(
                avatar: const Icon(Icons.content_paste_outlined, size: 17),
                label: const Text('Clipboard'),
                onPressed: () => _openSettings(SettingsPage.clipboard),
              ),
              ActionChip(
                avatar: const Icon(Icons.mic_none, size: 17),
                label: const Text('Voice typing'),
                onPressed: () => _openSettings(SettingsPage.voice),
              ),
              ActionChip(
                avatar: const Icon(Icons.privacy_tip_outlined, size: 17),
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
  const _InfoCard({required this.title, required this.rows});

  final String title;
  final List<(String, String)> rows;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Text(
              title,
              style: Theme.of(context).textTheme.titleMedium
                  ?.copyWith(fontWeight: FontWeight.w600),
            ),
            const SizedBox(height: 10),
            for (final row in rows)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 4),
                child: Row(
                  children: <Widget>[
                    Expanded(
                      child: Text(
                        row.$1,
                        style: TextStyle(color: scheme.onSurfaceVariant),
                      ),
                    ),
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
          ],
        ),
      ),
    );
  }
}
