import 'package:material_ui/material_ui.dart';

import '../../../core/ai/ai_actions.dart';
import '../../../core/ai/ai_key_hub_client.dart';
import '../../../core/ai/ai_writing_service.dart';
import '../../../core/settings/settings_model.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/tg_components.dart';

/// Model / provider identifiers: letters, digits and `/ . _ : -`, starting
/// with a letter or digit. Mirrors what the hub accepts in its routing field.
final RegExp _idPattern = RegExp(r'^[A-Za-z0-9][A-Za-z0-9._:/-]*$');

/// Returns an error for the Model field, or null when valid. Empty is valid
/// and means `auto`.
String? validateAiModel(String raw) {
  final v = raw.trim();
  if (v.isEmpty) return null;
  if (v.length > 64) return 'Use 64 characters or fewer.';
  if (!_idPattern.hasMatch(v)) {
    return 'Use letters, numbers and / . _ : - only.';
  }
  return null;
}

/// Returns an error for the optional Provider field, or null when valid.
String? validateAiProvider(String raw) {
  final v = raw.trim();
  if (v.isEmpty) return null;
  if (v.length > 40) return 'Use 40 characters or fewer.';
  if (!_idPattern.hasMatch(v)) {
    return 'Use letters, numbers and / . _ : - only.';
  }
  return null;
}

/// Validates a custom prompt chip label.
String? validatePromptLabel(String raw) {
  final v = raw.trim();
  if (v.isEmpty) return 'Enter a label.';
  if (v.length > 32) return 'Use 32 characters or fewer.';
  return null;
}

/// Validates a custom prompt chip instruction.
String? validatePromptText(String raw) {
  final v = raw.trim();
  if (v.isEmpty) return 'Enter an instruction.';
  if (v.length > 500) return 'Use 500 characters or fewer.';
  return null;
}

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

  /// Set only when the last failure is safe to retry; drives the Retry button.
  Future<void> Function()? _retry;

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

  bool get _inputsValid =>
      validateAiModel(_model.text) == null &&
      validateAiProvider(_provider.text) == null;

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
    final entry = await showDialog<CustomAiPrompt>(
      context: context,
      builder: (_) => const _CustomPromptDialog(),
    );
    if (entry == null || !mounted) return;
    final next = List<CustomAiPrompt>.from(widget.settings.customAiPrompts)
      ..removeWhere((x) => x.label.toLowerCase() == entry.label.toLowerCase())
      ..add(entry);
    await widget.onChanged(widget.settings.copyWith(customAiPrompts: next));
  }

  Future<void> _save() async {
    if (!_inputsValid) return;
    await widget.onChanged(_draft());
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      const SnackBar(content: Text('AI settings saved on this device.')),
    );
  }

  void _begin() => setState(() {
    _busy = true;
    _result = '';
    _lastOk = null;
    _retry = null;
  });

  void _settle({
    required bool ok,
    required String message,
    Future<void> Function()? retry,
  }) => setState(() {
    _lastOk = ok;
    _result = message;
    _retry = retry;
  });

  Future<void> _testWarm() async {
    _begin();
    final client = _clientFor(_draft());
    try {
      final ok = await client.warmUp();
      if (!mounted) return;
      _settle(
        ok: ok,
        message: ok ? 'Hub warm ping succeeded — endpoint reachable.' : 'Hub warm ping failed. Check the build configuration and connection.',
        retry: ok ? null : _testWarm,
      );
    } catch (_) {
      if (!mounted) return;
      _settle(
        ok: false,
        message: 'Connection test failed. Please retry.',
        retry: _testWarm,
      );
    } finally {
      client.close();
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _testWrite() async {
    _begin();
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
      _settle(ok: true, message: 'Fixed: ${result.text}');
    } on AiHubException catch (e) {
      if (!mounted) return;
      _settle(
        ok: false,
        message: e.userMessage,
        retry: e.isRetryable ? _testWrite : null,
      );
    } catch (_) {
      if (!mounted) return;
      _settle(
        ok: false,
        message: 'Something went wrong. Please retry.',
        retry: _testWrite,
      );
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
    final modelError = validateAiModel(_model.text);
    final providerError = validateAiProvider(_provider.text);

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
                // Wrap (not Row) so badge, pill and App ID reflow on narrow
                // phones instead of overflowing.
                Wrap(
                  crossAxisAlignment: WrapCrossAlignment.center,
                  spacing: 10,
                  runSpacing: 6,
                  children: <Widget>[
                    ExcludeSemantics(
                      child: TgIconBadge(
                        icon: Icons.auto_awesome,
                        color: statusColor,
                      ),
                    ),
                    TgStatusPill(
                      label: configured ? 'Configured' : 'Not configured',
                      color: statusColor,
                    ),
                    ConstrainedBox(
                      constraints: const BoxConstraints(maxWidth: 220),
                      child: Text(
                        settings.effectiveAppId,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          fontSize: 12,
                          fontWeight: FontWeight.w600,
                          color: scheme.onSurfaceVariant,
                        ),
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
                  decoration: InputDecoration(
                    labelText: 'Model',
                    hintText: 'auto, hub/speed, hub/balanced…',
                    errorText: modelError,
                  ),
                  autocorrect: false,
                  enableSuggestions: false,
                  maxLength: 64,
                  onChanged: (_) => setState(() {}),
                ),
                const SizedBox(height: 4),
                Wrap(
                  spacing: 8,
                  runSpacing: 6,
                  children: <Widget>[
                    for (final preset in _modelPresets)
                      ChoiceChip(
                        label: Text(
                          preset,
                          style: const TextStyle(fontSize: 12.5),
                        ),
                        selected: _model.text.trim() == preset,
                        onSelected: (_) => setState(() => _model.text = preset),
                      ),
                  ],
                ),
                const SizedBox(height: 10),
                TextField(
                  controller: _provider,
                  decoration: InputDecoration(
                    labelText: 'Provider (optional)',
                    hintText: 'Leave empty to let AI Key Hub route',
                    errorText: providerError,
                  ),
                  autocorrect: false,
                  enableSuggestions: false,
                  maxLength: 40,
                  onChanged: (_) => setState(() {}),
                ),
                const SizedBox(height: 10),
                Text('Tier', style: Theme.of(context).textTheme.titleSmall),
                const SizedBox(height: 6),
                FittedBox(
                  fit: BoxFit.scaleDown,
                  alignment: Alignment.centerLeft,
                  child: SegmentedButton<String>(
                    segments: const <ButtonSegment<String>>[
                      ButtonSegment(value: 'fast', label: Text('Fast')),
                      ButtonSegment(value: 'balanced', label: Text('Balanced')),
                      ButtonSegment(value: 'smart', label: Text('Smart')),
                    ],
                    selected: <String>{_tier},
                    onSelectionChanged: (values) =>
                        setState(() => _tier = values.first),
                  ),
                ),
              ],
            ),
          ),
        ),

        // Custom prompt chips manager.
        TgSectionHeader(
          'Custom AI prompt chips',
          trailing: TextButton.icon(
            style: TextButton.styleFrom(
              padding: const EdgeInsets.symmetric(horizontal: 8),
              minimumSize: const Size(48, 48),
            ),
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
                            leading: ExcludeSemantics(
                              child: Icon(
                                Icons.auto_awesome,
                                size: 18,
                                color: scheme.primary,
                              ),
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
          onPressed: _busy || !_inputsValid ? null : _save,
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
            child: Semantics(
              liveRegion: true,
              child: Container(
                padding: const EdgeInsets.all(14),
                decoration: BoxDecoration(
                  color:
                      (_lastOk == true ? AppPalette.success : AppPalette.danger)
                          .withValues(alpha: 0.12),
                  borderRadius: BorderRadius.circular(TgTokens.radiusMd),
                  border: Border.all(
                    color:
                        (_lastOk == true
                                ? AppPalette.success
                                : AppPalette.danger)
                            .withValues(alpha: 0.35),
                  ),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    Text(_result),
                    if (_retry != null)
                      Align(
                        alignment: Alignment.centerLeft,
                        child: TextButton.icon(
                          icon: const Icon(Icons.refresh, size: 18),
                          label: const Text('Retry'),
                          onPressed: _busy ? null : () => _retry!(),
                        ),
                      ),
                  ],
                ),
              ),
            ),
          ),
      ],
    );
  }
}

/// Add-chip dialog. Owns its controllers so they are disposed only after the
/// dialog has fully closed.
class _CustomPromptDialog extends StatefulWidget {
  const _CustomPromptDialog();

  @override
  State<_CustomPromptDialog> createState() => _CustomPromptDialogState();
}

class _CustomPromptDialogState extends State<_CustomPromptDialog> {
  final _label = TextEditingController();
  final _prompt = TextEditingController();

  @override
  void dispose() {
    _label.dispose();
    _prompt.dispose();
    super.dispose();
  }

  // Errors only appear once the user has typed, so the empty dialog is calm.
  String? get _labelError =>
      _label.text.isEmpty ? null : validatePromptLabel(_label.text);
  String? get _promptError =>
      _prompt.text.isEmpty ? null : validatePromptText(_prompt.text);
  bool get _canSave =>
      validatePromptLabel(_label.text) == null &&
      validatePromptText(_prompt.text) == null;

  void _save() {
    if (!_canSave) return;
    Navigator.of(context).pop(
      CustomAiPrompt(label: _label.text.trim(), prompt: _prompt.text.trim()),
    );
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: const Text('Add AI prompt chip'),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        children: <Widget>[
          TextField(
            controller: _label,
            autofocus: true,
            maxLength: 32,
            decoration: InputDecoration(
              labelText: 'Chip label (e.g. Hinglish → EN)',
              errorText: _labelError,
            ),
            onChanged: (_) => setState(() {}),
          ),
          const SizedBox(height: 10),
          TextField(
            controller: _prompt,
            maxLines: 2,
            maxLength: 500,
            decoration: InputDecoration(
              labelText: 'Instruction (sent only when tapped)',
              errorText: _promptError,
            ),
            onChanged: (_) => setState(() {}),
          ),
        ],
      ),
      actions: <Widget>[
        TextButton(
          onPressed: () => Navigator.of(context).pop(),
          child: const Text('Cancel'),
        ),
        FilledButton(
          onPressed: _canSave ? _save : null,
          child: const Text('Save'),
        ),
      ],
    );
  }
}
