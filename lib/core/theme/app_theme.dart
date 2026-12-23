import 'package:material_ui/material_ui.dart';

/// TypeGenius palette (from the product spec).
abstract final class AppPalette {
  static const Color darkBackground = Color(0xFF111827);
  static const Color darkSurface = Color(0xFF1F2937);
  static const Color darkKey = Color(0xFF374151);
  static const Color accent = Color(0xFF8B5CF6);
  static const Color secondaryAccent = Color(0xFF38BDF8);
  static const Color darkText = Colors.white;
  static const Color darkSecondaryText = Color(0xFF9CA3AF);

  static const Color lightBackground = Color(0xFFEDF1F7);
  static const Color lightSurface = Colors.white;
  static const Color lightKey = Color(0xFFE5E7EB);
  static const Color lightText = Color(0xFF111827);
  static const Color lightSecondaryText = Color(0xFF6B7280);
}

ThemeData buildTypeGeniusTheme({
  required Brightness brightness,
  required Color accent,
  List<String>? fontFamilyFallback,
}) {
  final dark = brightness == Brightness.dark;
  final scheme = ColorScheme.fromSeed(
    seedColor: accent,
    brightness: brightness,
    primary: accent,
    onPrimary: Colors.white,
    secondary: AppPalette.secondaryAccent,
    surface: dark ? AppPalette.darkSurface : AppPalette.lightSurface,
  );
  return ThemeData(
    useMaterial3: true,
    fontFamilyFallback: fontFamilyFallback,
    iconTheme: IconThemeData(color: accent),
    colorScheme: scheme,
    scaffoldBackgroundColor: dark
        ? AppPalette.darkBackground
        : AppPalette.lightBackground,
    cardColor: dark ? AppPalette.darkSurface : AppPalette.lightSurface,
    textTheme: ThemeData(brightness: brightness).textTheme.apply(
      bodyColor: dark ? AppPalette.darkText : AppPalette.lightText,
      displayColor: dark ? AppPalette.darkText : AppPalette.lightText,
    ),
    appBarTheme: AppBarTheme(
      backgroundColor: dark
          ? AppPalette.darkBackground
          : AppPalette.lightBackground,
      foregroundColor: dark ? AppPalette.darkText : AppPalette.lightText,
      elevation: 0,
    ),
  );
}
