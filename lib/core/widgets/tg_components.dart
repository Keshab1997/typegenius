import 'package:material_ui/material_ui.dart';

import '../theme/app_theme.dart';

/// ---------------------------------------------------------------------------
/// TypeGenius shared UI kit (`tg_components.dart`).
///
/// Captain-owned design system: feature screens compose these building
/// blocks instead of re-styling raw Material widgets, so every surface keeps
/// the same rhythm, radius and colour logic in light, dark and AMOLED.
/// ---------------------------------------------------------------------------

/// Small caps section label, optionally with a trailing action.
///
/// ```dart
/// const TgSectionHeader('Keyboard')
/// TgSectionHeader('Recent', trailing: TextButton(...))
/// ```
class TgSectionHeader extends StatelessWidget {
  const TgSectionHeader(
    this.label, {
    super.key,
    this.padding = const EdgeInsets.fromLTRB(4, 20, 4, 8),
    this.trailing,
  });

  final String label;
  final EdgeInsetsGeometry padding;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final text = Text(
      label.toUpperCase(),
      style: Theme.of(context).textTheme.labelMedium
          ?.copyWith(color: scheme.primary),
    );
    return Padding(
      padding: padding,
      child: trailing == null
          ? text
          : Row(
              children: <Widget>[
                Expanded(child: text),
                trailing!,
              ],
            ),
    );
  }
}

/// Rounded, softly tinted icon container used across settings and cards.
class TgIconBadge extends StatelessWidget {
  const TgIconBadge({
    super.key,
    required this.icon,
    this.color,
    this.size = 40,
  });

  final IconData icon;

  /// Defaults to the theme's primary colour.
  final Color? color;
  final double size;

  @override
  Widget build(BuildContext context) {
    final effective = color ?? Theme.of(context).colorScheme.primary;
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        color: effective.withValues(alpha: 0.14),
        borderRadius: BorderRadius.circular(size * 0.32),
        border: Border.all(color: effective.withValues(alpha: 0.22)),
      ),
      child: Icon(icon, color: effective, size: size * 0.52),
    );
  }
}

/// A single settings row: icon badge + title + subtitle + trailing.
///
/// When [onTap] is provided and no explicit [trailing] is given, a chevron is
/// shown automatically. Set [danger] for destructive rows (error colour).
class TgSettingsTile extends StatelessWidget {
  const TgSettingsTile({
    super.key,
    required this.icon,
    required this.title,
    this.subtitle,
    this.iconColor,
    this.trailing,
    this.onTap,
    this.danger = false,
  });

  final IconData icon;
  final String title;
  final String? subtitle;
  final Color? iconColor;
  final Widget? trailing;
  final VoidCallback? onTap;
  final bool danger;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final effectiveIconColor = danger
        ? scheme.error
        : iconColor ?? scheme.primary;
    return ListTile(
      leading: TgIconBadge(icon: icon, color: effectiveIconColor),
      title: Text(
        title,
        style: TextStyle(
          fontWeight: FontWeight.w500,
          color: danger ? scheme.error : null,
        ),
      ),
      subtitle: subtitle == null
          ? null
          : Text(subtitle!, maxLines: 1, overflow: TextOverflow.ellipsis),
      trailing:
          trailing ??
          (onTap != null ? const Icon(Icons.chevron_right, size: 22) : null),
      onTap: onTap,
    );
  }
}

/// Grouped settings container: one card, hairline dividers between children.
class TgSettingsGroup extends StatelessWidget {
  const TgSettingsGroup({
    super.key,
    required this.children,
    this.margin = EdgeInsets.zero,
  });

  final List<Widget> children;
  final EdgeInsetsGeometry margin;

  @override
  Widget build(BuildContext context) {
    return Card(
      margin: margin,
      child: Column(
        children: <Widget>[
          for (var i = 0; i < children.length; i++) ...<Widget>[
            if (i > 0) const Divider(height: 1, indent: 68, endIndent: 16),
            children[i],
          ],
        ],
      ),
    );
  }
}

/// Compact coloured status pill — a dot (or icon) plus a short label.
class TgStatusPill extends StatelessWidget {
  const TgStatusPill({
    super.key,
    required this.label,
    required this.color,
    this.icon,
  });

  final String label;
  final Color color;
  final IconData? icon;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.12),
        borderRadius: BorderRadius.circular(999),
        border: Border.all(color: color.withValues(alpha: 0.30)),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: <Widget>[
          if (icon != null)
            Icon(icon, size: 13, color: color)
          else
            Container(
              width: 7,
              height: 7,
              decoration: BoxDecoration(color: color, shape: BoxShape.circle),
            ),
          const SizedBox(width: 6),
          Text(
            label,
            style: TextStyle(
              fontSize: 11.5,
              fontWeight: FontWeight.w700,
              letterSpacing: 0.2,
              color: color,
            ),
          ),
        ],
      ),
    );
  }
}

/// Hero container with the accent-tinted gradient used for the primary card
/// on a screen (setup status, welcome, feature highlights).
class TgHeroCard extends StatelessWidget {
  const TgHeroCard({
    super.key,
    required this.child,
    this.gradient,
    this.padding = const EdgeInsets.all(18),
    this.borderColor,
    this.radius = TgTokens.radiusXl,
  });

  final Widget child;

  /// Defaults to [AppPalette.heroGradient] around the theme's primary colour.
  final Gradient? gradient;
  final EdgeInsetsGeometry padding;
  final Color? borderColor;
  final double radius;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final dark = theme.brightness == Brightness.dark;
    final accent = theme.colorScheme.primary;
    return Container(
      decoration: BoxDecoration(
        gradient: gradient ?? AppPalette.heroGradient(accent, dark: dark),
        borderRadius: BorderRadius.circular(radius),
        border: Border.all(
          color: borderColor ?? accent.withValues(alpha: dark ? 0.30 : 0.24),
        ),
      ),
      padding: padding,
      child: child,
    );
  }
}
