import 'package:material_ui/material_ui.dart';

import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/tg_components.dart';
import '../../../platform/ime_bridge.dart';

/// Primary setup-journey hero for the home screen.
///
/// A three-state status card built on [TgHeroCard]:
///
/// * `not enabled`  → [ColorScheme.primary], CTA "Enable keyboard"
/// * `enabled`      → [AppPalette.warning],  CTA "Select keyboard"
/// * `active`       → [AppPalette.success],  success confirmation
///
/// The icon cross-fades through an [AnimatedSwitcher], a [TgStatusPill] sums
/// up the state, and a "1 Enable → 2 Select" stepper shows progress. Every
/// colour is pulled from the theme / [AppPalette] — no hard-coded hex.
class SetupHeroCard extends StatelessWidget {
  const SetupHeroCard({
    super.key,
    required this.enabled,
    required this.selected,
    required this.imeBridge,
  });

  final bool enabled;
  final bool selected;
  final ImeBridge imeBridge;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final dark = scheme.brightness == Brightness.dark;

    final statusColor = selected
        ? AppPalette.success
        : enabled
        ? AppPalette.warning
        : scheme.primary;

    final stateIndex = selected
        ? 2
        : enabled
        ? 1
        : 0;

    final IconData statusIcon = selected
        ? Icons.keyboard
        : enabled
        ? Icons.keyboard_outlined
        : Icons.keyboard_hide_outlined;

    final String statusLabel = selected
        ? 'Active'
        : enabled
        ? 'Enabled'
        : 'Not enabled';

    final String headline = selected
        ? 'TypeGenius AI is active'
        : enabled
        ? 'Enabled — select to use'
        : 'Keyboard not enabled yet';

    final String subline = selected
        ? 'Ready in every app on this phone'
        : '2 quick steps to switch keyboards';

    return TgHeroCard(
      gradient: AppPalette.heroGradient(statusColor, dark: dark),
      borderColor: statusColor.withValues(alpha: 0.55),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: <Widget>[
              AnimatedSwitcher(
                duration: TgTokens.durationBase,
                transitionBuilder: (child, animation) => ScaleTransition(
                  scale: CurvedAnimation(
                    parent: animation,
                    curve: TgTokens.curveStandard,
                  ),
                  child: child,
                ),
                child: Container(
                  key: ValueKey<int>(stateIndex),
                  width: 48,
                  height: 48,
                  decoration: BoxDecoration(
                    color: statusColor.withValues(alpha: 0.16),
                    border: Border.all(
                      color: statusColor.withValues(alpha: 0.45),
                      width: 1.5,
                    ),
                    borderRadius: BorderRadius.circular(TgTokens.radiusMd),
                  ),
                  child: Icon(statusIcon, color: statusColor, size: 24),
                ),
              ),
              const SizedBox(width: TgTokens.spaceMd),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: <Widget>[
                    TgStatusPill(
                      label: statusLabel,
                      color: statusColor,
                      icon: statusIcon,
                    ),
                    const SizedBox(height: TgTokens.spaceSm),
                    Text(
                      headline,
                      style: Theme.of(context).textTheme.titleMedium
                          ?.copyWith(fontWeight: FontWeight.w700),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      subline,
                      style: TextStyle(
                        fontSize: 12.5,
                        color: scheme.onSurfaceVariant,
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: TgTokens.spaceMd),
          _StepIndicator(
            enabled: enabled,
            selected: selected,
            activeColor: scheme.primary,
            successColor: AppPalette.success,
            pendingColor: scheme.onSurfaceVariant,
          ),
          const SizedBox(height: TgTokens.spaceMd),
          _CallToAction(
            enabled: enabled,
            selected: selected,
            statusColor: statusColor,
            imeBridge: imeBridge,
          ),
        ],
      ),
    );
  }
}

/// "1 Enable → 2 Select" progress stepper.
class _StepIndicator extends StatelessWidget {
  const _StepIndicator({
    required this.enabled,
    required this.selected,
    required this.activeColor,
    required this.successColor,
    required this.pendingColor,
  });

  final bool enabled;
  final bool selected;
  final Color activeColor;
  final Color successColor;
  final Color pendingColor;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: <Widget>[
        _StepDot(
          index: 1,
          label: 'Enable',
          done: enabled,
          active: !enabled && !selected,
          activeColor: activeColor,
          successColor: successColor,
          pendingColor: pendingColor,
        ),
        Expanded(
          child: Container(
            height: 2,
            margin: const EdgeInsets.symmetric(horizontal: 6),
            decoration: BoxDecoration(
              color: enabled
                  ? successColor.withValues(alpha: 0.7)
                  : pendingColor,
              borderRadius: BorderRadius.circular(2),
            ),
          ),
        ),
        _StepDot(
          index: 2,
          label: 'Select',
          done: selected,
          active: enabled && !selected,
          activeColor: activeColor,
          successColor: successColor,
          pendingColor: pendingColor,
        ),
      ],
    );
  }
}

class _StepDot extends StatelessWidget {
  const _StepDot({
    required this.index,
    required this.label,
    required this.done,
    required this.active,
    required this.activeColor,
    required this.successColor,
    required this.pendingColor,
  });

  final int index;
  final String label;
  final bool done;
  final bool active;
  final Color activeColor;
  final Color successColor;
  final Color pendingColor;

  @override
  Widget build(BuildContext context) {
    final color = done
        ? successColor
        : active
        ? activeColor
        : pendingColor;
    return Row(
      children: <Widget>[
        AnimatedContainer(
          duration: TgTokens.durationBase,
          width: 26,
          height: 26,
          decoration: BoxDecoration(
            color: done || active
                ? color.withValues(alpha: 0.16)
                : Colors.transparent,
            border: Border.all(color: color, width: 1.75),
            shape: BoxShape.circle,
          ),
          child: Center(
            child: done
                ? Icon(Icons.check, size: 15, color: color)
                : Text(
                    '$index',
                    style: TextStyle(
                      fontSize: 12,
                      fontWeight: FontWeight.w700,
                      color: color,
                    ),
                  ),
          ),
        ),
        const SizedBox(width: 6),
        Text(
          label,
          style: TextStyle(
            fontSize: 12.5,
            fontWeight: done || active ? FontWeight.w600 : FontWeight.w400,
            color: color,
          ),
        ),
      ],
    );
  }
}

/// State-dependent call to action.
class _CallToAction extends StatelessWidget {
  const _CallToAction({
    required this.enabled,
    required this.selected,
    required this.statusColor,
    required this.imeBridge,
  });

  final bool enabled;
  final bool selected;
  final Color statusColor;
  final ImeBridge imeBridge;

  @override
  Widget build(BuildContext context) {
    if (selected) {
      return Container(
        padding: const EdgeInsets.symmetric(
          horizontal: TgTokens.spaceMd,
          vertical: TgTokens.spaceSm,
        ),
        decoration: BoxDecoration(
          color: AppPalette.success.withValues(alpha: 0.12),
          borderRadius: BorderRadius.circular(TgTokens.radiusMd),
          border: Border.all(color: AppPalette.success.withValues(alpha: 0.35)),
        ),
        child: Row(
          children: <Widget>[
            const Icon(
              Icons.check_circle_rounded,
              color: AppPalette.success,
              size: 20,
            ),
            const SizedBox(width: TgTokens.spaceSm),
            Expanded(
              child: Text(
                'Active — your keyboard is ready everywhere',
                style: TextStyle(
                  fontSize: 13,
                  fontWeight: FontWeight.w600,
                  color: AppPalette.success,
                ),
              ),
            ),
            TextButton(
              onPressed: imeBridge.openKeyboardSettings,
              child: const Text('Manage'),
            ),
          ],
        ),
      );
    }

    return Row(
      children: <Widget>[
        Expanded(
          child: FilledButton(
            onPressed: enabled
                ? imeBridge.showKeyboardPicker
                : imeBridge.openKeyboardSettings,
            child: Text(enabled ? 'Select keyboard' : 'Enable keyboard'),
          ),
        ),
        const SizedBox(width: TgTokens.spaceSm),
        Expanded(
          child: OutlinedButton(
            onPressed: imeBridge.showKeyboardPicker,
            child: const Text('Select keyboard'),
          ),
        ),
      ],
    );
  }
}
