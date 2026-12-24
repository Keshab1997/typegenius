import 'package:material_ui/material_ui.dart';

/// Cohesive TypeGenius AI palette aligned with the native Gboard-grade IME.
///
/// Single source of truth for app-side colour tokens. Feature screens must
/// pull colours from here (or from `Theme.of(context).colorScheme`) instead
/// of hard-coding hex values, so light/dark/AMOLED stay in lock-step with
/// the Kotlin `KeyboardTheme` presets.
abstract final class AppPalette {
  // Dark surfaces.
  static const Color darkBackground = Color(0xFF141518);
  static const Color darkSurface = Color(0xFF202124);
  static const Color darkSurfaceElevated = Color(0xFF2A2C30);
  static const Color darkKey = Color(0xFF3C4043);
  static const Color darkBorder = Color(0xFF2F3238);
  static const Color darkText = Colors.white;
  static const Color darkSecondaryText = Color(0xFF9AA0A6);

  // AMOLED (true black) surfaces — mirrors KeyboardTheme's amoled preset.
  static const Color amoledBackground = Colors.black;
  static const Color amoledSurface = Color(0xFF0B0B0D);
  static const Color amoledSurfaceElevated = Color(0xFF18181B);
  static const Color amoledBorder = Color(0xFF232327);

  // Light surfaces.
  static const Color lightBackground = Color(0xFFF3F4F7);
  static const Color lightSurface = Colors.white;
  static const Color lightSurfaceElevated = Color(0xFFEDEFF3);
  static const Color lightKey = Color(0xFFE5E7EB);
  static const Color lightBorder = Color(0xFFE2E5EC);
  static const Color lightText = Color(0xFF202124);
  static const Color lightSecondaryText = Color(0xFF5F6368);

  // Brand + semantic accents (shared with the IME's preset accents).
  static const Color accent = Color(0xFF8B5CF6);
  static const Color secondaryAccent = Color(0xFF38BDF8);
  static const Color success = Color(0xFF10B981);
  static const Color warning = Color(0xFFF59E0B);
  static const Color danger = Color(0xFFF43F5E);

  /// Preset accents — the app-side twin of `KeyboardTheme.palette()`'s
  /// ocean / forest / sunset overrides in Kotlin. Keep the two in sync.
  static const Color oceanAccent = Color(0xFF0EA5E9);
  static const Color forestAccent = Color(0xFF10B981);
  static const Color sunsetAccent = Color(0xFFF43F5E);

  /// Hero gradient built around the active accent colour.
  static LinearGradient heroGradient(Color accent, {bool dark = true}) {
    return LinearGradient(
      begin: Alignment.topLeft,
      end: Alignment.bottomRight,
      colors: <Color>[
        accent.withValues(alpha: dark ? 0.26 : 0.16),
        accent.withValues(alpha: dark ? 0.10 : 0.06),
      ],
    );
  }
}

/// Spacing, radius and motion tokens. Use these instead of magic numbers so
/// every screen breathes and moves the same way.
abstract final class TgTokens {
  // Spacing scale (logical pixels).
  static const double spaceXs = 4;
  static const double spaceSm = 8;
  static const double spaceMd = 12;
  static const double spaceLg = 16;
  static const double spaceXl = 20;
  static const double spaceXxl = 24;

  // Corner radii.
  static const double radiusSm = 10;
  static const double radiusMd = 14;
  static const double radiusLg = 18;
  static const double radiusXl = 22;

  // Motion.
  static const Duration durationFast = Duration(milliseconds: 150);
  static const Duration durationBase = Duration(milliseconds: 250);
  static const Duration durationSlow = Duration(milliseconds: 400);
  static const Curve curveStandard = Curves.easeOutCubic;

  /// Minimum tappable target (Material accessibility guidance).
  static const double minTapTarget = 44;
}

ThemeData buildTypeGeniusTheme({
  required Brightness brightness,
  required Color accent,
  List<String>? fontFamilyFallback,
  bool amoled = false,
}) {
  final dark = brightness == Brightness.dark;
  final useAmoled = dark && amoled;
  final surface = useAmoled
      ? AppPalette.amoledSurface
      : dark
      ? AppPalette.darkSurface
      : AppPalette.lightSurface;
  final background = useAmoled
      ? AppPalette.amoledBackground
      : dark
      ? AppPalette.darkBackground
      : AppPalette.lightBackground;
  final elevated = useAmoled
      ? AppPalette.amoledSurfaceElevated
      : dark
      ? AppPalette.darkSurfaceElevated
      : AppPalette.lightSurfaceElevated;
  final border = useAmoled
      ? AppPalette.amoledBorder
      : dark
      ? AppPalette.darkBorder
      : AppPalette.lightBorder;
  final text = dark ? AppPalette.darkText : AppPalette.lightText;
  final secondaryText = dark
      ? AppPalette.darkSecondaryText
      : AppPalette.lightSecondaryText;

  final scheme = ColorScheme.fromSeed(
    seedColor: accent,
    brightness: brightness,
    primary: accent,
    onPrimary: Colors.white,
    secondary: AppPalette.secondaryAccent,
    surface: surface,
    onSurface: text,
    onSurfaceVariant: secondaryText,
    outlineVariant: border,
    error: AppPalette.danger,
  );

  // Typography: tightened tracking on titles, calmer body copy, and a small
  // caps label style that section headers across the app share.
  final rawTextTheme = ThemeData(brightness: brightness).textTheme
      .apply(bodyColor: text, displayColor: text);
  final textTheme = rawTextTheme.copyWith(
    headlineMedium: rawTextTheme.headlineMedium?.copyWith(
      fontWeight: FontWeight.w700,
      letterSpacing: -0.5,
    ),
    headlineSmall: rawTextTheme.headlineSmall?.copyWith(
      fontWeight: FontWeight.w700,
      letterSpacing: -0.25,
    ),
    titleLarge: rawTextTheme.titleLarge?.copyWith(
      fontSize: 20,
      fontWeight: FontWeight.w700,
      letterSpacing: -0.3,
    ),
    titleMedium: rawTextTheme.titleMedium?.copyWith(
      fontSize: 16,
      fontWeight: FontWeight.w600,
      letterSpacing: -0.1,
    ),
    titleSmall: rawTextTheme.titleSmall?.copyWith(
      fontSize: 14,
      fontWeight: FontWeight.w600,
    ),
    bodyLarge: rawTextTheme.bodyLarge?.copyWith(fontSize: 15.5, height: 1.4),
    bodyMedium: rawTextTheme.bodyMedium?.copyWith(fontSize: 14, height: 1.35),
    bodySmall: rawTextTheme.bodySmall?.copyWith(fontSize: 12.5, height: 1.3),
    labelLarge: rawTextTheme.labelLarge?.copyWith(
      fontSize: 14,
      fontWeight: FontWeight.w600,
    ),
    labelMedium: rawTextTheme.labelMedium?.copyWith(
      fontSize: 11.5,
      fontWeight: FontWeight.w700,
      letterSpacing: 0.8,
    ),
  );

  final roundedMd = RoundedRectangleBorder(
    borderRadius: BorderRadius.circular(TgTokens.radiusMd),
  );

  return ThemeData(
    useMaterial3: true,
    fontFamilyFallback: fontFamilyFallback,
    iconTheme: IconThemeData(color: accent),
    colorScheme: scheme,
    scaffoldBackgroundColor: background,
    canvasColor: background,
    cardColor: surface,
    dividerColor: border,
    splashFactory: InkSparkle.splashFactory,
    textTheme: textTheme,
    primaryTextTheme: textTheme,
    cardTheme: CardThemeData(
      color: surface,
      elevation: 0,
      margin: EdgeInsets.zero,
      surfaceTintColor: Colors.transparent,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(TgTokens.radiusLg),
        side: BorderSide(color: border),
      ),
    ),
    dialogTheme: DialogThemeData(
      backgroundColor: dark ? AppPalette.darkSurface : AppPalette.lightSurface,
      surfaceTintColor: Colors.transparent,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(24)),
    ),
    snackBarTheme: SnackBarThemeData(
      behavior: SnackBarBehavior.floating,
      backgroundColor: elevated,
      contentTextStyle: TextStyle(
        color: text,
        fontSize: 13.5,
        fontWeight: FontWeight.w500,
      ),
      shape: roundedMd,
      elevation: 2,
    ),
    dividerTheme: DividerThemeData(color: border, thickness: 1, space: 1),
    listTileTheme: ListTileThemeData(
      iconColor: secondaryText,
      shape: roundedMd,
      contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 2),
    ),
    switchTheme: SwitchThemeData(
      thumbColor: WidgetStateProperty.resolveWith(
        (states) => states.contains(WidgetState.selected)
            ? Colors.white
            : secondaryText,
      ),
      trackColor: WidgetStateProperty.resolveWith(
        (states) => states.contains(WidgetState.selected) ? accent : elevated,
      ),
      trackOutlineColor: WidgetStateProperty.resolveWith(
        (states) =>
            states.contains(WidgetState.selected) ? Colors.transparent : border,
      ),
    ),
    sliderTheme: SliderThemeData(
      trackHeight: 4,
      activeTrackColor: accent,
      inactiveTrackColor: elevated,
      thumbColor: accent,
      overlayColor: accent.withValues(alpha: 0.14),
      valueIndicatorColor: accent,
    ),
    segmentedButtonTheme: SegmentedButtonThemeData(
      style: SegmentedButton.styleFrom(
        selectedBackgroundColor: accent.withValues(alpha: 0.16),
        selectedForegroundColor: accent,
        side: BorderSide(color: border),
        shape: roundedMd,
      ),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        minimumSize: const Size(0, TgTokens.minTapTarget),
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
        textStyle: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
        shape: roundedMd,
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        minimumSize: const Size(0, TgTokens.minTapTarget),
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
        foregroundColor: text,
        side: BorderSide(color: border),
        textStyle: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
        shape: roundedMd,
      ),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(
        minimumSize: const Size(0, 40),
        textStyle: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
        shape: roundedMd,
      ),
    ),
    iconButtonTheme: IconButtonThemeData(
      style: IconButton.styleFrom(minimumSize: const Size(40, 40)),
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: elevated,
      hintStyle: TextStyle(color: secondaryText),
      border: OutlineInputBorder(
        borderRadius: BorderRadius.circular(TgTokens.radiusMd),
        borderSide: BorderSide(color: border),
      ),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(TgTokens.radiusMd),
        borderSide: BorderSide(color: border),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(TgTokens.radiusMd),
        borderSide: BorderSide(color: accent, width: 1.5),
      ),
    ),
    chipTheme: ChipThemeData(
      backgroundColor: elevated,
      selectedColor: accent.withValues(alpha: 0.18),
      labelStyle: TextStyle(
        fontSize: 12.5,
        fontWeight: FontWeight.w500,
        color: text,
      ),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(TgTokens.radiusSm),
      ),
      side: BorderSide(color: border),
    ),
    appBarTheme: AppBarTheme(
      backgroundColor: background,
      foregroundColor: text,
      elevation: 0,
      scrolledUnderElevation: 0,
      centerTitle: false,
      titleSpacing: 16,
      titleTextStyle: TextStyle(
        color: text,
        fontSize: 20,
        fontWeight: FontWeight.w700,
        letterSpacing: -0.3,
      ),
    ),
    bottomSheetTheme: BottomSheetThemeData(
      backgroundColor: surface,
      surfaceTintColor: Colors.transparent,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(24)),
      ),
    ),
    pageTransitionsTheme: const PageTransitionsTheme(
      builders: <TargetPlatform, PageTransitionsBuilder>{
        TargetPlatform.android: FadeForwardsPageTransitionsBuilder(),
        TargetPlatform.linux: FadeForwardsPageTransitionsBuilder(),
        TargetPlatform.macOS: FadeForwardsPageTransitionsBuilder(),
        TargetPlatform.windows: FadeForwardsPageTransitionsBuilder(),
      },
    ),
  );
}
