import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/settings/settings_model.dart';
import '../../platform/ime_bridge.dart';
import 'pages/ai_settings_page.dart';
import 'pages/appearance_page.dart';
import 'pages/clipboard_page.dart';
import 'pages/languages_page.dart';
import 'pages/privacy_about_pages.dart';
import 'pages/typing_page.dart';
import 'pages/voice_page.dart';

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

class _SettingsScreenState extends State<SettingsScreen> {
  late SettingsPage _page;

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
        ),
        SettingsPage.privacy => const PrivacySettingsPage(),
        SettingsPage.about => const AboutSettingsPage(),
      },
    );
  }

  Widget _rootList(SettingsModel settings) {
    final scheme = Theme.of(context).colorScheme;
    Widget sectionLabel(String label) => Padding(
      padding: const EdgeInsets.fromLTRB(16, 18, 16, 8),
      child: Text(
        label,
        style: TextStyle(
          fontSize: 11.5,
          fontWeight: FontWeight.w700,
          letterSpacing: 0.8,
          color: scheme.primary,
        ),
      ),
    );

    Widget tile(
      IconData icon,
      String title,
      String subtitle,
      SettingsPage page,
    ) {
      return ListTile(
        leading: Container(
          width: 36,
          height: 36,
          decoration: BoxDecoration(
            color: scheme.primary.withValues(alpha: 0.12),
            borderRadius: BorderRadius.circular(10),
          ),
          child: Icon(icon, size: 19, color: scheme.primary),
        ),
        title: Text(title, style: const TextStyle(fontWeight: FontWeight.w500)),
        subtitle: Text(subtitle, maxLines: 1, overflow: TextOverflow.ellipsis),
        trailing: const Icon(Icons.chevron_right),
        onTap: () => _go(page),
      );
    }

    return ListView(
      padding: const EdgeInsets.only(bottom: 24),
      children: <Widget>[
        sectionLabel('KEYBOARD'),
        Card(
          margin: const EdgeInsets.symmetric(horizontal: 16),
          child: Column(
            children: <Widget>[
              tile(
                Icons.language,
                'Languages',
                '${settings.language.label} · ${settings.language.nativeLabel}',
                SettingsPage.languages,
              ),
              const Divider(height: 1, indent: 68),
              tile(
                Icons.palette_outlined,
                'Appearance',
                'Theme, accent, keyboard height',
                SettingsPage.appearance,
              ),
              const Divider(height: 1, indent: 68),
              tile(
                Icons.keyboard_outlined,
                'Typing',
                'Suggestions, autocorrect, keys',
                SettingsPage.typing,
              ),
              const Divider(height: 1, indent: 68),
              tile(
                Icons.mic_none,
                'Voice typing',
                'Bengali · English · Hindi',
                SettingsPage.voice,
              ),
            ],
          ),
        ),
        sectionLabel('INTELLIGENCE'),
        Card(
          margin: const EdgeInsets.symmetric(horizontal: 16),
          child: Column(
            children: <Widget>[
              tile(
                Icons.auto_awesome,
                'AI settings',
                settings.hasAiConfig
                    ? 'Configured · ${settings.effectiveAppId}'
                    : 'Build-time config · model & tier',
                SettingsPage.ai,
              ),
              const Divider(height: 1, indent: 68),
              tile(
                Icons.content_paste_outlined,
                'Clipboard',
                'History stored only on this device',
                SettingsPage.clipboard,
              ),
            ],
          ),
        ),
        sectionLabel('PRIVACY & APP'),
        Card(
          margin: const EdgeInsets.symmetric(horizontal: 16),
          child: Column(
            children: <Widget>[
              tile(
                Icons.privacy_tip_outlined,
                'Privacy & security',
                'What never leaves your phone',
                SettingsPage.privacy,
              ),
              const Divider(height: 1, indent: 68),
              ListTile(
                leading: Container(
                  width: 38,
                  height: 38,
                  decoration: BoxDecoration(
                    color: scheme.primaryContainer,
                    borderRadius: BorderRadius.circular(10),
                  ),
                  child: Icon(
                    Icons.import_export_outlined,
                    size: 20,
                    color: scheme.onPrimaryContainer,
                  ),
                ),
                title: const Text('Backup & restore'),
                subtitle: const Text('Export/import settings JSON (no token)'),
                trailing: const Icon(Icons.chevron_right),
                onTap: () => _showBackupDialog(settings),
              ),
              const Divider(height: 1, indent: 68),
              ListTile(
                leading: Container(
                  width: 38,
                  height: 38,
                  decoration: BoxDecoration(
                    color: scheme.errorContainer,
                    borderRadius: BorderRadius.circular(10),
                  ),
                  child: Icon(
                    Icons.cleaning_services_outlined,
                    size: 20,
                    color: scheme.onErrorContainer,
                  ),
                ),
                title: const Text('Reset learned words'),
                subtitle: const Text('Wipe on-device typing habits'),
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
              ),
              const Divider(height: 1, indent: 68),
              tile(
                Icons.info_outline,
                'About',
                'TypeGenius AI',
                SettingsPage.about,
              ),
            ],
          ),
        ),
      ],
    );
  }

  Future<void> _showBackupDialog(SettingsModel settings) async {
    final controller = TextEditingController(
      text: const JsonEncoder.withIndent('  ')
          .convert(settings.toSafeBackupJson()),
    );
    await showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Backup & restore settings'),
        content: SizedBox(
          width: double.maxFinite,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: <Widget>[
              const Text(
                'Copy to back up or paste JSON to restore. AI tokens are excluded for safety.',
                style: TextStyle(fontSize: 12.5),
              ),
              const SizedBox(height: 10),
              TextField(
                controller: controller,
                maxLines: 8,
                style: const TextStyle(fontFamily: 'monospace', fontSize: 11.5),
                decoration: const InputDecoration(border: OutlineInputBorder()),
              ),
            ],
          ),
        ),
        actions: <Widget>[
          TextButton(
            onPressed: () async {
              await Clipboard.setData(ClipboardData(text: controller.text));
              if (ctx.mounted) Navigator.of(ctx).pop();
              if (!mounted) return;
              ScaffoldMessenger.of(context).showSnackBar(
                const SnackBar(
                  content: Text('Backup JSON copied to clipboard.'),
                ),
              );
            },
            child: const Text('Copy'),
          ),
          FilledButton(
            onPressed: () async {
              try {
                final decoded = jsonDecode(controller.text);
                if (decoded is Map) {
                  final map = Map<String, dynamic>.from(decoded);
                  // Keep current build token intact when restoring backup JSON.
                  map['appToken'] = settings.appToken;
                  await widget.onChanged(SettingsModel.fromJson(map));
                  if (ctx.mounted) Navigator.of(ctx).pop();
                  if (!mounted) return;
                  ScaffoldMessenger.of(context).showSnackBar(
                    const SnackBar(
                      content: Text('Settings restored from JSON.'),
                    ),
                  );
                }
              } catch (_) {
                if (!mounted) return;
                ScaffoldMessenger.of(context).showSnackBar(
                  const SnackBar(
                    content: Text('Invalid JSON — please check and retry.'),
                  ),
                );
              }
            },
            child: const Text('Restore'),
          ),
        ],
      ),
    );
    controller.dispose();
  }
}
