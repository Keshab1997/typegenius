import 'package:material_ui/material_ui.dart';

import '../settings/settings_model.dart';
import '../theme/app_theme.dart';

/// Static, display-only miniature of the TypeGenius keyboard.
///
/// Renders the same palette the native Kotlin `KeyboardTheme` builds for the
/// current settings (preset, AMOLED, key borders, number row, height factor,
/// one-handed alignment, accent), so what the user previews in the app is
/// what the IME will look like. Never accepts input — it is decoration, wrapped
/// in [IgnorePointer]; pair it with a semantics [label] from the caller.
class KeyboardPreview extends StatelessWidget {
  const KeyboardPreview({
    super.key,
    required this.settings,
    this.darkOverride,
    this.showSuggestionStrip = true,
    this.scale = 1.0,
    this.borderRadius = 16,
  });

  final SettingsModel settings;

  /// Force dark/light rendering; defaults to the ambient theme brightness.
  final bool? darkOverride;
  final bool showSuggestionStrip;

  /// Uniform size multiplier (1.0 ≈ full card width).
  final double scale;
  final double borderRadius;

  @override
  Widget build(BuildContext context) {
    final dark =
        darkOverride ?? Theme.of(context).brightness == Brightness.dark;
    final palette = _PreviewPalette.resolve(
      settings: settings,
      dark: dark,
      ambientAccent: Theme.of(context).colorScheme.primary,
    );
    final keyHeight =
        34.0 * scale * settings.keyboardHeightFactor.clamp(0.85, 1.25);
    final gap = 4.0 * scale;
    final fontSize = 13.0 * scale;
    final oneHanded = settings.oneHandedMode;

    Widget key(
      String label, {
      bool special = false,
      bool accentKey = false,
      IconData? icon,
      int flex = 1,
    }) {
      final bg = accentKey
          ? palette.enterBg
          : special
          ? palette.specialKey
          : palette.normalKey;
      final fg = accentKey
          ? palette.onEnterBg
          : special
          ? palette.secondaryText
          : palette.mainText;
      return Expanded(
        flex: flex,
        child: Container(
          height: keyHeight,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            color: bg,
            borderRadius: BorderRadius.circular(7 * scale),
            border: palette.keyBorder == null
                ? null
                : Border.all(color: palette.keyBorder!),
          ),
          child: icon != null
              ? Icon(icon, size: fontSize + 2, color: fg)
              : Text(
                  label,
                  style: TextStyle(
                    fontSize: fontSize,
                    fontWeight: FontWeight.w500,
                    color: fg,
                  ),
                ),
        ),
      );
    }

    Widget row(List<Widget> children) => Padding(
      padding: EdgeInsets.only(bottom: gap),
      child: Row(
        children: <Widget>[
          for (var i = 0; i < children.length; i++) ...<Widget>[
            if (i > 0) SizedBox(width: gap),
            children[i],
          ],
        ],
      ),
    );

    final letterRows = <Widget>[
      row([for (final l in 'qwertyuiop'.split('')) key(l)]),
      row([
        SizedBox(width: keyHeight * 0.4),
        for (final l in 'asdfghjkl'.split('')) key(l),
        SizedBox(width: keyHeight * 0.4),
      ]),
      row([
        key('', icon: Icons.arrow_upward, special: true),
        for (final l in 'zxcvbnm'.split('')) key(l),
        key('', icon: Icons.backspace_outlined, special: true),
      ]),
      row([
        key(settings.language.code.toUpperCase(), special: true),
        key(',', special: true),
        key(
          settings.language == AppLanguage.bengali
              ? 'বাংলা'
              : settings.language == AppLanguage.hindi
              ? 'हिन्दी'
              : 'English',
          flex: 4,
        ),
        key('.', special: true),
        key('', icon: Icons.keyboard_return, accentKey: true),
      ]),
    ];

    final column = Column(
      mainAxisSize: MainAxisSize.min,
      children: <Widget>[
        if (showSuggestionStrip) ...<Widget>[
          Padding(
            padding: EdgeInsets.only(bottom: gap + 2),
            child: Row(
              children: <Widget>[
                for (var i = 0; i < palette.suggestions.length; i++)
                  Expanded(
                    child: Center(
                      child: Text(
                        palette.suggestions[i],
                        style: TextStyle(
                          fontSize: fontSize - 0.5,
                          fontWeight: i == 1
                              ? FontWeight.w700
                              : FontWeight.w400,
                          color: i == 1
                              ? palette.mainText
                              : palette.secondaryText,
                        ),
                        maxLines: 1,
                        overflow: TextOverflow.clip,
                      ),
                    ),
                  ),
              ],
            ),
          ),
        ],
        if (settings.numberRow)
          row([for (final d in '1234567890'.split('')) key(d)]),
        ...letterRows,
      ],
    );

    Widget body = column;
    if (oneHanded == 'LEFT' || oneHanded == 'RIGHT') {
      body = Align(
        alignment: oneHanded == 'LEFT'
            ? Alignment.centerLeft
            : Alignment.centerRight,
        child: FractionallySizedBox(widthFactor: 0.82, child: column),
      );
    }

    return IgnorePointer(
      child: ExcludeSemantics(
        child: Container(
          padding: EdgeInsets.all(8 * scale),
          decoration: BoxDecoration(
            color: palette.keyboardBg,
            borderRadius: BorderRadius.circular(borderRadius),
          ),
          child: body,
        ),
      ),
    );
  }
}

/// Flutter-side twin of the Kotlin `KeyboardPalette` (subset needed for the
/// static preview). Keep the hex values in sync with `KeyboardTheme.kt`.
@immutable
class _PreviewPalette {
  const _PreviewPalette({
    required this.keyboardBg,
    required this.normalKey,
    required this.specialKey,
    required this.mainText,
    required this.secondaryText,
    required this.enterBg,
    required this.onEnterBg,
    required this.suggestions,
    this.keyBorder,
  });

  final Color keyboardBg;
  final Color normalKey;
  final Color specialKey;
  final Color mainText;
  final Color secondaryText;
  final Color enterBg;
  final Color onEnterBg;
  final Color? keyBorder;
  final List<String> suggestions;

  static List<String> _suggestionsFor(AppLanguage language) =>
      switch (language) {
        AppLanguage.bengali => <String>['আমি', 'আপনি', 'কেমন'],
        AppLanguage.hindi => <String>['मैं', 'आप', 'है'],
        AppLanguage.english => <String>['the', 'hello', 'thanks'],
      };

  static _PreviewPalette resolve({
    required SettingsModel settings,
    required bool dark,
    required Color ambientAccent,
  }) {
    final preset = settings.themePreset;
    final amoled = dark && (settings.amoledDark || preset == 'amoled');
    final configured = Color(settings.accentColorValue);
    final presetAccent = switch (preset) {
      'ocean' => AppPalette.oceanAccent,
      'sunset' => AppPalette.sunsetAccent,
      'forest' => AppPalette.forestAccent,
      _ => configured,
    };
    final enterBg = presetAccent == AppPalette.accent
        ? const Color(0xFF7C3AED)
        : presetAccent;
    final onEnterBg =
        ThemeData.estimateBrightnessForColor(enterBg) == Brightness.dark
        ? Colors.white
        : const Color(0xFF1A1525);
    final suggestions = _suggestionsFor(settings.language);

    Color? borderFor(bool dark) => settings.keyBorders
        ? (dark ? const Color(0x30FFFFFF) : const Color(0x2E202124))
        : null;

    if (dark && preset == 'ocean') {
      return _PreviewPalette(
        keyboardBg: const Color(0xFF0F172A),
        normalKey: const Color(0xFF1E293B),
        specialKey: const Color(0xFF172033),
        mainText: const Color(0xFFF8FAFC),
        secondaryText: const Color(0xFFAAB7C7),
        enterBg: enterBg,
        onEnterBg: onEnterBg,
        keyBorder: borderFor(true),
        suggestions: suggestions,
      );
    }
    if (dark && preset == 'forest') {
      return _PreviewPalette(
        keyboardBg: const Color(0xFF0C1A16),
        normalKey: const Color(0xFF172E28),
        specialKey: const Color(0xFF11231E),
        mainText: const Color(0xFFECFDF5),
        secondaryText: const Color(0xFF94BDB0),
        enterBg: enterBg,
        onEnterBg: onEnterBg,
        keyBorder: borderFor(true),
        suggestions: suggestions,
      );
    }
    if (dark && preset == 'sunset') {
      return _PreviewPalette(
        keyboardBg: const Color(0xFF1C1318),
        normalKey: const Color(0xFF2D1F27),
        specialKey: const Color(0xFF24181F),
        mainText: const Color(0xFFFFF1F2),
        secondaryText: const Color(0xFFC7A4B0),
        enterBg: enterBg,
        onEnterBg: onEnterBg,
        keyBorder: borderFor(true),
        suggestions: suggestions,
      );
    }
    if (amoled) {
      return _PreviewPalette(
        keyboardBg: const Color(0xFF000000),
        normalKey: const Color(0xFF18181B),
        specialKey: const Color(0xFF0F0F12),
        mainText: const Color(0xFFFFFFFF),
        secondaryText: const Color(0xFFA1A1AA),
        enterBg: enterBg,
        onEnterBg: onEnterBg,
        keyBorder: borderFor(true),
        suggestions: suggestions,
      );
    }
    if (dark) {
      return _PreviewPalette(
        keyboardBg: const Color(0xFF202124),
        normalKey: const Color(0xFF3C4043),
        specialKey: const Color(0xFF303134),
        mainText: const Color(0xFFFFFFFF),
        secondaryText: const Color(0xFFCCD0D4),
        enterBg: enterBg,
        onEnterBg: onEnterBg,
        keyBorder: borderFor(true),
        suggestions: suggestions,
      );
    }
    return _PreviewPalette(
      keyboardBg: const Color(0xFFF0F1F5),
      normalKey: Colors.white,
      specialKey: const Color(0xFFD9DCE3),
      mainText: const Color(0xFF202124),
      secondaryText: const Color(0xFF52585D),
      enterBg: enterBg,
      onEnterBg: onEnterBg,
      keyBorder: borderFor(false),
      suggestions: suggestions,
    );
  }
}
