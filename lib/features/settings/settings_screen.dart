import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/ai/ai_actions.dart';
import '../../core/ai/ai_key_hub_client.dart';
import '../../core/ai/ai_writing_service.dart';
import '../../core/settings/settings_model.dart';
import '../../platform/ime_bridge.dart';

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
        SettingsPage.languages => _languagesPage(settings),
        SettingsPage.appearance => _appearancePage(settings),
        SettingsPage.ai => _AiSettingsPage(
          settings: settings,
          onChanged: widget.onChanged,
        ),
        SettingsPage.typing => _typingPage(settings),
        SettingsPage.clipboard => _clipboardPage(settings),
        SettingsPage.voice => _voicePage(settings),
        SettingsPage.privacy => const _PrivacyPage(),
        SettingsPage.about => const _AboutPage(),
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

  Widget _languagesPage(SettingsModel settings) {
    final scheme = Theme.of(context).colorScheme;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Text(
          'Keyboard language — switch any time with the 🌐 key on the keyboard.',
          style: TextStyle(color: scheme.onSurfaceVariant),
        ),
        const SizedBox(height: 12),
        Card(
          child: RadioGroup<AppLanguage>(
            groupValue: settings.language,
            onChanged: (v) {
              if (v != null) widget.onChanged(settings.copyWith(language: v));
            },
            child: Column(
              children: <Widget>[
                for (final language in AppLanguage.values)
                  RadioListTile<AppLanguage>(
                    title: Text('${language.label} · ${language.nativeLabel}'),
                    subtitle: Text(language.localeTag),
                    value: language,
                  ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 14),
        Text('Bengali layout', style: Theme.of(context).textTheme.titleSmall),
        const SizedBox(height: 8),
        SegmentedButton<String>(
          segments: const <ButtonSegment<String>>[
            ButtonSegment(value: 'phonetic', label: Text('বাংলা (Abc)')),
            ButtonSegment(value: 'native', label: Text('বাংলা (কখ)')),
          ],
          selected: <String>{settings.bnInputMode},
          onSelectionChanged: (v) =>
              widget.onChanged(settings.copyWith(bnInputMode: v.first)),
        ),
        const SizedBox(height: 14),
        Text('Hindi layout', style: Theme.of(context).textTheme.titleSmall),
        const SizedBox(height: 8),
        SegmentedButton<String>(
          segments: const <ButtonSegment<String>>[
            ButtonSegment(value: 'phonetic', label: Text('हिन्दी (Abc)')),
            ButtonSegment(value: 'native', label: Text('हिन्दी (कख)')),
          ],
          selected: <String>{settings.hiInputMode},
          onSelectionChanged: (v) =>
              widget.onChanged(settings.copyWith(hiInputMode: v.first)),
        ),
        const SizedBox(height: 14),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(14),
            child: Text(
              'Bengali and Hindi support both Roman phonetic typing (e.g. '
              '"ami bhalo achi", "main theek hoon") and direct native keys '
              '(কখ / कख). English digits stay on the top row with Bengali/Hindi '
              'digits on long-press. Long-press period (.) for "।" (danda).',
              style: TextStyle(color: scheme.onSurfaceVariant, height: 1.4),
            ),
          ),
        ),
      ],
    );
  }

  Widget _appearancePage(SettingsModel settings) {
    const accents = <(String, Color)>[
      ('Purple', Color(0xFF8B5CF6)),
      ('Electric blue', Color(0xFF38BDF8)),
      ('Rose', Color(0xFFF43F5E)),
      ('Emerald', Color(0xFF10B981)),
      ('Amber', Color(0xFFF59E0B)),
    ];
    final previewDark = Theme.of(context).brightness == Brightness.dark;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Text('Theme', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
        Card(
          child: RadioGroup<ThemeMode>(
            groupValue: settings.themeMode,
            onChanged: (v) {
              if (v != null) widget.onChanged(settings.copyWith(themeMode: v));
            },
            child: Column(
              children: <Widget>[
                for (final mode in ThemeMode.values)
                  RadioListTile<ThemeMode>(
                    title: Text(switch (mode) {
                      ThemeMode.dark => 'Dark',
                      ThemeMode.light => 'Light',
                      ThemeMode.system => 'System default',
                    }),
                    value: mode,
                  ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 12),
        Card(
          child: Column(
            children: <Widget>[
              SwitchListTile(
                title: const Text('AMOLED true black'),
                subtitle: const Text('Pure #000000 background in dark mode'),
                value: settings.amoledDark,
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(amoledDark: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Key borders'),
                subtitle: const Text('Subtle outline around each keycap'),
                value: settings.keyBorders,
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(keyBorders: v)),
              ),
            ],
          ),
        ),
        const SizedBox(height: 16),
        Text('Theme preset', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: <Widget>[
            for (final (id, label) in const <(String, String)>[
              ('default', 'Default'),
              ('amoled', 'AMOLED'),
              ('ocean', 'Ocean'),
              ('forest', 'Forest'),
              ('sunset', 'Sunset'),
            ])
              ChoiceChip(
                label: Text(label),
                selected: settings.themePreset == id,
                onSelected: (_) => widget.onChanged(
                  settings.copyWith(
                    themePreset: id,
                    amoledDark: id == 'amoled',
                  ),
                ),
              ),
          ],
        ),
        const SizedBox(height: 16),
        Text('One-handed mode', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
        SegmentedButton<String>(
          segments: const <ButtonSegment<String>>[
            ButtonSegment(value: 'OFF', label: Text('Off')),
            ButtonSegment(value: 'LEFT', label: Text('Left')),
            ButtonSegment(value: 'RIGHT', label: Text('Right')),
          ],
          selected: <String>{settings.oneHandedMode},
          onSelectionChanged: (v) =>
              widget.onChanged(settings.copyWith(oneHandedMode: v.first)),
        ),
        const SizedBox(height: 18),
        Text('Accent colour', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: <Widget>[
            for (final (name, color) in accents)
              ChoiceChip(
                avatar: Container(
                  width: 12,
                  height: 12,
                  decoration: BoxDecoration(
                    color: color,
                    shape: BoxShape.circle,
                  ),
                ),
                label: Text(name),
                selected: settings.accentColorValue == color.toARGB32(),
                onSelected: (_) => widget.onChanged(
                  settings.copyWith(accentColorValue: color.toARGB32()),
                ),
              ),
          ],
        ),
        const SizedBox(height: 20),
        Text(
          'Keyboard height: ${settings.keyboardHeightFactor.toStringAsFixed(2)}×',
          style: Theme.of(context).textTheme.titleMedium,
        ),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          children: <Widget>[
            for (final (label, factor) in const <(String, double)>[
              ('Short', 0.88),
              ('Normal', 1.00),
              ('Tall', 1.15),
            ])
              ChoiceChip(
                label: Text(label),
                selected:
                    (settings.keyboardHeightFactor <= 0.93 &&
                        label == 'Short') ||
                    (settings.keyboardHeightFactor >= 1.08 &&
                        label == 'Tall') ||
                    (settings.keyboardHeightFactor > 0.93 &&
                        settings.keyboardHeightFactor < 1.08 &&
                        label == 'Normal'),
                onSelected: (_) => widget.onChanged(
                  settings.copyWith(keyboardHeightFactor: factor),
                ),
              ),
          ],
        ),
        Slider(
          value: settings.keyboardHeightFactor,
          min: 0.85,
          max: 1.35,
          divisions: 10,
          label: '${settings.keyboardHeightFactor.toStringAsFixed(2)}×',
          onChanged: (v) =>
              widget.onChanged(settings.copyWith(keyboardHeightFactor: v)),
        ),
        const SizedBox(height: 4),
        // Live preview matching the Gboard-inspired native IME palette.
        Container(
          decoration: BoxDecoration(
            color: previewDark
                ? (settings.amoledDark ? Colors.black : const Color(0xFF202124))
                : const Color(0xFFF0F1F5),
            borderRadius: BorderRadius.circular(14),
            border: Border.all(
              color: previewDark
                  ? const Color(0xFF303134)
                  : const Color(0xFFD9DCE3),
            ),
          ),
          padding: const EdgeInsets.all(10),
          child: Column(
            children: <Widget>[
              for (final (idx, row) in <List<String>>[
                <String>['q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p'],
                <String>['a', 's', 'd', 'f', 'g', 'h', 'j', 'k', 'l'],
              ].indexed)
                Padding(
                  padding: EdgeInsets.symmetric(horizontal: idx == 1 ? 14 : 0),
                  child: Row(
                    children: <Widget>[
                      for (final key in row)
                        Expanded(
                          child: Container(
                            margin: const EdgeInsets.symmetric(
                              horizontal: 2,
                              vertical: 3,
                            ),
                            padding: const EdgeInsets.symmetric(vertical: 10),
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                              color: previewDark
                                  ? (settings.amoledDark
                                        ? const Color(0xFF18181B)
                                        : const Color(0xFF3C4043))
                                  : Colors.white,
                              borderRadius: BorderRadius.circular(6),
                              border: settings.keyBorders
                                  ? Border.all(
                                      color: previewDark
                                          ? Colors.white.withValues(alpha: 0.22)
                                          : Colors.black.withValues(
                                              alpha: 0.14,
                                            ),
                                    )
                                  : null,
                            ),
                            child: Text(
                              key,
                              style: TextStyle(
                                color: previewDark
                                    ? Colors.white
                                    : const Color(0xFF202124),
                              ),
                            ),
                          ),
                        ),
                    ],
                  ),
                ),
              const SizedBox(height: 3),
              Row(
                children: <Widget>[
                  Expanded(
                    flex: 2,
                    child: Container(
                      margin: const EdgeInsets.symmetric(horizontal: 2),
                      padding: const EdgeInsets.symmetric(vertical: 9),
                      alignment: Alignment.center,
                      decoration: BoxDecoration(
                        color: previewDark
                            ? const Color(0xFF303134)
                            : const Color(0xFFD9DCE3),
                        borderRadius: BorderRadius.circular(6),
                      ),
                      child: Text(
                        '?123',
                        style: TextStyle(
                          fontSize: 12,
                          color: previewDark
                              ? Colors.white
                              : const Color(0xFF202124),
                        ),
                      ),
                    ),
                  ),
                  Expanded(
                    flex: 5,
                    child: Container(
                      margin: const EdgeInsets.symmetric(horizontal: 2),
                      padding: const EdgeInsets.symmetric(vertical: 9),
                      alignment: Alignment.center,
                      decoration: BoxDecoration(
                        color: previewDark
                            ? const Color(0xFF3C4043)
                            : Colors.white,
                        borderRadius: BorderRadius.circular(6),
                      ),
                      child: Text(
                        settings.language.nativeLabel,
                        style: TextStyle(
                          fontSize: 12,
                          color: previewDark
                              ? const Color(0xFFBDC1C6)
                              : const Color(0xFF5F6368),
                        ),
                      ),
                    ),
                  ),
                  Expanded(
                    flex: 2,
                    child: Container(
                      margin: const EdgeInsets.symmetric(horizontal: 2),
                      padding: const EdgeInsets.symmetric(vertical: 9),
                      alignment: Alignment.center,
                      decoration: BoxDecoration(
                        color: Color(
                          settings.accentColorValue == 0xFF8B5CF6
                              ? 0xFF7C3AED
                              : settings.accentColorValue,
                        ),
                        borderRadius: BorderRadius.circular(6),
                      ),
                      child: const Icon(
                        Icons.keyboard_return,
                        size: 16,
                        color: Colors.white,
                      ),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _typingPage(SettingsModel settings) {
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
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(suggestions: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Autocorrect suggestions'),
                subtitle: const Text(
                  'Offered in the suggestion row — never applied silently',
                ),
                value: settings.autocorrect,
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(autocorrect: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Number row'),
                value: settings.numberRow,
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(numberRow: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Haptic feedback'),
                value: settings.haptics,
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(haptics: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Key sound'),
                value: settings.sound,
                onChanged: (v) => widget.onChanged(settings.copyWith(sound: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Key popup preview'),
                subtitle: const Text('Gboard-style bubble on key press'),
                value: settings.keyPreview,
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(keyPreview: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Glide typing'),
                subtitle: const Text('Swipe across keys to type words'),
                value: settings.glideTyping,
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(glideTyping: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Auto-capitalize'),
                subtitle: const Text('Capitalize the start of sentences'),
                value: settings.autoCap,
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(autoCap: v)),
              ),
              const Divider(height: 1, indent: 16, endIndent: 16),
              SwitchListTile(
                title: const Text('Double-space period'),
                subtitle: const Text('Two quick spaces insert ". " or "। "'),
                value: settings.doubleSpacePeriod,
                onChanged: (v) =>
                    widget.onChanged(settings.copyWith(doubleSpacePeriod: v)),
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
                          ? (v) => widget.onChanged(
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
              onPressed: () => _showAddMacroDialog(settings),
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
                                widget.onChanged(
                                  settings.copyWith(macros: next),
                                );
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

  Future<void> _showAddMacroDialog(SettingsModel settings) async {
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
      widget.onChanged(settings.copyWith(macros: next));
    }
  }

  Widget _clipboardPage(SettingsModel settings) {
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
                widget.onChanged(settings.copyWith(clipboardHistoryEnabled: v)),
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
          onSelectionChanged: (v) => widget.onChanged(
            settings.copyWith(clipboardExpiryHours: v.first),
          ),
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
                            widget.onChanged(
                              settings.copyWith(pinnedClips: next),
                            );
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
                            widget.onChanged(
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
            onPressed: () => widget.onChanged(
              settings.copyWith(clipboardHistory: const <String>[]),
            ),
          ),
        ],
      ],
    );
  }

  Widget _voicePage(SettingsModel settings) {
    final scheme = Theme.of(context).colorScheme;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Text(
              'Voice typing uses Android\'s built-in speech recognition and '
              'works without AI Key Hub. Microphone permission is asked only '
              'when you tap the mic key — nothing is recorded in the background.',
              style: TextStyle(color: scheme.onSurfaceVariant, height: 1.4),
            ),
          ),
        ),
        const SizedBox(height: 12),
        Card(
          child: ListTile(
            leading: Icon(Icons.mic_none, color: scheme.primary),
            title: const Text('Speech language'),
            subtitle: Text(
              '${settings.language.label} (${settings.language.localeTag}) — follows the keyboard language',
            ),
          ),
        ),
        const SizedBox(height: 14),
        FilledButton.icon(
          icon: const Icon(Icons.mic),
          label: const Text('Allow microphone'),
          onPressed: () async {
            final granted = await widget.imeBridge
                .requestMicrophonePermission();
            if (!mounted) return;
            ScaffoldMessenger.of(context).showSnackBar(
              SnackBar(
                content: Text(
                  granted
                      ? 'Microphone allowed. Tap 🎤 on the keyboard to dictate.'
                      : 'Microphone not allowed yet — Android will ask you.',
                ),
              ),
            );
          },
        ),
      ],
    );
  }
}

class _AiSettingsPage extends StatefulWidget {
  const _AiSettingsPage({required this.settings, required this.onChanged});

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;

  @override
  State<_AiSettingsPage> createState() => _AiSettingsPageState();
}

class _AiSettingsPageState extends State<_AiSettingsPage> {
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
    final statusColor = settings.hasAiConfig
        ? const Color(0xFF10B981)
        : const Color(0xFFF59E0B);

    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Card(
          child: Padding(
            padding: const EdgeInsets.all(14),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Icon(
                  settings.hasAiConfig
                      ? Icons.check_circle_outline
                      : Icons.info_outline,
                  color: statusColor,
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: <Widget>[
                      Text(
                        settings.hasAiConfig
                            ? 'Configured in this build (${settings.effectiveAppId})'
                            : 'Not configured in this build',
                        style: const TextStyle(fontWeight: FontWeight.w600),
                      ),
                      const SizedBox(height: 4),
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
              ],
            ),
          ),
        ),
        const SizedBox(height: 16),
        TextField(
          controller: _model,
          decoration: const InputDecoration(
            labelText: 'Model',
            hintText: 'auto, hub/speed, hub/balanced, hub/intelligence…',
          ),
          autocorrect: false,
          enableSuggestions: false,
          onChanged: (_) => setState(() {}),
        ),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          runSpacing: 6,
          children: <Widget>[
            for (final preset in _modelPresets)
              ChoiceChip(
                visualDensity: VisualDensity.compact,
                label: Text(preset, style: const TextStyle(fontSize: 12.5)),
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
          onSelectionChanged: (values) => setState(() => _tier = values.first),
        ),
        const SizedBox(height: 16),
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: <Widget>[
            Text(
              'Custom AI prompt chips',
              style: Theme.of(context).textTheme.titleSmall,
            ),
            TextButton.icon(
              icon: const Icon(Icons.add, size: 18),
              label: const Text('Add'),
              onPressed: _addCustomPrompt,
            ),
          ],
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
                    (_lastOk == true
                            ? const Color(0xFF10B981)
                            : const Color(0xFFEF4444))
                        .withValues(alpha: 0.12),
                borderRadius: BorderRadius.circular(12),
                border: Border.all(
                  color:
                      (_lastOk == true
                              ? const Color(0xFF10B981)
                              : const Color(0xFFEF4444))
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

class _PrivacyPage extends StatelessWidget {
  const _PrivacyPage();

  static const _commitments = <(IconData, String)>[
    (
      Icons.keyboard,
      'Your typing stays on your phone. Keystrokes are never sent to AI.',
    ),
    (
      Icons.auto_awesome,
      'Text is sent to your AI Key Hub only when you explicitly tap an '
          'AI Magic action, and only the text you chose (selection or current '
          'field text).',
    ),
    (
      Icons.lock_outline,
      'In password fields and fields marked “no personalized learning”, '
          'AI actions, suggestions learning and clipboard capture are disabled.',
    ),
    (
      Icons.content_paste,
      'Clipboard history is stored only on this device, is never uploaded '
          'automatically, and can be cleared any time in Settings > Clipboard.',
    ),
    (
      Icons.key,
      'The AI Key Hub Connected App token for this build is injected at '
          'build time (CI secret to dart-define): it is not entered in '
          'Settings, never committed to git, and never written to logs. Like '
          'any API-client token embedded in an app binary it can be extracted '
          'from the APK, so the hub scopes it with a daily quota.',
    ),
    (
      Icons.mic,
      'Voice typing uses Android\'s system speech recogniser; audio is '
          'handled by Android/Google services per your device settings.',
    ),
    (
      Icons.delete_sweep,
      'Clear local history any time: Settings > Clipboard > Clear '
          'clipboard history.',
    ),
  ];

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Text(
          'TypeGenius AI privacy commitments',
          style: Theme.of(context).textTheme.titleMedium
              ?.copyWith(fontWeight: FontWeight.w600),
        ),
        const SizedBox(height: 12),
        Card(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 4),
            child: Column(
              children: <Widget>[
                for (final (icon, text) in _commitments)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 14),
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: <Widget>[
                        Icon(icon, size: 19, color: scheme.primary),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Text(
                            text,
                            style: const TextStyle(height: 1.35),
                          ),
                        ),
                      ],
                    ),
                  ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}

class _AboutPage extends StatelessWidget {
  const _AboutPage();

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Card(
          child: Padding(
            padding: const EdgeInsets.all(20),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Row(
                  children: <Widget>[
                    Container(
                      width: 44,
                      height: 44,
                      decoration: BoxDecoration(
                        color: scheme.primary.withValues(alpha: 0.14),
                        borderRadius: BorderRadius.circular(12),
                      ),
                      child: Icon(Icons.auto_awesome, color: scheme.primary),
                    ),
                    const SizedBox(width: 12),
                    const Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: <Widget>[
                        Text(
                          'TypeGenius AI',
                          style: TextStyle(
                            fontSize: 18,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                        Text('com.keshabstudios.typegenius'),
                      ],
                    ),
                  ],
                ),
                const SizedBox(height: 14),
                Text(
                  'Flutter settings app + native Kotlin InputMethodService '
                  'keyboard. AI features run through your existing AI Key Hub '
                  'gateway (POST /functions/v1/ai-chat) using the Connected '
                  'App baked into this build at compile time — no provider '
                  'keys in source.',
                  style: TextStyle(color: scheme.onSurfaceVariant, height: 1.4),
                ),
                const SizedBox(height: 12),
                const Text('Languages: English · বাংলা · हिन्दी'),
              ],
            ),
          ),
        ),
      ],
    );
  }
}
