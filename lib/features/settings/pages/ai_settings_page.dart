import 'dart:async';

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

/// Optional factory for the hub client used by the connection tests.
/// Production callers keep the default real client.
typedef AiHubClientFactory = AiKeyHubClient Function(SettingsModel settings);

class AiSettingsPage extends StatefulWidget {
  const AiSettingsPage({
    super.key,
    required this.settings,
    required this.onChanged,
    this.clientFactory,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;

  /// Additive per-widget injection for hosts that can pass a factory.
  final AiHubClientFactory? clientFactory;

  /// Additive injection point for hosts that build this page without passing
  /// [clientFactory] (e.g. SettingsScreen). Tests set it for one test and
  /// clear it in a tear-down; production leaves it null so behaviour is
  /// completely unchanged for existing constructor callers.
  static AiHubClientFactory? clientFactoryForTesting;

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

  /// Same sample text as the existing non-streaming Fix Grammar test.
  static const String _sampleText = 'i has a pen and i goes to office';

  /// Cap on hub text shown in the page: settings is a connection test, not a
  /// text editor, so a runaway stream cannot build an unbounded string/UI.
  static const int _maxShownChars = 600;

  late final TextEditingController _model;
  late final TextEditingController _provider;
  late String _tier;
  bool _busy = false;
  bool? _lastOk;
  String _result = '';

  /// Set only when the last failure is safe to retry; drives the Retry button.
  Future<void> Function()? _retry;

  // Owned by the streaming test only; released on completion, cancellation
  // and dispose. Cancellation never turns into a retry of a started stream.
  StreamSubscription<AiHubStreamEvent>? _streamSub;
  AiKeyHubWritingService? _streamService;
  AiKeyHubClient? _streamClient;
  SettingsModel? _streamDraft;
  bool _streaming = false;
  bool _streamSettling = false;
  String _streamText = '';
  String _streamMeta = '';
  String _streamModel = '';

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
    _releaseStreamResources();
    _model.dispose();
    _provider.dispose();
    super.dispose();
  }

  void _releaseStreamResources() {
    _streamSub?.cancel();
    _streamSub = null;
    // close() on the service closes the client it owns; the extra close is a
    // harmless idempotent guard in case service creation failed halfway.
    _streamService?.close();
    _streamClient?.close();
    _streamService = null;
    _streamClient = null;
    _streamDraft = null;
    _streamSettling = false;
  }

  bool get _inputsValid =>
      validateAiModel(_model.text) == null &&
      validateAiProvider(_provider.text) == null;

  SettingsModel _draft() => widget.settings.copyWith(
    model: _model.text.trim().isEmpty ? 'auto' : _model.text.trim(),
    provider: _provider.text.trim(),
    tier: _tier,
  );

  AiKeyHubClient _clientFor(SettingsModel s) {
    final factory =
        widget.clientFactory ?? AiSettingsPage.clientFactoryForTesting;
    if (factory != null) return factory(s);
    return AiKeyHubClient(
      hubUrl: s.effectiveHubUrl,
      appId: s.effectiveAppId,
      appToken: s.effectiveAppToken,
      model: s.model,
      provider: s.provider,
      tier: s.tier,
    );
  }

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
    if (_busy) return;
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
    if (_busy) return;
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

  // ---------------------------------------------------------------------------
  // Streaming connection test — additive, opt-in, and independent of the
  // existing warm ping and non-streaming Fix Grammar sample.
  // ---------------------------------------------------------------------------

  Future<void> _testStream() async {
    if (_busy) return; // duplicate taps never start a second request
    _begin();
    setState(() {
      _streaming = true;
      _streamText = '';
      _streamMeta = '';
      _streamModel = '';
    });
    final draft = _draft();
    _streamDraft = draft;
    AiKeyHubClient client;
    try {
      client = _clientFor(draft);
    } catch (_) {
      _finishStream('Streaming test failed. Please retry.', ok: false);
      return;
    }
    _streamClient = client;
    final service = AiKeyHubWritingService(client);
    _streamService = service;
    try {
      _streamSub = service
          .rewriteStream(
            AiAction.fixGrammar,
            _sampleText,
            targetLanguage: draft.language,
          )
          .listen(
            _onStreamEvent,
            onError: (Object error) =>
                _finishStream(_streamErrorMessage(error), ok: false),
            onDone: _onStreamDone,
            cancelOnError: true,
          );
    } catch (error) {
      _finishStream(_streamErrorMessage(error), ok: false);
    }
  }

  void _onStreamEvent(AiHubStreamEvent event) {
    if (!mounted || !_streaming) return;
    switch (event.type) {
      case AiHubStreamEventType.meta:
        _streamModel = _safeOutput(event.model, limit: 64);
        final parts = <String>[
          if (_streamModel.isNotEmpty) _streamModel,
          if (event.provider.isNotEmpty) _safeOutput(event.provider, limit: 40),
        ];
        _streamMeta = parts.isEmpty ? '' : parts.join(' · ');
        _settle(
          ok: true,
          message: _streamMeta.isEmpty
              ? 'Streaming started…'
              : 'Streaming via $_streamMeta',
        );
      case AiHubStreamEventType.delta:
        _streamText = _safeOutput('$_streamText${event.text}');
        _settle(ok: true, message: 'Streaming: $_streamText');
      case AiHubStreamEventType.done:
        if (event.model.isNotEmpty) {
          _streamModel = _safeOutput(event.model, limit: 64);
        }
        if (event.text.isNotEmpty) {
          _streamText = _safeOutput('$_streamText${event.text}');
        }
        // The hub's `done` event is the logical end of the reply. Settle here
        // rather than waiting for the HTTP stream to close (a hub may keep
        // the connection open after finishing), so completion, usage stats
        // and resource cleanup never depend on transport teardown timing.
        _onStreamDone();
      case AiHubStreamEventType.error:
        // The client raises hub error frames as AiHubException instead; this
        // enum member is never emitted, but keep the switch exhaustive.
        break;
    }
  }

  Future<void> _onStreamDone() async {
    // The hub's `done` event and the HTTP stream's onDone can both arrive;
    // settle exactly once so usage stats and cleanup are not duplicated.
    if (!_streaming || _streamSettling) return;
    _streamSettling = true;
    final draft = _streamDraft ?? _draft();
    final text = _safeOutput(_streamText);
    try {
      await widget.onChanged(
        draft.copyWith(
          aiUsageCount: draft.aiUsageCount + 1,
          lastAiModel: _streamModel,
        ),
      );
    } catch (_) {
      // A settings persistence failure must never leak raw details.
    }
    // Cancellation (or dispose) may have happened while settings were saved.
    if (!_streaming || !_streamSettling || !mounted) return;
    final via = _streamMeta.isEmpty ? '' : ' via $_streamMeta';
    _finishStream(
      text.isEmpty
          ? 'Streaming complete$via, but no text was returned.'
          : 'Streaming complete$via: $text',
      ok: true,
    );
  }

  /// Cancelling invalidates the subscription and closes the service/client;
  /// no replay or retry is attempted for a stream that already started.
  void _cancelStream() {
    if (!_streaming) return;
    _finishStream('Streaming test cancelled.', ok: false);
  }

  void _finishStream(String message, {required bool ok}) {
    _releaseStreamResources();
    if (!mounted) return;
    setState(() {
      _busy = false;
      _streaming = false;
      _lastOk = ok;
      _result = message;
      // Streaming failures that happen after the response started must never
      // advertise a retry that cannot be replayed safely.
      _retry = null;
    });
  }

  /// Only fixed strings leave this page for stream failures: neither the hub
  /// error text nor the app token, app id or the user's sample can leak.
  String _streamErrorMessage(Object error) {
    if (error is! AiHubException) return 'Streaming test failed. Please retry.';
    return switch (error.code) {
      'AUTH_MISSING' ||
      'AUTH_FAILED' ||
      'invalid_api_key' ||
      'missing_api_key' =>
        'AI Hub rejected this build\'s credentials. Rebuild with a valid AI_HUB_APP_TOKEN.',
      'APP_DISABLED' || 'app_disabled' =>
        'This Connected App is paused in AI Key Hub.',
      'APP_QUOTA_EXCEEDED' || 'app_quota_exceeded' =>
        'Daily AI quota reached. Try again tomorrow.',
      'TIMEOUT' => 'AI Hub did not respond in time. Check your connection.',
      'NETWORK_ERROR' => 'No connection to AI Hub. Typing still works offline.',
      'EMPTY_RESPONSE' => 'AI Hub returned an empty reply. Please retry.',
      'MALFORMED_RESPONSE' => 'AI Hub returned an unreadable reply. Please retry.',
      'CLIENT_CLOSED' => 'The AI connection was already closed. Please retry.',
      'ALL_KEYS_EXHAUSTED' || 'all_providers_failed' =>
        'No AI provider is available right now. Please retry.',
      _ => 'Streaming test failed. Please retry.',
    };
  }

  /// Bounded, credential-free hub output for the progress/final text.
  String _safeOutput(String raw, {int limit = _maxShownChars}) {
    final cleaned = StringBuffer();
    for (final rune in raw.runes) {
      if (rune == 0x0A || rune == 0x0D || (rune >= 0x20 && rune != 0x7F)) {
        cleaned.writeCharCode(rune);
      }
    }
    var out = cleaned.toString();
    final draft = _streamDraft;
    if (draft != null) {
      for (final secret in <String>[
        draft.effectiveAppToken,
        draft.effectiveAppId,
        draft.effectiveHubUrl,
      ]) {
        if (secret.isNotEmpty && out.contains(secret)) {
          out = out.replaceAll(secret, '[redacted]');
        }
      }
    }
    return out.length > limit ? out.substring(0, limit) : out;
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
        const SizedBox(height: 8),
        OutlinedButton(
          key: const Key('ai_streaming_test_button'),
          onPressed: _busy ? null : _testStream,
          child: const Text('Test: Fix Grammar (streaming)'),
        ),
        if (_streaming)
          Padding(
            padding: const EdgeInsets.only(top: 8),
            child: OutlinedButton.icon(
              key: const Key('ai_streaming_cancel_button'),
              icon: const Icon(Icons.close, size: 18),
              label: const Text('Cancel streaming test'),
              onPressed: _cancelStream,
            ),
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
