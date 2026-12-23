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
    _page = widget.initialPage == SettingsPage.root
        ? SettingsPage.root
        : widget.initialPage;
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
    Widget tile(
      IconData icon,
      String title,
      String subtitle,
      SettingsPage page,
    ) {
      return ListTile(
        leading: Icon(icon),
        title: Text(title),
        subtitle: Text(subtitle),
        trailing: const Icon(Icons.chevron_right),
        onTap: () => _go(page),
      );
    }

    return ListView(
      children: <Widget>[
        tile(
          Icons.language,
          'Languages',
          '${settings.language.label} · ${settings.language.nativeLabel}',
          SettingsPage.languages,
        ),
        tile(
          Icons.palette_outlined,
          'Appearance',
          'Theme, accent, keyboard height',
          SettingsPage.appearance,
        ),
        tile(
          Icons.auto_awesome,
          'AI settings',
          settings.hasAiConfig
              ? settings.effectiveHubUrl
              : 'Build-time config · model & tier',
          SettingsPage.ai,
        ),
        tile(
          Icons.keyboard_outlined,
          'Typing',
          'Suggestions, autocorrect, keys',
          SettingsPage.typing,
        ),
        tile(
          Icons.content_paste_outlined,
          'Clipboard',
          'History stored only on this device',
          SettingsPage.clipboard,
        ),
        tile(
          Icons.mic_none,
          'Voice typing',
          'Bengali · English · Hindi',
          SettingsPage.voice,
        ),
        tile(
          Icons.privacy_tip_outlined,
          'Privacy & security',
          'What never leaves your phone',
          SettingsPage.privacy,
        ),
        tile(Icons.info_outline, 'About', 'TypeGenius AI', SettingsPage.about),
      ],
    );
  }

  Widget _languagesPage(SettingsModel settings) {
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        const Text(
          'Keyboard language — switch any time with the 🌐 key on the keyboard.',
        ),
        const SizedBox(height: 12),
        RadioGroup<AppLanguage>(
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
        const SizedBox(height: 12),
        const Text(
          'Bengali and Hindi accept Roman typing (e.g. "ami bhalo achi", '
          '"main theek hoon") and convert to native script. AI Translate '
          'handles full-sentence translation through AI Key Hub.',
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
    final previewDark =
        settings.themeMode == ThemeMode.dark ||
        (settings.themeMode == ThemeMode.system &&
            MediaQuery.platformBrightnessOf(context) == Brightness.dark);
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Text('Theme', style: Theme.of(context).textTheme.titleMedium),
        RadioGroup<ThemeMode>(
          groupValue: settings.themeMode,
          onChanged: (v) {
            if (v != null) widget.onChanged(settings.copyWith(themeMode: v));
          },
          child: Column(
            children: <Widget>[
              for (final mode in ThemeMode.values)
                RadioListTile<ThemeMode>(
                  title: Text(switch (mode) {
                    ThemeMode.dark => 'Dark navy',
                    ThemeMode.light => 'Light',
                    ThemeMode.system => 'System default',
                  }),
                  value: mode,
                ),
            ],
          ),
        ),
        const SizedBox(height: 16),
        Text('Accent colour', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: 8),
        Wrap(
          spacing: 8,
          children: <Widget>[
            for (final (name, color) in accents)
              ChoiceChip(
                label: Text(name),
                selected: settings.accentColorValue == color.toARGB32(),
                onSelected: (_) => widget.onChanged(
                  settings.copyWith(accentColorValue: color.toARGB32()),
                ),
              ),
          ],
        ),
        const SizedBox(height: 24),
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
        // Live-ish preview matching the Gboard-inspired native IME palette.
        Container(
          decoration: BoxDecoration(
            color: previewDark
                ? const Color(0xFF202124)
                : const Color(0xFFF0F1F5),
            borderRadius: BorderRadius.circular(14),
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
                                  ? const Color(0xFF3C4043)
                                  : Colors.white,
                              borderRadius: BorderRadius.circular(6),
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
      children: <Widget>[
        SwitchListTile(
          title: const Text('Word suggestions'),
          subtitle: const Text('Predictive words above the keyboard'),
          value: settings.suggestions,
          onChanged: (v) => widget.onChanged(settings.copyWith(suggestions: v)),
        ),
        SwitchListTile(
          title: const Text('Autocorrect suggestions'),
          subtitle: const Text(
            'Offered in the suggestion row — never applied silently',
          ),
          value: settings.autocorrect,
          onChanged: (v) => widget.onChanged(settings.copyWith(autocorrect: v)),
        ),
        SwitchListTile(
          title: const Text('Number row'),
          value: settings.numberRow,
          onChanged: (v) => widget.onChanged(settings.copyWith(numberRow: v)),
        ),
        SwitchListTile(
          title: const Text('Haptic feedback'),
          value: settings.haptics,
          onChanged: (v) => widget.onChanged(settings.copyWith(haptics: v)),
        ),
        SwitchListTile(
          title: const Text('Key sound'),
          value: settings.sound,
          onChanged: (v) => widget.onChanged(settings.copyWith(sound: v)),
        ),
      ],
    );
  }

  Widget _clipboardPage(SettingsModel settings) {
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          title: const Text('Save clipboard history on this device'),
          subtitle: const Text('Never uploaded automatically'),
          value: settings.clipboardHistoryEnabled,
          onChanged: (v) =>
              widget.onChanged(settings.copyWith(clipboardHistoryEnabled: v)),
        ),
        const SizedBox(height: 12),
        if (settings.clipboardHistory.isEmpty)
          const Text(
            'No clipboard history yet. Copy something, then open the clipboard panel on the keyboard.',
          )
        else ...<Widget>[
          for (final item in settings.clipboardHistory)
            ListTile(
              leading: const Icon(Icons.content_paste),
              title: Text(item, maxLines: 2, overflow: TextOverflow.ellipsis),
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
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        const Text(
          'Voice typing uses Android\'s built-in speech recognition and works '
          'without AI Key Hub. Microphone permission is asked only when you '
          'tap the mic key — nothing is recorded in the background.',
        ),
        const SizedBox(height: 16),
        ListTile(
          leading: const Icon(Icons.mic_none),
          title: const Text('Speech language'),
          subtitle: Text(
            '${settings.language.label} (${settings.language.localeTag}) — follows the keyboard language',
          ),
        ),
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
  late final TextEditingController _model;
  late final TextEditingController _provider;
  late String _tier;
  bool _busy = false;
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
    });
    final draft = _draft();
    final ok = await _clientFor(draft).warmUp();
    if (!mounted) return;
    setState(() {
      _busy = false;
      _result = ok ? 'Hub warm ping succeeded — endpoint reachable.' : 'Hub warm ping failed. Check the build configuration and connection.';
    });
  }

  Future<void> _testWrite() async {
    setState(() {
      _busy = true;
      _result = '';
    });
    final draft = _draft();
    try {
      final service = AiKeyHubWritingService(_clientFor(draft));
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
      setState(() => _result = 'Fixed: ${result.text}');
    } on AiHubException catch (e) {
      if (!mounted) return;
      setState(() => _result = e.userMessage);
    } catch (e) {
      if (!mounted) return;
      setState(() => _result = 'Unexpected error: $e');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final settings = widget.settings;
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        const Text(
          'AI is configured at build time — this build talks to your '
          'AI Key Hub gateway (POST /functions/v1/ai-chat) as the '
          '"typegenius" Connected App. Credentials are not stored in '
          'Settings and are never typed in by hand. A build made '
          'without the AI_HUB_APP_TOKEN define has AI disabled.',
        ),
        const SizedBox(height: 12),
        Text(
          settings.hasAiConfig
              ? 'Status: configured in this build (${settings.effectiveAppId})'
              : 'Status: not configured in this build',
          style: const TextStyle(fontWeight: FontWeight.w600),
        ),
        const SizedBox(height: 16),
        TextField(
          controller: _model,
          decoration: const InputDecoration(
            labelText: 'Model',
            hintText: 'auto, hub/speed, hub/balanced, hub/intelligence…',
            border: OutlineInputBorder(),
          ),
          autocorrect: false,
          enableSuggestions: false,
        ),
        const SizedBox(height: 12),
        TextField(
          controller: _provider,
          decoration: const InputDecoration(
            labelText: 'Provider (optional)',
            hintText: 'Leave empty to let AI Key Hub route',
            border: OutlineInputBorder(),
          ),
          autocorrect: false,
          enableSuggestions: false,
        ),
        const SizedBox(height: 12),
        Text('Tier', style: Theme.of(context).textTheme.titleSmall),
        SegmentedButton<String>(
          segments: const <ButtonSegment<String>>[
            ButtonSegment(value: 'fast', label: Text('Fast')),
            ButtonSegment(value: 'balanced', label: Text('Balanced')),
            ButtonSegment(value: 'smart', label: Text('Smart')),
          ],
          selected: <String>{_tier},
          onSelectionChanged: (values) => setState(() => _tier = values.first),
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
            child: Text(_result),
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
    return ListView(
      padding: const EdgeInsets.all(16),
      children: <Widget>[
        Text(
          'TypeGenius AI privacy commitments',
          style: Theme.of(context).textTheme.titleMedium,
        ),
        const SizedBox(height: 16),
        for (final (icon, text) in _commitments)
          Padding(
            padding: const EdgeInsets.only(bottom: 16),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                Icon(icon, size: 20),
                const SizedBox(width: 12),
                Expanded(child: Text(text)),
              ],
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
    return ListView(
      padding: const EdgeInsets.all(16),
      children: const <Widget>[
        Text('TypeGenius AI — Premium AI Keyboard'),
        SizedBox(height: 8),
        Text('com.keshabstudios.typegenius'),
        SizedBox(height: 8),
        Text(
          'Flutter settings app + native Kotlin InputMethodService keyboard. '
          'AI features run through your existing AI Key Hub gateway '
          '(POST /functions/v1/ai-chat) using the Connected App baked '
          'into this build at compile time \u2014 no provider keys in source.',
        ),
        SizedBox(height: 8),
        Text('Languages: English · বাংলা · हिन्दी'),
      ],
    );
  }
}
