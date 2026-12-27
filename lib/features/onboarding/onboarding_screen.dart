import 'package:material_ui/material_ui.dart';

import '../../core/settings/settings_model.dart';
import '../../core/theme/app_theme.dart';
import '../../core/widgets/tg_components.dart';
import '../../core/widgets/keyboard_preview.dart';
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

  // Once the user picks a language/theme we never let a later parent
  // rebuild overwrite that choice; before they pick anything we follow
  // the incoming settings so Skip preserves whatever was already saved.
  bool _languageTouched = false;
  bool _themeTouched = false;

  // Guards completion: set synchronously on the first finish tap so
  // rapid repeat taps (Skip + Get started, double-taps) cannot save
  // twice. Stays set after a successful save; cleared only when the
  // save itself fails so the user can retry.
  bool _finishing = false;
  bool _saved = false;
  bool _finishFailed = false;

  @override
  void initState() {
    super.initState();
    _language = widget.settings.language;
    _themeMode = widget.settings.themeMode;
  }

  @override
  void didUpdateWidget(OnboardingScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (!_languageTouched &&
        widget.settings.language != oldWidget.settings.language) {
      _language = widget.settings.language;
    }
    if (!_themeTouched &&
        widget.settings.themeMode != oldWidget.settings.themeMode) {
      _themeMode = widget.settings.themeMode;
    }
  }

  @override
  void dispose() {
    _pages.dispose();
    super.dispose();
  }

  Future<void> _finish() async {
    if (_finishing) return;
    setState(() {
      _finishing = true;
      _finishFailed = false;
    });
    try {
      await widget.onChanged(
        widget.settings.copyWith(
          language: _language,
          themeMode: _themeMode,
          onboardingDone: true,
        ),
      );
    } catch (_) {
      if (!mounted) return;
      setState(() {
        _finishing = false;
        _finishFailed = true;
      });
      return;
    }
    if (!mounted) return;
    setState(() => _saved = true);
  }

  void _goToPage(int page) {
    final target = page.clamp(0, _pageCount - 1);
    if (target == _page || _finishing) return;
    _pages.animateToPage(
      target,
      duration: const Duration(milliseconds: 250),
      curve: Curves.easeOut,
    );
  }

  void _next() => _goToPage(_page + 1);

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
                    onChanged: (v) => setState(() {
                      _language = v;
                      _languageTouched = true;
                    }),
                  ),
                  _ThemePage(
                    value: _themeMode,
                    settings: widget.settings.copyWith(language: _language),
                    onChanged: (v) => setState(() {
                      _themeMode = v;
                      _themeTouched = true;
                    }),
                  ),
                ],
              ),
            ),
            LayoutBuilder(
              builder: (context, constraints) {
                // On narrow screens the four tappable dots plus both
                // buttons do not fit at larger text scales, so swap the
                // dots for a compact "2 / 4" page counter. Buttons keep
                // a 48px minimum touch target at every width.
                final narrow = constraints.maxWidth < 360;
                return Padding(
                  padding: EdgeInsets.fromLTRB(
                    narrow ? 12 : 20,
                    8,
                    narrow ? 12 : 20,
                    narrow ? 12 : 20,
                  ),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: <Widget>[
                      if (_finishFailed) ...<Widget>[
                        Padding(
                          padding: const EdgeInsets.only(bottom: 8),
                          child: Text(
                            "Couldn't save your choices. Try again.",
                            textAlign: TextAlign.center,
                            style: TextStyle(color: scheme.error),
                          ),
                        ),
                      ],
                      Row(
                        children: <Widget>[
                          TextButton(
                            onPressed: _finishing ? null : _finish,
                            style: TextButton.styleFrom(
                              minimumSize: const Size(48, 48),
                              padding: EdgeInsets.symmetric(
                                horizontal: narrow ? 8 : 12,
                              ),
                            ),
                            child: const Text('Skip'),
                          ),
                          Expanded(
                            child: narrow
                                ? Semantics(
                                    label: 'Page ${_page + 1} of $_pageCount',
                                    child: Text(
                                      '${_page + 1} / $_pageCount',
                                      textAlign: TextAlign.center,
                                      style: TextStyle(
                                        color: scheme.onSurfaceVariant,
                                      ),
                                    ),
                                  )
                                : Row(
                                    mainAxisAlignment: MainAxisAlignment.center,
                                    children: <Widget>[
                                      for (var i = 0; i < _pageCount; i++)
                                        _PageDot(
                                          selected: i == _page,
                                          label: 'Page ${i + 1} of $_pageCount',
                                          onTap: () => _goToPage(i),
                                        ),
                                    ],
                                  ),
                          ),
                          FilledButton(
                            onPressed: _finishing
                                ? null
                                : (_page == _pageCount - 1 ? _finish : _next),
                            style: FilledButton.styleFrom(
                              minimumSize: const Size(48, 48),
                              padding: EdgeInsets.symmetric(
                                horizontal: narrow ? 12 : 16,
                              ),
                            ),
                            child: _finishing && !_saved
                                ? Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: <Widget>[
                                      const SizedBox(
                                        width: 16,
                                        height: 16,
                                        child: CircularProgressIndicator(
                                          strokeWidth: 2,
                                        ),
                                      ),
                                      const SizedBox(width: 8),
                                      Text(
                                        _page == _pageCount - 1
                                            ? 'Get started'
                                            : 'Continue',
                                      ),
                                    ],
                                  )
                                : Text(
                                    _page == _pageCount - 1
                                        ? 'Get started'
                                        : 'Continue',
                                  ),
                          ),
                        ],
                      ),
                    ],
                  ),
                );
              },
            ),
          ],
        ),
      ),
    );
  }
}

class _PageDot extends StatelessWidget {
  const _PageDot({
    required this.selected,
    required this.label,
    required this.onTap,
  });

  final bool selected;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Semantics(
      button: true,
      selected: selected,
      label: label,
      child: Material(
        type: MaterialType.transparency,
        child: InkWell(
          onTap: onTap,
          borderRadius: BorderRadius.circular(16),
          child: SizedBox(
            width: 32,
            height: 48,
            child: Center(
              child: AnimatedContainer(
                duration: const Duration(milliseconds: 200),
                width: selected ? 20 : 6,
                height: 6,
                decoration: BoxDecoration(
                  color: selected ? scheme.primary : scheme.outlineVariant,
                  borderRadius: BorderRadius.circular(3),
                ),
              ),
            ),
          ),
        ),
      ),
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
        final compact = constraints.maxWidth < 360;
        final inset = compact ? 16.0 : 28.0;
        return SingleChildScrollView(
          padding: EdgeInsets.all(inset),
          child: ConstrainedBox(
            constraints: BoxConstraints(
              minHeight: (constraints.maxHeight - inset * 2).clamp(
                0,
                double.infinity,
              ),
            ),
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              children: <Widget>[
                TweenAnimationBuilder<double>(
                  tween: Tween(begin: 0, end: 1),
                  duration: const Duration(milliseconds: 550),
                  builder: (context, progress, child) => Opacity(
                    opacity: progress,
                    child: Transform.translate(
                      offset: Offset(0, 16 * (1 - progress)),
                      child: child,
                    ),
                  ),
                  child: TgHeroCard(
                    child: Column(
                      children: <Widget>[
                        const TgIconBadge(icon: Icons.auto_awesome, size: 72),
                        const SizedBox(height: 18),
                        Text(
                          'TypeGenius AI',
                          style: Theme.of(context).textTheme.headlineMedium
                              ?.copyWith(fontWeight: FontWeight.w700),
                        ),
                        const SizedBox(height: 10),
                        Text(
                          'Your words, every language. A smarter keyboard '
                          'with AI writing assistance at your fingertips.',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            color: scheme.onSurfaceVariant,
                            height: 1.4,
                          ),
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
                      ],
                    ),
                  ),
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
          TgIconBadge(icon: icon, color: scheme.primary),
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

  // Status is tri-state: still checking, known, or failed to check.
  // A failed check clears the last known values so the page never
  // keeps showing a stale "All set" after a resume-time refresh fails.
  bool _checking = true;
  bool _statusCheckFailed = false;
  bool _built = false;

  // Overlapping refreshes (rapid resume events, retry taps) race: only
  // the newest sequence may apply its result.
  int _refreshSeq = 0;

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
    final seq = ++_refreshSeq;
    if (_built && mounted) {
      setState(() => _checking = true);
    }
    final bool enabled;
    final bool selected;
    try {
      enabled = await widget.imeBridge.isKeyboardEnabled();
      selected = await widget.imeBridge.isKeyboardSelected();
    } catch (_) {
      if (!mounted || seq != _refreshSeq) return;
      setState(() {
        _checking = false;
        _statusCheckFailed = true;
        _enabled = false;
        _selected = false;
      });
      return;
    }
    if (!mounted || seq != _refreshSeq) return;
    setState(() {
      _checking = false;
      _statusCheckFailed = false;
      _enabled = enabled;
      _selected = selected;
    });
  }

  void _retry() {
    if (_checking) return;
    _refresh();
  }

  @override
  Widget build(BuildContext context) {
    _built = true;
    final scheme = Theme.of(context).colorScheme;
    final compact = MediaQuery.sizeOf(context).width < 360;
    return SingleChildScrollView(
      padding: EdgeInsets.all(compact ? 16 : 28),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          SizedBox(height: compact ? 16 : 40),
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
          if (_statusCheckFailed) ...<Widget>[
            _KeyboardStatusWarning(checking: _checking, onRetry: _retry),
            const SizedBox(height: 16),
          ] else if (_checking) ...<Widget>[
            Row(
              children: <Widget>[
                const SizedBox(
                  width: 16,
                  height: 16,
                  child: CircularProgressIndicator(strokeWidth: 2),
                ),
                const SizedBox(width: 8),
                Text(
                  'Checking keyboard status…',
                  style: TextStyle(color: scheme.onSurfaceVariant),
                ),
              ],
            ),
            const SizedBox(height: 16),
          ],
          if (!_statusCheckFailed && _enabled && _selected) ...<Widget>[
            const TgStatusPill(
              label: 'All set',
              color: AppPalette.success,
              icon: Icons.check_circle,
            ),
            const SizedBox(height: 16),
          ],
          _StepCard(
            step: '1',
            title: 'Turn on TypeGenius AI',
            subtitle: 'Open Android keyboard settings and enable the toggle.',
            done: !_statusCheckFailed && _enabled,
            action: FilledButton.icon(
              onPressed: widget.imeBridge.openKeyboardSettings,
              style: FilledButton.styleFrom(minimumSize: const Size(48, 48)),
              icon: const Icon(Icons.keyboard, size: 18),
              label: Text(
                !_statusCheckFailed && _enabled
                    ? 'Enabled'
                    : 'Open keyboard settings',
              ),
            ),
          ),
          const SizedBox(height: 12),
          _StepCard(
            step: '2',
            title: 'Choose TypeGenius AI',
            subtitle: 'Switch to TypeGenius AI as your active input method.',
            done: !_statusCheckFailed && _selected,
            action: OutlinedButton.icon(
              onPressed: widget.imeBridge.showKeyboardPicker,
              style: OutlinedButton.styleFrom(minimumSize: const Size(48, 48)),
              icon: const Icon(Icons.swap_horiz, size: 18),
              label: Text(
                !_statusCheckFailed && _selected
                    ? 'Selected'
                    : 'Choose keyboard',
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// Visible failure state for the IME status check: explains that the
/// status is unknown (not "off") and offers a retry instead of quietly
/// presenting the unverified values as the setup state.
class _KeyboardStatusWarning extends StatelessWidget {
  const _KeyboardStatusWarning({required this.checking, required this.onRetry});

  final bool checking;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: scheme.error.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(TgTokens.radiusLg),
        border: Border.all(color: scheme.error.withValues(alpha: 0.35)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: <Widget>[
              Icon(Icons.error_outline, color: scheme.error, size: 20),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  "Couldn't check your keyboard status.",
                  style: TextStyle(
                    color: scheme.error,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Text(
            'Your keyboard may already be on — check again before '
            'assuming setup failed.',
            style: TextStyle(color: scheme.onSurfaceVariant, height: 1.35),
          ),
          const SizedBox(height: 12),
          OutlinedButton.icon(
            onPressed: checking ? null : onRetry,
            style: OutlinedButton.styleFrom(minimumSize: const Size(48, 48)),
            icon: checking
                ? const SizedBox(
                    width: 16,
                    height: 16,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  )
                : const Icon(Icons.refresh, size: 18),
            label: Text(checking ? 'Checking…' : 'Retry'),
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
    final badgeColor = done ? AppPalette.success : scheme.primary;
    return AnimatedContainer(
      duration: const Duration(milliseconds: 250),
      decoration: BoxDecoration(
        color: done
            ? AppPalette.success.withValues(alpha: 0.08)
            : scheme.surface,
        borderRadius: BorderRadius.circular(TgTokens.radiusXl),
        border: Border.all(
          color: done ? AppPalette.success : scheme.outlineVariant,
        ),
      ),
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
    final compact = MediaQuery.sizeOf(context).width < 360;
    return SingleChildScrollView(
      padding: EdgeInsets.all(compact ? 16 : 28),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          SizedBox(height: compact ? 16 : 40),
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
          for (final language in AppLanguage.values) ...<Widget>[
            Semantics(
              button: true,
              selected: value == language,
              label:
                  '${language.label}, ${language.nativeLabel}, ${language.localeTag}',
              child: _ChoiceCard(
                selected: value == language,
                onTap: () => onChanged(language),
                child: Row(
                  children: <Widget>[
                    TgIconBadge(
                      icon: Icons.language,
                      color: value == language
                          ? scheme.primary
                          : scheme.onSurfaceVariant,
                    ),
                    const SizedBox(width: 14),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: <Widget>[
                          Text(
                            language.label,
                            style: Theme.of(context).textTheme.titleMedium,
                          ),
                          Text(
                            '${language.nativeLabel} · ${language.localeTag}',
                            style: TextStyle(color: scheme.onSurfaceVariant),
                          ),
                        ],
                      ),
                    ),
                    if (value == language)
                      Icon(Icons.check_circle, color: scheme.primary),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 10),
          ],
        ],
      ),
    );
  }
}

class _ChoiceCard extends StatelessWidget {
  const _ChoiceCard({
    required this.selected,
    required this.onTap,
    required this.child,
  });
  final bool selected;
  final VoidCallback onTap;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Material(
      color: selected ? scheme.primary.withValues(alpha: 0.08) : scheme.surface,
      borderRadius: BorderRadius.circular(TgTokens.radiusLg),
      child: InkWell(
        borderRadius: BorderRadius.circular(TgTokens.radiusLg),
        onTap: onTap,
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 220),
          constraints: const BoxConstraints(minHeight: 56),
          padding: const EdgeInsets.all(16),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(TgTokens.radiusLg),
            border: Border.all(
              color: selected ? scheme.primary : scheme.outlineVariant,
              width: selected ? 2 : 1,
            ),
          ),
          child: child,
        ),
      ),
    );
  }
}

class _ThemePage extends StatelessWidget {
  const _ThemePage({
    required this.value,
    required this.settings,
    required this.onChanged,
  });
  final ThemeMode value;
  final SettingsModel settings;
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
          for (final mode in ThemeMode.values) ...<Widget>[
            Semantics(
              button: true,
              selected: value == mode,
              label: switch (mode) {
                ThemeMode.system => 'System theme',
                ThemeMode.light => 'Light theme',
                ThemeMode.dark => 'Dark theme',
              },
              child: _ChoiceCard(
                selected: value == mode,
                onTap: () => onChanged(mode),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    Row(
                      children: <Widget>[
                        TgIconBadge(
                          icon: switch (mode) {
                            ThemeMode.system => Icons.brightness_auto,
                            ThemeMode.light => Icons.light_mode,
                            ThemeMode.dark => Icons.dark_mode,
                          },
                        ),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Text(switch (mode) {
                            ThemeMode.system => 'System',
                            ThemeMode.light => 'Light',
                            ThemeMode.dark => 'Dark',
                          }, style: Theme.of(context).textTheme.titleMedium),
                        ),
                        if (value == mode)
                          Icon(Icons.check_circle, color: scheme.primary),
                      ],
                    ),
                    const SizedBox(height: 12),
                    Semantics(
                      label: '${mode.name} keyboard preview',
                      child: KeyboardPreview(
                        settings: settings,
                        darkOverride: mode == ThemeMode.system
                            ? null
                            : mode == ThemeMode.dark,
                        scale: 0.78,
                        showSuggestionStrip: false,
                      ),
                    ),
                  ],
                ),
              ),
            ),
            const SizedBox(height: 12),
          ],
        ],
      ),
    );
  }
}
