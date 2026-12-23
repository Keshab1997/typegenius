import 'package:material_ui/material_ui.dart';

import 'app/typegenius_app.dart';
import 'core/settings/settings_repository.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final repository = SharedPreferencesSettingsRepository();
  final settings = await repository.load();
  runApp(TypeGeniusApp(repository: repository, initialSettings: settings));
}
