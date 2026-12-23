import 'package:material_ui/material_ui.dart';

import 'app/typegenius_app.dart';
import 'core/settings/settings_repository.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final repository = SharedPreferencesSettingsRepository();
  final settings = await repository.load();
  // Persist the effective (build-time) AI config so the native IME,
  // which reads settings_json directly, uses the same values even
  // before the user changes any setting.
  await repository.save(settings);
  runApp(TypeGeniusApp(repository: repository, initialSettings: settings));
}
