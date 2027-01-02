import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/settings/settings_model.dart';
import '../../core/widgets/tg_components.dart';
import '../../platform/ime_bridge.dart';
import 'pages/ai_settings_page.dart';
import 'pages/appearance_page.dart';
import 'pages/clipboard_page.dart';
import 'pages/languages_page.dart';
import 'pages/privacy_about_pages.dart';
import 'pages/typing_page.dart';
import 'pages/voice_page.dart';
import 'backup_restore.dart';
import 'widgets/settings_search_field.dart';

enum SettingsPage {
  root,
  languages,
  appearance,
  ai,
  typing,
  clipboard,
  voice,
  privacy,
  about,
}

class SettingsScreen extends StatefulWidget {
  const SettingsScreen({
    super.key,
    required this.settings,
    required this.onChanged,
    required this.imeBridge,
    this.initialPage = SettingsPage.root,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;
  final ImeBridge imeBridge;
  final SettingsPage initialPage;

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

/// One tappable row on the settings root list.
typedef _RootEntry = ({
  IconData icon,
  String title,
  String subtitle,
  String keywords,
  VoidCallback onTap,
  bool danger,
});

class _SettingsScreenState extends State<SettingsScreen> {
  late SettingsPage _page;
  String _query = '';

  @override
  void initState() {
    super.initState();
    _page = widget.initialPage;
  }

  void _go(SettingsPage page) => setState(() => _page = page);

  @override
  Widget build(BuildContext context) {
    final settings = widget.settings;
    final titles = <SettingsPage, String>{
      SettingsPage.root: 'Settings',
      SettingsPage.languages: 'Languages',
      SettingsPage.appearance: 'Appearance',
      SettingsPage.ai: 'AI settings · AI Key Hub',
      SettingsPage.typing: 'Typing preferences',
      SettingsPage.clipboard: 'Clipboard',
      SettingsPage.voice: 'Voice typing',
      SettingsPage.privacy: 'Privacy & security',
      SettingsPage.about: 'About',
    };
    return Scaffold(
      appBar: AppBar(
        title: Text(titles[_page] ?? 'Settings'),
        leading: _page != SettingsPage.root
            ? IconButton(
                icon: const Icon(Icons.arrow_back),
                onPressed: () => _go(SettingsPage.root),
              )
            : null,
      ),
      body: switch (_page) {
        SettingsPage.root => _rootList(settings),
        SettingsPage.languages => LanguagesSettingsPage(
          settings: settings,
          onChanged: widget.onChanged,
        ),
        SettingsPage.appearance => AppearanceSettingsPage(
          settings: settings,
          onChanged: widget.onChanged,
        ),
        SettingsPage.ai => AiSettingsPage(
          settings: settings,
          onChanged: widget.onChanged,
        ),
        SettingsPage.typing => TypingSettingsPage(
          settings: settings,
          onChanged: widget.onChanged,
        ),
        SettingsPage.clipboard => ClipboardSettingsPage(
          settings: settings,
          onChanged: widget.onChanged,
        ),
        SettingsPage.voice => VoiceSettingsPage(
          settings: settings,
          onRequestMic: widget.imeBridge.requestMicrophonePermission,
          onChanged: widget.onChanged,
        ),
        SettingsPage.privacy => const PrivacySettingsPage(),
        SettingsPage.about => const AboutSettingsPage(),
      },
    );
  }

  Widget _rootList(SettingsModel settings) {
    final scheme = Theme.of(context).colorScheme;
    final query = _query;
    List<_RootEntry> filter(List<_RootEntry> entries) => entries
        .where(
          (e) => settingsEntryMatches(query, <String>[
            e.title,
            e.subtitle,
            e.keywords,
          ]),
        )
        .toList();

    final sections = <(String, List<_RootEntry>)>[
      (
        'Keyboard',
        filter(<_RootEntry>[
          (
            icon: Icons.language,
            title: 'Languages',
            subtitle:
                '${settings.language.label} · ${settings.language.nativeLabel}',
            keywords:
                'language locale bengali hindi english bn hi input script',
            onTap: () => _go(SettingsPage.languages),
            danger: false,
          ),
          (
            icon: Icons.palette_outlined,
            title: 'Appearance',
            subtitle: 'Theme, accent, keyboard height',
            keywords: 'theme dark light color colour accent amoled height size preset',
            onTap: () => _go(SettingsPage.appearance),
            danger: false,
          ),
          (
            icon: Icons.keyboard_outlined,
            title: 'Typing',
            subtitle: 'Suggestions, autocorrect, keys',
            keywords: 'suggestions autocorrect keys haptic vibration number row glide auto capital space period',
            onTap: () => _go(SettingsPage.typing),
            danger: false,
          ),
          (
            icon: Icons.mic_none,
            title: 'Voice typing',
            subtitle: 'Bengali · English · Hindi',
            keywords: 'voice mic microphone speech dictation',
            onTap: () => _go(SettingsPage.voice),
            danger: false,
          ),
        ]),
      ),
      (
        'Intelligence',
        filter(<_RootEntry>[
          (
            icon: Icons.auto_awesome,
            title: 'AI settings',
            subtitle: settings.hasAiConfig
                ? 'Configured · ${settings.effectiveAppId}'
                : 'Build-time config · model & tier',
            keywords: 'ai hub key model tier provider api assistant rewrite',
            onTap: () => _go(SettingsPage.ai),
            danger: false,
          ),
          (
            icon: Icons.content_paste_outlined,
            title: 'Clipboard',
            subtitle: 'History stored only on this device',
            keywords: 'clip copy paste history pin pinned expiry expire',
            onTap: () => _go(SettingsPage.clipboard),
            danger: false,
          ),
        ]),
      ),
      (
        'Privacy & app',
        filter(<_RootEntry>[
          (
            icon: Icons.privacy_tip_outlined,
            title: 'Privacy & security',
            subtitle: 'What never leaves your phone',
            keywords: 'privacy security offline data local never leaves',
            onTap: () => _go(SettingsPage.privacy),
            danger: false,
          ),
          (
            icon: Icons.import_export_outlined,
            title: 'Backup & restore',
            subtitle: 'Export or import settings as JSON',
            keywords: 'backup restore export import json save copy file',
            onTap: () => _showBackupDialog(settings),
            danger: false,
          ),
          (
            icon: Icons.cleaning_services_outlined,
            title: 'Reset learned words',
            subtitle: 'Wipe on-device typing habits',
            keywords: 'reset clear learned words habits wipe forget',
            onTap: () async {
              await widget.onChanged(
                settings.copyWith(
                  resetHabitsAtMs: DateTime.now().millisecondsSinceEpoch,
                ),
              );
              if (!mounted) return;
              ScaffoldMessenger.of(context).showSnackBar(
                const SnackBar(
                  content: Text(
                    'Learned words scheduled to clear on next keyboard open.',
                  ),
                ),
              );
            },
            danger: true,
          ),
          (
            icon: Icons.info_outline,
            title: 'About',
            subtitle: 'TypeGenius AI',
            keywords: 'about version info license app',
            onTap: () => _go(SettingsPage.about),
            danger: false,
          ),
        ]),
      ),
    ];

    final totalVisible = sections.fold<int>(
      0,
      (sum, section) => sum + section.$2.length,
    );

    return ListView(
      padding: const EdgeInsets.only(bottom: 0),
      children: <Widget>[
        SettingsSearchField(
          query: _query,
          onChanged: (value) => setState(() => _query = value),
        ),
        if (query.isNotEmpty && totalVisible == 0)
          Padding(
            padding: const EdgeInsets.fromLTRB(24, 48, 24, 24),
            child: Column(
              children: <Widget>[
                Icon(Icons.search_off, size: 42, color: scheme.outline),
                const SizedBox(height: 14),
                Text(
                  'No settings match “$_query”',
                  textAlign: TextAlign.center,
                  style: Theme.of(context).textTheme.titleMedium,
                ),
                const SizedBox(height: 6),
                Text(
                  'Try words like theme, voice, clip or privacy.',
                  textAlign: TextAlign.center,
                  style: TextStyle(
                    fontSize: 13,
                    color: scheme.onSurfaceVariant,
                  ),
                ),
              ],
            ),
          ),
        for (final (label, entries) in sections)
          if (entries.isNotEmpty) ...<Widget>[
            TgSectionHeader(
              label,
              padding: const EdgeInsets.fromLTRB(20, 10, 20, 4),
            ),
            TgSettingsGroup(
              margin: const EdgeInsets.symmetric(horizontal: 16),
              children: <Widget>[
                for (final entry in entries)
                  TgSettingsTile(
                    icon: entry.icon,
                    title: entry.title,
                    subtitle: entry.subtitle,
                    danger: entry.danger,
                    onTap: entry.onTap,
                  ),
              ],
            ),
          ],
      ],
    );
  }

  Future<void> _showBackupDialog(SettingsModel settings) {
    return showDialog<void>(
      context: context,
      builder: (_) =>
          _BackupRestoreDialog(settings: settings, onRestore: widget.onChanged),
    );
  }
}

/// Backup & restore dialog. Owns its [TextEditingController] so the
/// controller is disposed only after the dialog is fully gone.
class _BackupRestoreDialog extends StatefulWidget {
  const _BackupRestoreDialog({required this.settings, required this.onRestore});

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onRestore;

  @override
  State<_BackupRestoreDialog> createState() => _BackupRestoreDialogState();
}

class _BackupRestoreDialogState extends State<_BackupRestoreDialog> {
  late final TextEditingController _controller = TextEditingController(
    text: encodeSettingsBackup(widget.settings),
  );

  /// True while a copy or confirmed restore is in flight. Blocks duplicates.
  bool _busy = false;

  /// Decoded backup waiting for explicit confirmation. Null = editing.
  SettingsModel? _pending;
  SettingsChangeSummary? _pendingSummary;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _snack(ScaffoldMessengerState messenger, String message) {
    messenger.showSnackBar(SnackBar(content: Text(message)));
  }

  void _onEdited(String _) {
    // Editing after a preview makes it stale, so drop it.
    if (_pending != null) {
      setState(() {
        _pending = null;
        _pendingSummary = null;
      });
    }
  }

  Future<void> _copy() async {
    if (_busy) return;
    setState(() => _busy = true);
    final messenger = ScaffoldMessenger.of(context);
    final navigator = Navigator.of(context);
    try {
      await Clipboard.setData(ClipboardData(text: _controller.text));
      if (!mounted) return;
      navigator.pop();
      _snack(messenger, 'Backup JSON copied to clipboard.');
    } catch (_) {
      // Keep the dialog open so the user can retry. Never show raw details.
      if (mounted) {
        _snack(messenger, 'Could not copy the backup. Please try again.');
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// Step 1: validate and decode, then show a value-free change summary.
  /// Nothing is saved here.
  void _review() {
    if (_busy) return;
    final messenger = ScaffoldMessenger.of(context);
    try {
      final restored = decodeSettingsBackup(
        _controller.text,
        // Keep the current build token; never take one from the file.
        currentAppToken: widget.settings.appToken,
      );
      setState(() {
        _pending = restored;
        _pendingSummary = summarizeSettingsChanges(widget.settings, restored);
      });
    } on SettingsBackupException catch (e) {
      // Validation messages name the field only, never the value.
      _snack(messenger, e.message);
    } catch (_) {
      _snack(messenger, 'Could not read this backup. Please try again.');
    }
  }

  /// Leaves the preview unchanged. Settings are not touched.
  void _cancel() {
    if (_busy) return;
    setState(() {
      _pending = null;
      _pendingSummary = null;
    });
  }

  /// Step 2: apply the previewed settings after explicit confirmation.
  Future<void> _confirm() async {
    final restored = _pending;
    if (_busy || restored == null) return;
    setState(() => _busy = true);
    final messenger = ScaffoldMessenger.of(context);
    final navigator = Navigator.of(context);
    try {
      await widget.onRestore(restored);
      if (!mounted) return;
      navigator.pop();
      _snack(messenger, 'Settings restored from JSON.');
    } catch (_) {
      // Stay open with the preview kept, so Confirm can be retried. The raw
      // backup, token and stack trace are deliberately not shown.
      if (mounted) {
        _snack(messenger, 'Could not restore settings. Please try again.');
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Widget _buildEditor() {
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: <Widget>[
        const Text(
          'Copy to back up or paste JSON to restore. AI tokens are excluded for safety.',
          style: TextStyle(fontSize: 12.5),
        ),
        const SizedBox(height: 10),
        TextField(
          controller: _controller,
          maxLines: 8,
          enabled: !_busy,
          onChanged: _onEdited,
          style: const TextStyle(fontFamily: 'monospace', fontSize: 11.5),
          decoration: const InputDecoration(border: OutlineInputBorder()),
        ),
      ],
    );
  }

  Widget _buildPreview(SettingsChangeSummary summary) {
    final String headline = summary.hasChanges
        ? 'Restoring will change ${summary.changedCount} setting(s):'
        : 'No settings would change.';
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: <Widget>[
        Text(headline, style: const TextStyle(fontSize: 13)),
        const SizedBox(height: 8),
        for (final field in summary.changedFields)
          Text('• $field', style: const TextStyle(fontSize: 12.5)),
        const SizedBox(height: 8),
        Text(
          '${summary.unchangedCount} setting(s) stay the same. '
          'The AI token on this device is kept.',
          style: const TextStyle(fontSize: 12),
        ),
      ],
    );
  }

  @override
  Widget build(BuildContext context) {
    final summary = _pendingSummary;
    final previewing = _pending != null && summary != null;
    return AlertDialog(
      title: const Text('Backup & restore settings'),
      content: SizedBox(
        width: double.maxFinite,
        child: previewing ? _buildPreview(summary) : _buildEditor(),
      ),
      actions: previewing
          ? <Widget>[
              TextButton(
                onPressed: _busy ? null : _cancel,
                child: const Text('Cancel'),
              ),
              FilledButton(
                onPressed: _busy ? null : _confirm,
                child: const Text('Confirm restore'),
              ),
            ]
          : <Widget>[
              TextButton(
                onPressed: _busy ? null : _copy,
                child: const Text('Copy'),
              ),
              FilledButton(
                onPressed: _busy ? null : _review,
                child: const Text('Restore'),
              ),
            ],
    );
  }
}
