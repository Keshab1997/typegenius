import 'package:material_ui/material_ui.dart';

import '../../../core/settings/settings_model.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/keyboard_preview.dart';

/// Theme-aware card that frames the core [KeyboardPreview] widget so the user
/// can see their current look right from home — switches update it live.
class KeyboardPreviewCard extends StatelessWidget {
  const KeyboardPreviewCard({
    super.key,
    required this.settings,
    this.onCustomize,
  });

  final SettingsModel settings;
  final VoidCallback? onCustomize;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Card(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.all(TgTokens.spaceMd),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Row(
              children: <Widget>[
                Expanded(
                  child: Text(
                    'Keyboard preview',
                    style: Theme.of(context).textTheme.titleSmall
                        ?.copyWith(fontWeight: FontWeight.w700),
                  ),
                ),
                if (onCustomize != null)
                  Tooltip(
                    message: 'Customize keyboard appearance',
                    child: TextButton.icon(
                      onPressed: onCustomize,
                      icon: const Icon(Icons.tune, size: 18),
                      label: const Text('Customize'),
                    ),
                  ),
              ],
            ),
            const SizedBox(height: 2),
            Text(
              'Live preview of your current theme',
              style: TextStyle(fontSize: 12, color: scheme.onSurfaceVariant),
            ),
            const SizedBox(height: TgTokens.spaceSm),
            // The preview is decorative (its keys are not interactive),
            // so expose it as a single labelled node instead of letting
            // a screen reader walk every miniature key.
            Semantics(
              container: true,
              label: 'Live keyboard preview',
              child: ExcludeSemantics(
                child: KeyboardPreview(settings: settings),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
