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
    return Scaffold(
      body: SafeArea(
        child: Column(
          children: <Widget>[
            Expanded(
              child: PageView(
                controller: _pages,
                onPageChanged: (i) => setState(() => _page = i),
                children: <Widget>[
                  _WelcomePage(onNext: _next),
                  _EnablePage(imeBridge: widget.imeBridge, onNext: _next),
                  _LanguagePage(
                    value: _language,
                    onChanged: (v) => setState(() => _language = v),
                    onNext: _next,
                  ),
                  _ThemePage(
                    value: _themeMode,
                    onChanged: (v) => setState(() => _themeMode = v),
                  ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(24, 8, 24, 24),
              child: Row(
                children: <Widget>[
                  TextButton(onPressed: _finish, child: const Text('Skip')),
                  const Spacer(),
                  FilledButton(
                    onPressed: _page == 3 ? _finish : _next,
                    child: Text(_page == 3 ? 'Get started' : 'Continue'),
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
  const _WelcomePage({required this.onNext});
  final VoidCallback onNext;

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(
      builder: (context, constraints) {
        return SingleChildScrollView(
          padding: const EdgeInsets.all(32),
          child: ConstrainedBox(
            constraints: BoxConstraints(minHeight: constraints.maxHeight - 64),
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              children: <Widget>[
                const Icon(
                  Icons.auto_awesome,
                  size: 72,
                  color: Color(0xFF8B5CF6),
                ),
                const SizedBox(height: 24),
                Text(
                  'TypeGenius AI',
                  style: Theme.of(context).textTheme.headlineMedium,
                ),
                const SizedBox(height: 12),
                const Text(
                  'A fast multilingual keyboard with an AI writing assistant '
                  'inside — powered by your own AI Key Hub.',
                  textAlign: TextAlign.center,
                ),
                const SizedBox(height: 24),
                const Wrap(
                  alignment: WrapAlignment.center,
                  spacing: 10,
                  runSpacing: 10,
                  children: <Widget>[
                    Chip(label: Text('English')),
                    Chip(label: Text('বাংলা')),
                    Chip(label: Text('हिन्दी')),
                    Chip(label: Text('AI Magic')),
                  ],
                ),
                const SizedBox(height: 36),
                const SizedBox(
                  width: 330,
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: <Widget>[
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
    return Padding(
      padding: const EdgeInsets.only(bottom: 14),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Icon(icon, size: 20),
          const SizedBox(width: 12),
          Expanded(child: Text(text)),
        ],
      ),
    );
  }
}

class _EnablePage extends StatelessWidget {
  const _EnablePage({required this.imeBridge, required this.onNext});
  final ImeBridge imeBridge;
  final VoidCallback onNext;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.all(32),
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Text(
            'Enable your keyboard',
            style: Theme.of(context).textTheme.headlineSmall,
          ),
          const SizedBox(height: 16),
          const Text(
            '1. Open Android keyboard settings and turn on "TypeGenius AI".\n'
            '2. Then pick TypeGenius AI as your keyboard.\n\n'
            'Android always asks you — TypeGenius never switches your '
            'keyboard silently.',
          ),
          const SizedBox(height: 24),
          FilledButton.icon(
            onPressed: imeBridge.openKeyboardSettings,
            icon: const Icon(Icons.keyboard),
            label: const Text('Open keyboard settings'),
          ),
          const SizedBox(height: 12),
          OutlinedButton.icon(
            onPressed: imeBridge.showKeyboardPicker,
            icon: const Icon(Icons.swap_horiz),
            label: const Text('Choose keyboard'),
          ),
        ],
      ),
    );
  }
}

class _LanguagePage extends StatelessWidget {
  const _LanguagePage({
    required this.value,
    required this.onChanged,
    required this.onNext,
  });
  final AppLanguage value;
  final ValueChanged<AppLanguage> onChanged;
  final VoidCallback onNext;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.all(32),
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Text(
            'Pick your language',
            style: Theme.of(context).textTheme.headlineSmall,
          ),
          const SizedBox(height: 16),
          RadioGroup<AppLanguage>(
            groupValue: value,
            onChanged: (v) {
              if (v != null) onChanged(v);
            },
            child: Column(
              children: <Widget>[
                for (final language in AppLanguage.values)
                  RadioListTile<AppLanguage>(
                    title: Text('${language.label} · ${language.nativeLabel}'),
                    value: language,
                  ),
              ],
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
    return Padding(
      padding: const EdgeInsets.all(32),
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Text(
            'Choose a theme',
            style: Theme.of(context).textTheme.headlineSmall,
          ),
          const SizedBox(height: 16),
          RadioGroup<ThemeMode>(
            groupValue: value,
            onChanged: (v) {
              if (v != null) onChanged(v);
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
        ],
      ),
    );
  }
}
