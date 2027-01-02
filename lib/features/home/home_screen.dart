import 'package:material_ui/material_ui.dart';

import '../../core/settings/settings_model.dart';
import '../../core/theme/app_theme.dart';
import '../../core/widgets/tg_components.dart';
import '../../platform/ime_bridge.dart';
import '../settings/settings_screen.dart';
import 'widgets/dashboard_grid.dart';
import 'widgets/keyboard_preview_card.dart';
import 'widgets/quick_nav_grid.dart';
import 'widgets/quick_settings_card.dart';
import 'widgets/sandbox_card.dart';
import 'widgets/setup_hero_card.dart';

/// Home screen — the app's landing surface.
///
/// Composition, top to bottom:
///  1. [SetupHeroCard] — the keyboard setup journey (checking / not
///     enabled / enabled / active, plus an explicit status-failed state).
///  2. [SandboxCard]   — "Try your keyboard" playground.
///  3. [DashboardGrid] — at-a-glance stat tiles.
///  4. [QuickSettingsCard] — haptics / sound / number row / AI settings.
///  5. [KeyboardPreviewCard] — live miniature of the current theme.
///  6. [QuickNavGrid]  — shortcuts into the settings sub-pages.
///
/// The IME status read is failure-safe: until a read succeeds the hero
/// shows a neutral checking state, and a failed read drops to an
/// explicit unknown state — never a stale or guessed "active".
class HomeScreen extends StatefulWidget {
  const HomeScreen({
    super.key,
    required this.settings,
    required this.onChanged,
    required this.imeBridge,
    this.onReload,
  });

  final SettingsModel settings;
  final Future<void> Function(SettingsModel) onChanged;
  final ImeBridge imeBridge;
  final Future<void> Function()? onReload;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  final TextEditingController _sandboxController = TextEditingController();
  bool _enabled = false;
  bool _selected = false;
  // True only after a status read has actually succeeded. The hero
  // renders a neutral checking/unknown card while this (or a failed
  // read) is in effect, so it can never flash a false "not enabled"
  // or keep showing a stale "active".
  bool _statusKnown = false;
  bool _statusFailed = false;
  int _refreshGeneration = 0;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _refreshStatus();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _sandboxController.dispose();
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _refreshStatus();
    }
  }

  /// Re-reads the IME status from the platform bridge.
  ///
  /// A generation counter guards against out-of-order completions when
  /// a lifecycle resume, a pull-to-refresh and a return from Settings
  /// race each other — only the newest refresh may update the UI. Any
  /// throw from the bridge lands in the hero's unknown/error state
  /// with the cached flags cleared.
  Future<void> _refreshStatus() async {
    final generation = ++_refreshGeneration;
    try {
      final enabled = await widget.imeBridge.isKeyboardEnabled();
      final selected = await widget.imeBridge.isKeyboardSelected();
      if (!mounted || generation != _refreshGeneration) return;
      setState(() {
        _enabled = enabled;
        // A keyboard cannot be the selected IME unless it is enabled,
        // so an inconsistent native read never surfaces as "active".
        _selected = enabled && selected;
        _statusKnown = true;
        _statusFailed = false;
      });
    } catch (_) {
      if (!mounted || generation != _refreshGeneration) return;
      setState(() {
        _enabled = false;
        _selected = false;
        _statusKnown = false;
        _statusFailed = true;
      });
    }
  }

  /// Reload-then-refresh path (pull-to-refresh, returning from
  /// Settings): a failed settings reload is swallowed here so it can
  /// neither skip the status refresh nor fail the refresh future —
  /// [_refreshStatus] surfaces its own failure state in the hero.
  Future<void> _reloadAndRefreshStatus() async {
    try {
      await widget.onReload?.call();
    } catch (_) {
      // Fall through: the status refresh below is the source of truth
      // for the setup hero, and it handles its own errors.
    }
    await _refreshStatus();
  }

  /// Persists a language picked on the home sandbox through the same
  /// settings callback the rest of the home screen uses.
  void _changeSandboxLanguage(AppLanguage language) {
    widget.onChanged(widget.settings.copyWith(language: language));
  }

  Future<void> _openSettings([SettingsPage? page]) async {
    await Navigator.of(context).push<void>(
      MaterialPageRoute<void>(
        builder: (_) => SettingsScreen(
          settings: widget.settings,
          onChanged: widget.onChanged,
          imeBridge: widget.imeBridge,
          initialPage: page ?? SettingsPage.root,
        ),
      ),
    );
    if (!mounted) return;
    await _reloadAndRefreshStatus();
  }

  @override
  Widget build(BuildContext context) {
    final settings = widget.settings;

    return Scaffold(
      appBar: AppBar(
        title: const Text(
          'TypeGenius AI',
          style: TextStyle(fontWeight: FontWeight.w700),
        ),
        actions: <Widget>[
          IconButton(
            icon: const Icon(Icons.settings),
            tooltip: 'Settings',
            // Explicit 48px target: IconButton's default 40px visual box is
            // below the 44px accessibility minimum.
            constraints: const BoxConstraints(minWidth: 48, minHeight: 48),
            onPressed: () => _openSettings(),
          ),
        ],
      ),
      body: Center(
        child: ConstrainedBox(
          // Cap the reading width on tablets/foldables so dashboard
          // rows and the setup hero keep a sane measure; phones (the
          // default case) are unaffected.
          constraints: const BoxConstraints(maxWidth: 640),
          child: RefreshIndicator(
            onRefresh: _reloadAndRefreshStatus,
            child: ListView(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(
                TgTokens.spaceLg,
                TgTokens.spaceSm,
                TgTokens.spaceLg,
                TgTokens.spaceXxl,
              ),
              children: <Widget>[
                SetupHeroCard(
                  enabled: _enabled,
                  selected: _selected,
                  imeBridge: widget.imeBridge,
                  statusKnown: _statusKnown,
                  statusFailed: _statusFailed,
                  onRetry: _refreshStatus,
                ),
                const SizedBox(height: TgTokens.spaceMd),
                SandboxCard(
                  controller: _sandboxController,
                  language: settings.language,
                  onLanguageChanged: _changeSandboxLanguage,
                ),
                const SizedBox(height: TgTokens.spaceXl),
                DashboardGrid(settings: settings),
                const SizedBox(height: TgTokens.spaceXl),
                const TgSectionHeader(
                  'Quick settings',
                  padding: EdgeInsets.fromLTRB(0, 0, 0, TgTokens.spaceSm),
                ),
                QuickSettingsCard(
                  settings: settings,
                  onChanged: widget.onChanged,
                  onOpenAi: () => _openSettings(SettingsPage.ai),
                ),
                const SizedBox(height: TgTokens.spaceXl),
                const TgSectionHeader(
                  'Your theme',
                  padding: EdgeInsets.fromLTRB(0, 0, 0, TgTokens.spaceSm),
                ),
                KeyboardPreviewCard(
                  settings: settings,
                  onCustomize: () => _openSettings(SettingsPage.appearance),
                ),
                const SizedBox(height: TgTokens.spaceXl),
                const TgSectionHeader(
                  'Explore',
                  padding: EdgeInsets.fromLTRB(0, 0, 0, TgTokens.spaceSm),
                ),
                QuickNavGrid(onOpen: _openSettings),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
