import 'package:material_ui/material_ui.dart';

import '../../core/settings/settings_model.dart';
import '../../platform/ime_bridge.dart';

class OnboardingScreen extends StatefulWidget {
  const OnboardingScreen({
    super.key,
    required this.settings,
    required this.onChanged,
    required this.imeBridge,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;
  final ImeBridge imeBridge;

  @override
  State<OnboardingScreen> createState() => _OnboardingScreenState();
}

class _OnboardingScreenState extends State<OnboardingScreen> {
  static const int _pageCount = 4;

  final PageController _pages = PageController();
  AppLanguage _language = AppLanguage.english;
  ThemeMode _themeMode = ThemeMode.system;
  int _page = 0;

  @override
  void initState() {
    super.initState();
    _language = widget.settings.language;
    _themeMode = widget.settings.themeMode;
  }

  @override
  void dispose() {
    _pages.dispose();
    super.dispose();
  }

  Future<void> _finish() async {
    await widget.onChanged(
      widget.settings.copyWith(
        language: _language,
        themeMode: _themeMode,
        onboardingDone: true,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Scaffold(
      body: SafeArea(
        child: Column(
          children: <Widget>[
            Expanded(
              child: PageView(
                controller: _pages,
                onPageChanged: (i) => setState(() => _page = i),
                children: <Widget>[
                  const _WelcomePage(),
                  _EnablePage(imeBridge: widget.imeBridge),
                  _LanguagePage(
                    value: _language,
                    onChanged: (v) => setState(() => _language = v),
                  ),
                  _ThemePage(
                    value: _themeMode,
                    onChanged: (v) => setState(() => _themeMode = v),
                  ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 8, 20, 20),
              child: Row(
                children: <Widget>[
                  TextButton(onPressed: _finish, child: const Text('Skip')),
                  Expanded(
                    child: Row(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: <Widget>[
                        for (var i = 0; i < _pageCount; i++)
                          AnimatedContainer(
                            duration: const Duration(milliseconds: 200),
                            margin: const EdgeInsets.symmetric(horizontal: 4),
                            width: i == _page ? 20 : 6,
                            height: 6,
                            decoration: BoxDecoration(
                              color: i == _page
                                  ? scheme.primary
                                  : scheme.outlineVariant,
                              borderRadius: BorderRadius.circular(3),
                            ),
                          ),
                      ],
                    ),
                  ),
                  FilledButton(
                    onPressed: _page == _pageCount - 1 ? _finish : _next,
                    child: Text(
                      _page == _pageCount - 1 ? 'Get started' : 'Continue',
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

  void _next() {
    _pages.nextPage(
      duration: const Duration(milliseconds: 250),
      curve: Curves.easeOut,
    );
  }
}

class _WelcomePage extends StatelessWidget {
  const _WelcomePage();

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return LayoutBuilder(
      builder: (context, constraints) {
        return SingleChildScrollView(
          padding: const EdgeInsets.all(28),
          child: ConstrainedBox(
            constraints: BoxConstraints(
              minHeight: (constraints.maxHeight - 56).clamp(0, double.infinity),
            ),
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              children: <Widget>[
                Container(
                  width: 88,
                  height: 88,
                  decoration: BoxDecoration(
                    color: scheme.primary.withValues(alpha: 0.14),
                    borderRadius: BorderRadius.circular(24),
                    border: Border.all(
                      color: scheme.primary.withValues(alpha: 0.28),
                    ),
                  ),
                  child: Icon(
                    Icons.auto_awesome,
                    size: 46,
                    color: scheme.primary,
                  ),
                ),
                const SizedBox(height: 24),
                Text(
                  'TypeGenius AI',
                  style: Theme.of(context).textTheme.headlineMedium
                      ?.copyWith(fontWeight: FontWeight.w700),
                ),
                const SizedBox(height: 10),
                Text(
                  'A fast multilingual keyboard with an AI writing assistant '
                  'inside — powered by your own AI Key Hub.',
                  textAlign: TextAlign.center,
                  style: TextStyle(color: scheme.onSurfaceVariant, height: 1.4),
                ),
                const SizedBox(height: 20),
                const Wrap(
                  alignment: WrapAlignment.center,
                  spacing: 8,
                  runSpacing: 8,
                  children: <Widget>[
                    Chip(label: Text('English')),
                    Chip(label: Text('বাংলা')),
                    Chip(label: Text('हिन्दी')),
                    Chip(label: Text('AI Magic')),
                  ],
                ),
                const SizedBox(height: 28),
                Card(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(16, 16, 16, 4),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: const <Widget>[
                        _FeatureRow(
                          icon: Icons.auto_awesome,
                          text:
                              'AI Magic — fix grammar, rewrite and translate '
                              'right inside any app',
                        ),
                        _FeatureRow(
                          icon: Icons.language,
                          text: 'English, বাংলা and हिन्दी — type the way you speak',
                        ),
                        _FeatureRow(
                          icon: Icons.mic,
                          text: 'Voice typing in English, Bengali and Hindi',
                        ),
                        _FeatureRow(
                          icon: Icons.lock_outline,
                          text:
                              'Private by design — your keystrokes never leave '
                              'your phone',
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}

class _FeatureRow extends StatelessWidget {
  const _FeatureRow({required this.icon, required this.text});

  final IconData icon;
  final String text;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Padding(
      padding: const EdgeInsets.only(bottom: 14),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Icon(icon, size: 19, color: scheme.primary),
          const SizedBox(width: 12),
          Expanded(child: Text(text, style: const TextStyle(height: 1.35))),
        ],
      ),
    );
  }
}

class _EnablePage extends StatefulWidget {
  const _EnablePage({required this.imeBridge});
  final ImeBridge imeBridge;

  @override
  State<_EnablePage> createState() => _EnablePageState();
}

class _EnablePageState extends State<_EnablePage> with WidgetsBindingObserver {
  bool _enabled = false;
  bool _selected = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _refresh();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _refresh();
  }

  Future<void> _refresh() async {
    final enabled = await widget.imeBridge.isKeyboardEnabled();
    final selected = await widget.imeBridge.isKeyboardSelected();
    if (!mounted) return;
    setState(() {
      _enabled = enabled;
      _selected = selected;
    });
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return SingleChildScrollView(
      padding: const EdgeInsets.all(28),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          const SizedBox(height: 40),
          Text(
            'Enable your keyboard',
            style: Theme.of(context).textTheme.headlineSmall
                ?.copyWith(fontWeight: FontWeight.w700),
          ),
          const SizedBox(height: 12),
          Text(
            'Android always asks you — TypeGenius never switches your '
            'keyboard silently.',
            style: TextStyle(color: scheme.onSurfaceVariant, height: 1.4),
          ),
          const SizedBox(height: 24),
          _StepCard(
            step: '1',
            title: 'Turn on TypeGenius AI',
            subtitle: 'Open Android keyboard settings and enable the toggle.',
            done: _enabled,
            action: FilledButton.icon(
              onPressed: widget.imeBridge.openKeyboardSettings,
              icon: const Icon(Icons.keyboard, size: 18),
              label: Text(_enabled ? 'Enabled' : 'Open keyboard settings'),
            ),
          ),
          const SizedBox(height: 12),
          _StepCard(
            step: '2',
            title: 'Choose TypeGenius AI',
            subtitle: 'Switch to TypeGenius AI as your active input method.',
            done: _selected,
            action: OutlinedButton.icon(
              onPressed: widget.imeBridge.showKeyboardPicker,
              icon: const Icon(Icons.swap_horiz, size: 18),
              label: Text(_selected ? 'Selected' : 'Choose keyboard'),
            ),
          ),
        ],
      ),
    );
  }
}

class _StepCard extends StatelessWidget {
  const _StepCard({
    required this.step,
    required this.title,
    required this.subtitle,
    required this.done,
    required this.action,
  });

  final String step;
  final String title;
  final String subtitle;
  final bool done;
  final Widget action;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final badgeColor = done ? const Color(0xFF10B981) : scheme.primary;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Row(
              children: <Widget>[
                Container(
                  width: 28,
                  height: 28,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: badgeColor.withValues(alpha: 0.16),
                    shape: BoxShape.circle,
                  ),
                  child: done
                      ? Icon(Icons.check, size: 16, color: badgeColor)
                      : Text(
                          step,
                          style: TextStyle(
                            color: badgeColor,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Text(
                    title,
                    style: Theme.of(context).textTheme.titleMedium
                        ?.copyWith(fontWeight: FontWeight.w600),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Text(
              subtitle,
              style: TextStyle(color: scheme.onSurfaceVariant, fontSize: 13),
            ),
            const SizedBox(height: 12),
            action,
          ],
        ),
      ),
    );
  }
}

class _LanguagePage extends StatelessWidget {
  const _LanguagePage({required this.value, required this.onChanged});
  final AppLanguage value;
  final ValueChanged<AppLanguage> onChanged;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return SingleChildScrollView(
      padding: const EdgeInsets.all(28),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          const SizedBox(height: 40),
          Text(
            'Pick your language',
            style: Theme.of(context).textTheme.headlineSmall
                ?.copyWith(fontWeight: FontWeight.w700),
          ),
          const SizedBox(height: 8),
          Text(
            'You can cycle languages any time using the 🌐 key on the keyboard.',
            style: TextStyle(color: scheme.onSurfaceVariant),
          ),
          const SizedBox(height: 20),
          Card(
            child: RadioGroup<AppLanguage>(
              groupValue: value,
              onChanged: (v) {
                if (v != null) onChanged(v);
              },
              child: Column(
                children: <Widget>[
                  for (final language in AppLanguage.values)
                    RadioListTile<AppLanguage>(
                      title: Text(
                        '${language.label} · ${language.nativeLabel}',
                      ),
                      subtitle: Text(language.localeTag),
                      value: language,
                    ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _ThemePage extends StatelessWidget {
  const _ThemePage({required this.value, required this.onChanged});
  final ThemeMode value;
  final ValueChanged<ThemeMode> onChanged;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return SingleChildScrollView(
      padding: const EdgeInsets.all(28),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          const SizedBox(height: 40),
          Text(
            'Choose a theme',
            style: Theme.of(context).textTheme.headlineSmall
                ?.copyWith(fontWeight: FontWeight.w700),
          ),
          const SizedBox(height: 8),
          Text(
            'Applies to both this app and the TypeGenius AI keyboard.',
            style: TextStyle(color: scheme.onSurfaceVariant),
          ),
          const SizedBox(height: 20),
          Card(
            child: RadioGroup<ThemeMode>(
              groupValue: value,
              onChanged: (v) {
                if (v != null) onChanged(v);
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
        ],
      ),
    );
  }
}
