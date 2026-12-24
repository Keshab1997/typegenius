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
///  1. [SetupHeroCard] — the 3-state keyboard setup journey.
///  2. [SandboxCard]   — "Try your keyboard" playground.
///  3. [DashboardGrid] — at-a-glance stat tiles.
///  4. [QuickSettingsCard] — haptics / sound / number row / AI settings.
///  5. [KeyboardPreviewCard] — live miniature of the current theme.
///  6. [QuickNavGrid]  — shortcuts into the settings sub-pages.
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

  Future<void> _refreshStatus() async {
    final enabled = await widget.imeBridge.isKeyboardEnabled();
    final selected = await widget.imeBridge.isKeyboardSelected();
    if (!mounted) return;
    setState(() {
      _enabled = enabled;
      _selected = selected;
    });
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
    await widget.onReload?.call();
    await _refreshStatus();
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
      body: RefreshIndicator(
        onRefresh: () async {
          await widget.onReload?.call();
          await _refreshStatus();
        },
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
            ),
            const SizedBox(height: TgTokens.spaceMd),
            SandboxCard(controller: _sandboxController),
            const SizedBox(height: TgTokens.spaceXl),
            const TgSectionHeader('Dashboard'),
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
    );
  }
}
