import 'package:material_ui/material_ui.dart';

import '../../../core/theme/app_theme.dart';

/// Returns true when [query] matches the settings entry described by
/// [fields] (title, subtitle, keywords…).
///
/// Matching is case-insensitive and multi-word: every whitespace-separated
/// token in [query] must appear in at least one of [fields]. An empty query
/// matches everything.
bool settingsEntryMatches(String query, Iterable<String> fields) {
  final tokens = query
      .trim()
      .toLowerCase()
      .split(RegExp(r'\s+'))
      .where((t) => t.isNotEmpty)
      .toList(growable: false);
  if (tokens.isEmpty) return true;
  final haystack = fields.map((f) => f.toLowerCase()).toList(growable: false);
  return tokens.every((token) => haystack.any((f) => f.contains(token)));
}

/// Case-insensitive filter field shown atop the settings root list.
///
/// Filters tiles by title, subtitle and keywords (see [settingsEntryMatches]);
/// the caller renders the empty state when nothing matches the current [query].
class SettingsSearchField extends StatelessWidget {
  const SettingsSearchField({
    super.key,
    required this.query,
    required this.onChanged,
    this.hintText = 'Search settings',
  });

  final String query;
  final ValueChanged<String> onChanged;
  final String hintText;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 6, 16, 6),
      child: TextField(
        onChanged: onChanged,
        textInputAction: TextInputAction.search,
        autocorrect: false,
        enableSuggestions: false,
        decoration: InputDecoration(
          hintText: hintText,
          hintStyle: TextStyle(color: scheme.onSurfaceVariant, fontSize: 14),
          prefixIcon: Icon(
            Icons.search,
            size: 20,
            color: scheme.onSurfaceVariant,
          ),
          suffixIcon: query.isEmpty
              ? null
              : IconButton(
                  tooltip: 'Clear search',
                  icon: const Icon(Icons.close, size: 18),
                  onPressed: () => onChanged(''),
                ),
          isDense: true,
          contentPadding: const EdgeInsets.symmetric(
            horizontal: 12,
            vertical: 6,
          ),
          border: OutlineInputBorder(
            borderRadius: BorderRadius.circular(TgTokens.radiusMd),
            borderSide: BorderSide(color: scheme.outlineVariant),
          ),
          enabledBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(TgTokens.radiusMd),
            borderSide: BorderSide(color: scheme.outlineVariant),
          ),
          focusedBorder: OutlineInputBorder(
            borderRadius: BorderRadius.circular(TgTokens.radiusMd),
            borderSide: BorderSide(color: scheme.primary, width: 1.6),
          ),
        ),
      ),
    );
  }
}
