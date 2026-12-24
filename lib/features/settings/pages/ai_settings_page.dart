import 'package:material_ui/material_ui.dart';

import '../../../core/ai/ai_actions.dart';
import '../../../core/ai/ai_key_hub_client.dart';
import '../../../core/ai/ai_writing_service.dart';
import '../../../core/settings/settings_model.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/tg_components.dart';

class AiSettingsPage extends StatefulWidget {
  const AiSettingsPage({
    super.key,
    required this.settings,
    required this.onChanged,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;

  @override
  State<AiSettingsPage> createState() => AiSettingsPageState();
}

class AiSettingsPageState extends State<AiSettingsPage> {
  static const _modelPresets = <String>[
    'auto',
    'hub/speed',
    'hub/balanced',
    'hub/intelligence',
  ];

  late final TextEditingController _model;
  late final TextEditingController _provider;
  late String _tier;
  bool _busy = false;
  bool? _lastOk;
  String _result = '';

  @override
  void initState() {
    super.initState();
    final s = widget.settings;
    _model = TextEditingController(text: s.model);
    _provider = TextEditingController(text: s.provider);
    _tier = s.tier;
  }

  @override
  void dispose() {
    _model.dispose();
    _provider.dispose();
    super.dispose();
  }

  SettingsModel _draft() => widget.settings.copyWith(
    model: _model.text.trim().isEmpty ? 'auto' : _model.text.trim(),
    provider: _provider.text.trim(),
    tier: _tier,
  );

  AiKeyHubClient _clientFor(SettingsModel s) => AiKeyHubClient(
    hubUrl: s.effectiveHubUrl,
    appId: s.effectiveAppId,
    appToken: s.effectiveAppToken,
    model: s.model,
    provider: s.provider,
    tier: s.tier,
  );

  Future<void> _addCustomPrompt() async {
    final labelCtrl = TextEditingController();
    final promptCtrl = TextEditingController();
    final entry = await showDialog<CustomAiPrompt>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Add AI prompt chip'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: <Widget>[
            TextField(
              controller: labelCtrl,
              decoration: const InputDecoration(
                labelText: 'Chip label (e.g. Hinglish → EN)',
              ),
            ),
            const SizedBox(height: 10),
            TextField(
              controller: promptCtrl,
              decoration: const InputDecoration(
                labelText: 'Instruction (sent only when tapped)',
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
              final l = labelCtrl.text.trim();
              final p = promptCtrl.text.trim();
              if (l.isNotEmpty && p.isNotEmpty) {
                Navigator.of(ctx).pop(CustomAiPrompt(label: l, prompt: p));
              }
            },
            child: const Text('Save'),
          ),
        ],
      ),
    );
    labelCtrl.dispose();
    promptCtrl.dispose();
    if (entry != null) {
      final next = List<CustomAiPrompt>.from(widget.settings.customAiPrompts)
        ..removeWhere((x) => x.label.toLowerCase() == entry.label.toLowerCase())
        ..add(entry);
      await widget.onChanged(widget.settings.copyWith(customAiPrompts: next));
    }
  }

  Future<void> _save() async {
    await widget.onChanged(_draft());
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      const SnackBar(content: Text('AI settings saved on this device.')),
    );
  }

  Future<void> _testWarm() async {
    setState(() {
      _busy = true;
      _result = '';
      _lastOk = null;
    });
    final client = _clientFor(_draft());
    try {
      final ok = await client.warmUp();
      if (!mounted) return;
      setState(() {
        _lastOk = ok;
        _result = ok ? 'Hub warm ping succeeded — endpoint reachable.' : 'Hub warm ping failed. Check the build configuration and connection.';
      });
    } finally {
      client.close();
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _testWrite() async {
    setState(() {
      _busy = true;
      _result = '';
      _lastOk = null;
    });
    final draft = _draft();
    final client = _clientFor(draft);
    try {
      final service = AiKeyHubWritingService(client);
      final result = await service.rewrite(
        AiAction.fixGrammar,
        'i has a pen and i goes to office',
        targetLanguage: draft.language,
      );
      await widget.onChanged(
        draft.copyWith(
          aiUsageCount: draft.aiUsageCount + 1,
          lastAiModel: result.model,
        ),
      );
      if (!mounted) return;
      setState(() {
        _lastOk = true;
        _result = 'Fixed: ${result.text}';
      });
    } on AiHubException catch (e) {
      if (!mounted) return;
      setState(() {
        _lastOk = false;
        _result = e.userMessage;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _lastOk = false;
        _result = 'Unexpected error: $e';
      });
    } finally {
      client.close();
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final settings = widget.settings;
    final scheme = Theme.of(context).colorScheme;
    final configured = settings.hasAiConfig;
    final statusColor = configured ? AppPalette.success : AppPalette.warning;

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
      children: <Widget>[
        // -------------------------------------------------------------
        // Build-time configuration status — credentials are never fields.
        // -------------------------------------------------------------
        Card(
          child: Padding(
            padding: const EdgeInsets.all(14),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Row(
                  children: <Widget>[
                    Icon(
                      configured
                          ? Icons.check_circle_outline
                          : Icons.info_outline,
                      color: statusColor,
                      size: 20,
                    ),
                    const SizedBox(width: 10),
                    TgStatusPill(
                      label: configured ? 'Configured' : 'Not configured',
                      color: statusColor,
                      icon: configured
                          ? Icons.check_circle_outline
                          : Icons.error_outline,
                    ),
                    const Spacer(),
                    Text(
                      settings.effectiveAppId,
                      style: TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w600,
                        color: scheme.onSurfaceVariant,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: 10),
                Text(
                  'AI is configured at build time — this build talks to '
                  'your AI Key Hub gateway (POST /functions/v1/ai-chat) '
                  'as the "typegenius" Connected App. Credentials are not '
                  'stored in Settings and are never typed in by hand. A '
                  'build made without the AI_HUB_APP_TOKEN define has AI '
                  'disabled.',
                  style: TextStyle(
                    fontSize: 12.5,
                    height: 1.35,
                    color: scheme.onSurfaceVariant,
                  ),
                ),
              ],
            ),
          ),
        ),

        // Usage stats — count and last model only, never message text.
        TgSectionHeader('Usage'),
        TgSettingsGroup(
          children: <Widget>[
            TgSettingsTile(
              icon: Icons.bar_chart_outlined,
              title: 'AI actions used',
              subtitle: '${settings.aiUsageCount} on this device',
            ),
            TgSettingsTile(
              icon: Icons.history,
              title: 'Last model',
              subtitle: settings.lastAiModel.isEmpty
                  ? 'No AI call yet'
                  : settings.lastAiModel,
            ),
          ],
        ),

        // Model + provider + tier.
        TgSectionHeader('Model & routing'),
        Card(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                TextField(
                  controller: _model,
                  decoration: const InputDecoration(
                    labelText: 'Model',
                    hintText:
                        'auto, hub/speed, hub/balanced, hub/intelligence…',
                  ),
                  autocorrect: false,
                  enableSuggestions: false,
                  onChanged: (_) => setState(() {}),
                ),
                const SizedBox(height: 10),
                Wrap(
                  spacing: 8,
                  runSpacing: 6,
                  children: <Widget>[
                    for (final preset in _modelPresets)
                      ChoiceChip(
                        visualDensity: VisualDensity.compact,
                        label: Text(
                          preset,
                          style: const TextStyle(fontSize: 12.5),
                        ),
                        selected: _model.text.trim() == preset,
                        onSelected: (_) => setState(() => _model.text = preset),
                      ),
                  ],
                ),
                const SizedBox(height: 14),
                TextField(
                  controller: _provider,
                  decoration: const InputDecoration(
                    labelText: 'Provider (optional)',
                    hintText: 'Leave empty to let AI Key Hub route',
                  ),
                  autocorrect: false,
                  enableSuggestions: false,
                ),
                const SizedBox(height: 14),
                Text('Tier', style: Theme.of(context).textTheme.titleSmall),
                const SizedBox(height: 6),
                SegmentedButton<String>(
                  segments: const <ButtonSegment<String>>[
                    ButtonSegment(value: 'fast', label: Text('Fast')),
                    ButtonSegment(value: 'balanced', label: Text('Balanced')),
                    ButtonSegment(value: 'smart', label: Text('Smart')),
                  ],
                  selected: <String>{_tier},
                  onSelectionChanged: (values) =>
                      setState(() => _tier = values.first),
                ),
              ],
            ),
          ),
        ),

        // Custom prompt chips manager (existing behaviour unchanged).
        TgSectionHeader(
          'Custom AI prompt chips',
          trailing: TextButton.icon(
            icon: const Icon(Icons.add, size: 18),
            label: const Text('Add'),
            onPressed: _addCustomPrompt,
          ),
        ),
        Card(
          child: settings.customAiPrompts.isEmpty
              ? const Padding(
                  padding: EdgeInsets.all(14),
                  child: Text(
                    'Add reusable chips like "Hinglish → EN" or "Short BN Reply" '
                    'to appear inside the keyboard AI panel.',
                  ),
                )
              : Column(
                  children: <Widget>[
                    for (final (i, item) in settings.customAiPrompts.indexed)
                      Column(
                        children: <Widget>[
                          ListTile(
                            leading: Icon(
                              Icons.auto_awesome,
                              size: 18,
                              color: scheme.primary,
                            ),
                            title: Text(item.label),
                            subtitle: Text(
                              item.prompt,
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis,
                            ),
                            trailing: IconButton(
                              icon: const Icon(Icons.delete_outline, size: 18),
                              tooltip: 'Delete prompt chip',
                              onPressed: () {
                                final next = List<CustomAiPrompt>.from(
                                  settings.customAiPrompts,
                                )..removeAt(i);
                                widget.onChanged(
                                  settings.copyWith(customAiPrompts: next),
                                );
                              },
                            ),
                          ),
                          if (i < settings.customAiPrompts.length - 1)
                            const Divider(height: 1, indent: 56),
                        ],
                      ),
                  ],
                ),
        ),
        const SizedBox(height: 20),
        FilledButton(
          onPressed: _busy ? null : _save,
          child: const Text('Save AI settings'),
        ),
        const SizedBox(height: 8),
        OutlinedButton(
          onPressed: _busy ? null : _testWarm,
          child: const Text('Test connection (warm ping)'),
        ),
        const SizedBox(height: 8),
        OutlinedButton(
          onPressed: _busy ? null : _testWrite,
          child: const Text('Test: Fix Grammar sample'),
        ),
        if (_busy)
          const Padding(
            padding: EdgeInsets.only(top: 16),
            child: LinearProgressIndicator(),
          ),
        if (_result.isNotEmpty)
          Padding(
            padding: const EdgeInsets.only(top: 16),
            child: Container(
              padding: const EdgeInsets.all(14),
              decoration: BoxDecoration(
                color:
                    (_lastOk == true ? AppPalette.success : AppPalette.danger)
                        .withValues(alpha: 0.12),
                borderRadius: BorderRadius.circular(TgTokens.radiusMd),
                border: Border.all(
                  color:
                      (_lastOk == true ? AppPalette.success : AppPalette.danger)
                          .withValues(alpha: 0.35),
                ),
              ),
              child: Text(_result),
            ),
          ),
      ],
    );
  }
}
