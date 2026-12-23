import 'package:material_ui/material_ui.dart';

/// Cohesive TypeGenius AI palette aligned with the native Gboard-grade IME.
abstract final class AppPalette {
  static const Color darkBackground = Color(0xFF141518);
  static const Color darkSurface = Color(0xFF202124);
  static const Color darkSurfaceElevated = Color(0xFF2A2C30);
  static const Color darkKey = Color(0xFF3C4043);
  static const Color darkBorder = Color(0xFF2F3238);
  static const Color accent = Color(0xFF8B5CF6);
  static const Color secondaryAccent = Color(0xFF38BDF8);
  static const Color darkText = Colors.white;
  static const Color darkSecondaryText = Color(0xFF9AA0A6);

  static const Color lightBackground = Color(0xFFF3F4F7);
  static const Color lightSurface = Colors.white;
  static const Color lightSurfaceElevated = Color(0xFFEDEFF3);
  static const Color lightKey = Color(0xFFE5E7EB);
  static const Color lightBorder = Color(0xFFE2E5EC);
  static const Color lightText = Color(0xFF202124);
  static const Color lightSecondaryText = Color(0xFF5F6368);
}

ThemeData buildTypeGeniusTheme({
  required Brightness brightness,
  required Color accent,
  List<String>? fontFamilyFallback,
}) {
  final dark = brightness == Brightness.dark;
  final surface = dark ? AppPalette.darkSurface : AppPalette.lightSurface;
  final background = dark
      ? AppPalette.darkBackground
      : AppPalette.lightBackground;
  final border = dark ? AppPalette.darkBorder : AppPalette.lightBorder;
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
  );

  // Derive button/subtitle styles from the active Material text theme so
  // fontFamily/fontFamilyFallback inheritance is never dropped to a bare style.
  final baseTextTheme = ThemeData(brightness: brightness).textTheme
      .apply(bodyColor: text, displayColor: text);

  return ThemeData(
    useMaterial3: true,
    fontFamilyFallback: fontFamilyFallback,
    iconTheme: IconThemeData(color: accent),
    colorScheme: scheme,
    scaffoldBackgroundColor: background,
    cardColor: surface,
    dividerColor: border,
    cardTheme: CardThemeData(
      color: surface,
      elevation: 0,
      margin: EdgeInsets.zero,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(16),
        side: BorderSide(color: border),
      ),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        minimumSize: const Size(0, 44),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        minimumSize: const Size(0, 44),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
        side: BorderSide(color: border),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
      ),
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: dark
          ? AppPalette.darkSurfaceElevated
          : AppPalette.lightSurfaceElevated,
      border: OutlineInputBorder(
        borderRadius: BorderRadius.circular(12),
        borderSide: BorderSide(color: border),
      ),
      enabledBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(12),
        borderSide: BorderSide(color: border),
      ),
      focusedBorder: OutlineInputBorder(
        borderRadius: BorderRadius.circular(12),
        borderSide: BorderSide(color: accent, width: 1.5),
      ),
    ),
    chipTheme: ChipThemeData(
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
      side: BorderSide(color: border),
    ),
    listTileTheme: ListTileThemeData(iconColor: secondaryText),
    textTheme: baseTextTheme,
    appBarTheme: AppBarTheme(
      backgroundColor: background,
      foregroundColor: text,
      elevation: 0,
      scrolledUnderElevation: 0,
    ),
  );
}
