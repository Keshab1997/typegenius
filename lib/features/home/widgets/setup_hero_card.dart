import 'package:material_ui/material_ui.dart';

import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/tg_components.dart';
import '../../../platform/ime_bridge.dart';

/// Primary setup-journey hero for the home screen.
///
/// A status card built on [TgHeroCard] with exactly one unambiguous
/// next action per state:
///
/// * checking / failed to read ([statusKnown] false) → neutral card,
///   no setup CTA (only Retry, when a failure is known)
/// * `not enabled`  → [ColorScheme.primary], CTA "Enable keyboard"
/// * `enabled`      → [AppPalette.warning],  CTA "Select keyboard"
/// * `active`       → [AppPalette.success],  success confirmation
///
/// [enabled]/[selected] are only honoured once [statusKnown] is true,
/// and "active" additionally requires enabled — an unknown, failed or
/// inconsistent status read can therefore never render as active. The
/// icon cross-fades through an [AnimatedSwitcher], a [TgStatusPill]
/// sums up the state (also announced as a live region), and a
/// "1 Enable → 2 Select" stepper shows progress. Every colour is
/// pulled from the theme / [AppPalette] — no hard-coded hex.
class SetupHeroCard extends StatelessWidget {
  const SetupHeroCard({
    super.key,
    required this.enabled,
    required this.selected,
    required this.imeBridge,
    this.statusKnown = true,
    this.statusFailed = false,
    this.onRetry,
  });

  final bool enabled;
  final bool selected;
  final ImeBridge imeBridge;

  /// Whether [enabled]/[selected] come from a completed platform read.
  /// Defaults to true so direct constructions keep their old meaning.
  final bool statusKnown;

  /// Whether the last status read failed. Only rendered via the
  /// unknown-state card when [statusKnown] is also false.
  final bool statusFailed;

  /// Re-runs the status read; the only action offered on failure.
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final dark = scheme.brightness == Brightness.dark;

    // Unknown/failed reads collapse to a neutral card: the raw flags
    // are ignored until a read has actually succeeded, and "active"
    // additionally requires enabled.
    final effectiveEnabled = statusKnown && enabled;
    final effectiveSelected = statusKnown && enabled && selected;
    final unknown = !statusKnown && !statusFailed;
    final failed = !statusKnown && statusFailed;

    final statusColor = failed
        ? scheme.error
        : unknown
        ? scheme.onSurfaceVariant
        : effectiveSelected
        ? AppPalette.success
        : effectiveEnabled
        ? AppPalette.warning
        : scheme.primary;

    final stateIndex = effectiveSelected
        ? 2
        : effectiveEnabled
        ? 1
        : 0;

    final IconData statusIcon = failed
        ? Icons.error_outline
        : unknown
        ? Icons.hourglass_empty
        : effectiveSelected
        ? Icons.keyboard
        : effectiveEnabled
        ? Icons.keyboard_outlined
        : Icons.keyboard_hide_outlined;

    final String statusLabel = failed
        ? 'Status unknown'
        : unknown
        ? 'Checking'
        : effectiveSelected
        ? 'Active'
        : effectiveEnabled
        ? 'Enabled'
        : 'Not enabled';

    final String headline = failed
        ? 'Could not check keyboard status'
        : unknown
        ? 'Checking keyboard status…'
        : effectiveSelected
        ? 'TypeGenius AI is active'
        : effectiveEnabled
        ? 'Enabled — select to use'
        : 'Keyboard not enabled yet';

    final String subline = failed
        ? 'Your keyboard has not been changed. Tap Retry to check again.'
        : unknown
        ? 'One moment — reading this device’s keyboard settings'
        : effectiveSelected
        ? 'Ready in every app on this phone'
        : effectiveEnabled
        ? 'Step 2 of 2: choose TypeGenius AI as your active keyboard'
        : 'Step 1 of 2: allow TypeGenius AI in system keyboard settings';

    final String statusSummary =
        'Keyboard status: ${statusLabel.toLowerCase()}. '
        '$headline. $subline';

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
                    Semantics(
                      container: true,
                      liveRegion: true,
                      label: statusSummary,
                      child: ExcludeSemantics(
                        child: TgStatusPill(
                          label: statusLabel,
                          color: statusColor,
                          icon: statusIcon,
                        ),
                      ),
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
            enabled: effectiveEnabled,
            selected: effectiveSelected,
            indeterminate: unknown || failed,
            activeColor: scheme.primary,
            successColor: AppPalette.success,
            pendingColor: scheme.onSurfaceVariant,
          ),
          const SizedBox(height: TgTokens.spaceMd),
          _CallToAction(
            enabled: effectiveEnabled,
            selected: effectiveSelected,
            statusKnown: statusKnown,
            statusFailed: statusFailed,
            onRetry: onRetry,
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
    this.indeterminate = false,
    required this.activeColor,
    required this.successColor,
    required this.pendingColor,
  });

  final bool enabled;
  final bool selected;

  /// True while the status is unknown/failed: neither step is current
  /// or done, so the stepper never implies a step was reached.
  final bool indeterminate;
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
          active: !indeterminate && !enabled && !selected,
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
    final stepState = done
        ? 'completed'
        : active
        ? 'current step'
        : 'upcoming';
    return Semantics(
      container: true,
      label: 'Step $index of 2: $label, $stepState',
      child: ExcludeSemantics(
        child: Row(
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
        ),
      ),
    );
  }
}

/// State-dependent call to action: exactly one primary action per
/// state, so the next step is never ambiguous.
class _CallToAction extends StatelessWidget {
  const _CallToAction({
    required this.enabled,
    required this.selected,
    required this.statusKnown,
    required this.statusFailed,
    required this.onRetry,
    required this.imeBridge,
  });

  final bool enabled;
  final bool selected;
  final bool statusKnown;
  final bool statusFailed;
  final VoidCallback? onRetry;
  final ImeBridge imeBridge;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;

    if (!statusKnown && statusFailed) {
      return Row(
        children: <Widget>[
          Expanded(
            child: FilledButton.icon(
              onPressed: onRetry,
              icon: const Icon(Icons.refresh),
              label: const Text('Retry'),
            ),
          ),
        ],
      );
    }

    if (!statusKnown) {
      return Row(
        children: <Widget>[
          Icon(Icons.hourglass_empty, color: scheme.onSurfaceVariant, size: 18),
          const SizedBox(width: TgTokens.spaceSm),
          Expanded(
            child: Text(
              'Checking keyboard status…',
              style: TextStyle(color: scheme.onSurfaceVariant),
            ),
          ),
        ],
      );
    }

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

    // Single full-width primary action: "Enable" when the IME is off,
    // "Select" once it is on. There is deliberately no second button
    // repeating (or pre-empting) this step.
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
      ],
    );
  }
}
