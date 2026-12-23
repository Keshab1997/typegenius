import 'package:material_ui/material_ui.dart';

import '../core/settings/settings_model.dart';
import '../core/settings/settings_repository.dart';
import '../core/theme/app_theme.dart';
import '../features/home/home_screen.dart';
import '../features/onboarding/onboarding_screen.dart';
import '../platform/ime_bridge.dart';

class TypeGeniusApp extends StatefulWidget {
  const TypeGeniusApp({
    super.key,
    required this.repository,
    this.imeBridge = const ImeBridge(),
    this.initialSettings,
  });

  final SettingsRepository repository;
  final ImeBridge imeBridge;
  final SettingsModel? initialSettings;

  @override
  State<TypeGeniusApp> createState() => _TypeGeniusAppState();
}

class _TypeGeniusAppState extends State<TypeGeniusApp> {
  SettingsModel? _settings;

  @override
  void initState() {
    super.initState();
    _settings = widget.initialSettings;
    if (_settings == null) {
      widget.repository.load().then((loaded) {
        if (mounted) setState(() => _settings = loaded);
      });
    }
  }

  Future<void> _update(SettingsModel next) async {
    setState(() => _settings = next);
    await widget.repository.save(next);
  }

  @override
  Widget build(BuildContext context) {
    final settings = _settings ?? const SettingsModel();
    final accent = Color(settings.accentColorValue);
    return MaterialApp(
      title: 'TypeGenius AI',
      debugShowCheckedModeBanner: false,
      themeMode: settings.themeMode,
      theme: buildTypeGeniusTheme(brightness: Brightness.light, accent: accent),
      darkTheme: buildTypeGeniusTheme(
        brightness: Brightness.dark,
        accent: accent,
      ),
      home: _settings == null
          ? const Scaffold(body: Center(child: CircularProgressIndicator()))
          : !settings.onboardingDone
          ? OnboardingScreen(
              settings: settings,
              onChanged: _update,
              imeBridge: widget.imeBridge,
            )
          : HomeScreen(
              settings: settings,
              onChanged: _update,
              imeBridge: widget.imeBridge,
            ),
    );
  }
}
