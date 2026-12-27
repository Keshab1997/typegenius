import 'package:material_ui/material_ui.dart';

import '../../../core/theme/app_theme.dart';

/// "Try your keyboard" sandbox card.
///
/// A single [TextField] (shared [TextEditingController]) with a focus highlight
/// ring and the same sample chips from the previous design. Tapping a chip
/// drops its text into the field so the user can preview typing behaviour
/// without leaving the app.
class SandboxCard extends StatefulWidget {
  const SandboxCard({super.key, required this.controller});

  final TextEditingController controller;

  @override
  State<SandboxCard> createState() => _SandboxCardState();
}

class _SandboxCardState extends State<SandboxCard> {
  final FocusNode _focus = FocusNode();

  static const List<String> _samples = <String>[
    '25*4=',
    'today',
    'ami bhalo achi',
    'namaste',
  ];

  @override
  void initState() {
    super.initState();
    _focus.addListener(_onFocusChange);
  }

  @override
  void dispose() {
    _focus.removeListener(_onFocusChange);
    // The controller is owned by the home screen — do not dispose it here.
    super.dispose();
  }

  void _onFocusChange() => setState(() {});

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final focused = _focus.hasFocus;

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(TgTokens.spaceMd),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Text(
              'Try your keyboard',
              style: Theme.of(context).textTheme.titleSmall
                  ?.copyWith(fontWeight: FontWeight.w700),
            ),
            const SizedBox(height: 2),
            Text(
              'Tap a chip or type to preview your keyboard',
              style: TextStyle(fontSize: 12, color: scheme.onSurfaceVariant),
            ),
            const SizedBox(height: TgTokens.spaceSm),
            AnimatedContainer(
              duration: TgTokens.durationFast,
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(TgTokens.radiusMd),
                border: Border.all(
                  // Keep the field boundary visible unfocused too, so
                  // the tap target is discoverable without relying on
                  // the hint text alone.
                  color: focused
                      ? scheme.primary
                      : scheme.outlineVariant.withValues(alpha: 0.5),
                  width: 2,
                ),
              ),
              child: TextField(
                controller: widget.controller,
                focusNode: _focus,
                maxLines: 2,
                minLines: 1,
                decoration: InputDecoration(
                  hintText: 'Tap here to test typing, Bangla/Hindi or AI…',
                  prefixIcon: Icon(
                    Icons.edit_outlined,
                    color: focused ? scheme.primary : scheme.onSurfaceVariant,
                  ),
                  isDense: true,
                  border: InputBorder.none,
                  enabledBorder: InputBorder.none,
                  focusedBorder: InputBorder.none,
                  contentPadding: const EdgeInsets.symmetric(
                    horizontal: TgTokens.spaceMd,
                    vertical: TgTokens.spaceSm,
                  ),
                ),
              ),
            ),
            const SizedBox(height: TgTokens.spaceSm),
            Wrap(
              spacing: TgTokens.spaceSm,
              runSpacing: TgTokens.spaceSm,
              children: <Widget>[
                for (final sample in _samples)
                  ActionChip(
                    // No compact density and generous label padding: the
                    // chip's own ink target keeps the 44px minimum without
                    // changing its compact look.
                    materialTapTargetSize: MaterialTapTargetSize.padded,
                    padding: const EdgeInsets.symmetric(
                      horizontal: TgTokens.spaceSm,
                      vertical: TgTokens.spaceMd + 3,
                    ),
                    avatar: Icon(
                      Icons.flash_on_outlined,
                      size: 15,
                      color: scheme.primary,
                    ),
                    label: Text(sample, style: const TextStyle(fontSize: 12)),
                    tooltip: 'Insert "$sample"',
                    onPressed: () {
                      widget.controller
                        ..text = sample
                        ..selection = TextSelection.collapsed(
                          offset: sample.length,
                        );
                      if (!_focus.hasFocus) _focus.requestFocus();
                    },
                  ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
