import 'dart:io';

import 'package:material_ui/material_ui.dart';
import 'package:tinyasr_kit/tinyasr_kit.dart' as tinyasr;

import '../../../core/settings/settings_model.dart';
import '../../../core/theme/app_theme.dart';
import '../../../core/widgets/tg_components.dart';

/// Locale the keyboard passes to speech recognition (mirrors the Kotlin side).
String voiceLocaleTag(AppLanguage language) => switch (language) {
  AppLanguage.english => 'en-IN',
  AppLanguage.bengali => 'bn-IN',
  AppLanguage.hindi => 'hi-IN',
};

/// Display name of the shared download pack for a language.
String voicePackLabel(AppLanguage language) => switch (language) {
  AppLanguage.english => 'English + Russian + Ukrainian pack',
  AppLanguage.bengali => 'Bengali pack',
  AppLanguage.hindi => 'Hindi + Marathi + Urdu pack',
};

enum _PackState { checking, missing, downloading, ready, error }

class _PackStatus {
  _PackState state = _PackState.checking;
  String? error;
  int sizeBytes = 0;
}

/// Fixed, user-safe messages. Raw exceptions (network hosts, tokens, paths)
/// are never stored or shown.
const String _checkFailedMessage = 'Could not check this pack. Tap Retry.';
const String _downloadFailedMessage =
    'Download failed. Check your connection and tap Retry.';
const String _downloadIncompleteMessage = 'Download did not finish. Tap Retry.';

/// Storage boundary for offline speech packs. The page only talks to this
/// interface, so tests can inject a fake and never touch the network.
abstract class VoiceModelStore {
  /// Library version the packs must match.
  int libraryVersion();

  /// Size in bytes of the installed pack, or null when it is not installed.
  Future<int?> installedSize(String code, {required int libraryVersion});

  /// Downloads the pack for [code] if it is missing or outdated.
  Future<void> ensureSpeech(String code, {required int libraryVersion});

  /// Removes the installed pack for [code].
  Future<void> uninstall(String code, {required int libraryVersion});

  void dispose();
}

/// Production store backed by tinyasr_kit's on-device model manager.
class _TinyAsrModelStore implements VoiceModelStore {
  _TinyAsrModelStore() : _manager = tinyasr.ModelManager();

  final tinyasr.ModelManager _manager;

  @override
  int libraryVersion() {
    try {
      return tinyasr.TinyAsrModels.libraryVersion();
    } on Object {
      // Widget tests and non-Android hosts have no native library; the
      // current model files are all version 10.
      return 10;
    }
  }

  @override
  Future<int?> installedSize(String code, {required int libraryVersion}) async {
    final status = await _manager.statusOf(code, libraryVersion: libraryVersion);
    if (status == null) return null;
    return File(status.path).lengthSync();
  }

  @override
  Future<void> ensureSpeech(String code, {required int libraryVersion}) async {
    await _manager.ensureSpeech(code, libraryVersion: libraryVersion);
  }

  @override
  Future<void> uninstall(String code, {required int libraryVersion}) async {
    await _manager.uninstall(code, libraryVersion: libraryVersion);
  }

  @override
  void dispose() {
    _manager.dispose();
  }
}

class VoiceSettingsPage extends StatefulWidget {
  const VoiceSettingsPage({
    super.key,
    required this.settings,
    required this.onRequestMic,
    required this.onChanged,
    this.modelStore,
  });

  final SettingsModel settings;
  final Future<bool> Function() onRequestMic;
  final Future<void> Function(SettingsModel) onChanged;

  /// Optional storage for offline packs. Defaults to the on-device tinyasr
  /// manager; tests pass a fake so no download ever reaches the network.
  final VoiceModelStore? modelStore;

  @override
  State<VoiceSettingsPage> createState() => _VoiceSettingsPageState();
}

class _VoiceSettingsPageState extends State<VoiceSettingsPage> {
  /// null = not checked yet, true = granted, false = denied.
  bool? _micGranted;

  /// True while the permission request is in flight; disables the button so
  /// a double tap cannot open two system prompts.
  bool _requesting = false;

  /// Set when the request itself failed; the user can retry safely.
  String? _requestError;

  late final VoiceModelStore _store;
  late final bool _ownsStore;
  bool _disposed = false;

  /// True while any pack download runs (single or all). Blocks new downloads
  /// so taps can never start a second one in parallel.
  bool _downloadBusy = false;

  final Map<AppLanguage, _PackStatus> _packs = {
    for (final lang in AppLanguage.values) lang: _PackStatus(),
  };

  SettingsModel get settings => widget.settings;

  static const _packLanguages = AppLanguage.values;

  @override
  void initState() {
    super.initState();
    _ownsStore = widget.modelStore == null;
    _store = widget.modelStore ?? _TinyAsrModelStore();
    if (settings.voiceEngine == 'offline') _refreshStatuses();
  }

  @override
  void dispose() {
    // Mark the page gone first so in-flight work never updates state.
    _disposed = true;
    if (_ownsStore) _store.dispose();
    super.dispose();
  }

  /// True only while the page is mounted. Async work checks this before
  /// every setState, so a result that arrives after dispose is ignored.
  bool get _alive => mounted && !_disposed;

  void _update(VoidCallback change) {
    if (!_alive) return;
    setState(change);
  }

  Future<void> _refreshStatuses() async {
    final version = _store.libraryVersion();
    for (final lang in _packLanguages) {
      if (!_alive) return;
      // Never overwrite the state of a pack that is downloading right now.
      if (_packs[lang]!.state == _PackState.downloading) continue;
      _update(() => _packs[lang]!.state = _PackState.checking);
      try {
        final size = await _store.installedSize(
          lang.code,
          libraryVersion: version,
        );
        if (!_alive) return;
        _update(() {
          final pack = _packs[lang]!;
          if (size == null) {
            pack
              ..state = _PackState.missing
              ..sizeBytes = 0
              ..error = null;
          } else {
            pack
              ..state = _PackState.ready
              ..sizeBytes = size
              ..error = null;
          }
        });
      } catch (_) {
        if (!_alive) return;
        _update(() {
          final pack = _packs[lang]!;
          pack
            ..state = _PackState.error
            ..error = _checkFailedMessage;
        });
      }
    }
  }

  /// Downloads one pack. Ignored while another download is running.
  Future<void> _download(AppLanguage lang) async {
    if (!_alive || _downloadBusy) return;
    _downloadBusy = true;
    _update(() {});
    try {
      await _fetchPack(lang);
    } finally {
      _downloadBusy = false;
      _update(() {});
    }
  }

  /// Downloads every pack that is not already ready, one after another. A
  /// failed pack is marked with a retry path and the rest still run.
  Future<void> _downloadAll() async {
    if (!_alive || _downloadBusy) return;
    _downloadBusy = true;
    _update(() {});
    try {
      for (final lang in _packLanguages) {
        if (!_alive) return;
        if (_packs[lang]!.state == _PackState.ready) continue;
        await _fetchPack(lang);
      }
    } finally {
      _downloadBusy = false;
      _update(() {});
    }
  }

  Future<void> _fetchPack(AppLanguage lang) async {
    _update(() {
      final pack = _packs[lang]!;
      pack
        ..state = _PackState.downloading
        ..error = null;
    });
    try {
      final version = _store.libraryVersion();
      await _store.ensureSpeech(lang.code, libraryVersion: version);
      if (!_alive) return;
      final size = await _store.installedSize(
        lang.code,
        libraryVersion: version,
      );
      if (!_alive) return;
      _update(() {
        final pack = _packs[lang]!;
        if (size == null) {
          pack
            ..state = _PackState.error
            ..error = _downloadIncompleteMessage;
        } else {
          pack
            ..state = _PackState.ready
            ..sizeBytes = size
            ..error = null;
        }
      });
    } catch (_) {
      if (!_alive) return;
      _update(() {
        final pack = _packs[lang]!;
        pack
          ..state = _PackState.error
          ..error = _downloadFailedMessage;
      });
    }
  }

  Future<void> _removeAll() async {
    if (!_alive || _downloadBusy) return;
    final version = _store.libraryVersion();
    try {
      for (final lang in _packLanguages) {
        await _store.uninstall(lang.code, libraryVersion: version);
      }
    } catch (_) {
      // Fall through: the refresh below shows what really remains.
    }
    if (!_alive) return;
    await _refreshStatuses();
  }

  Future<void> _setEngine(String engine) async {
    if (settings.voiceEngine == engine) return;
    await widget.onChanged(settings.copyWith(voiceEngine: engine));
    if (engine == 'offline') await _refreshStatuses();
  }

  Future<void> _requestMic() async {
    if (_requesting) return;
    setState(() {
      _requesting = true;
      _requestError = null;
    });
    try {
      final granted = await widget.onRequestMic();
      if (!mounted) return;
      setState(() {
        _micGranted = granted;
        _requesting = false;
      });
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            granted
                ? 'Microphone allowed. Tap 🎤 on the keyboard to dictate.'
                : 'Microphone not allowed yet — Android will ask you.',
          ),
        ),
      );
    } catch (_) {
      if (!mounted) return;
      setState(() {
        _requesting = false;
        _requestError =
            'Could not reach the microphone permission prompt. Please retry.';
      });
    }
  }

  Widget _engineOption({
    required IconData icon,
    required String title,
    required String subtitle,
    required String engine,
    required ColorScheme scheme,
  }) {
    final selected = settings.voiceEngine == engine;
    return Semantics(
      button: true,
      selected: selected,
      label: '$title, ${selected ? 'selected' : 'not selected'}',
      child: Material(
        color: Colors.transparent,
        borderRadius: BorderRadius.circular(TgTokens.radiusLg),
        child: InkWell(
          onTap: () => _setEngine(engine),
          borderRadius: BorderRadius.circular(TgTokens.radiusLg),
          child: AnimatedContainer(
            duration: const Duration(milliseconds: 180),
            padding: const EdgeInsets.all(12),
            margin: const EdgeInsets.only(bottom: 8),
            decoration: BoxDecoration(
              color: selected
                  ? scheme.primary.withValues(alpha: 0.10)
                  : scheme.surfaceContainerLow,
              borderRadius: BorderRadius.circular(TgTokens.radiusLg),
              border: Border.all(
                color: selected
                    ? scheme.primary.withValues(alpha: 0.45)
                    : scheme.outlineVariant,
                width: selected ? 1.6 : 1,
              ),
            ),
            child: Row(
              children: [
                Icon(
                  icon,
                  color: selected ? scheme.primary : scheme.onSurfaceVariant,
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        title,
                        style: TextStyle(
                          fontWeight: FontWeight.w700,
                          color: scheme.onSurface,
                        ),
                      ),
                      const SizedBox(height: 3),
                      Text(
                        subtitle,
                        style: TextStyle(
                          fontSize: 12.5,
                          height: 1.35,
                          color: scheme.onSurfaceVariant,
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(width: 8),
                Icon(
                  selected
                      ? Icons.radio_button_checked
                      : Icons.radio_button_unchecked,
                  color: selected ? scheme.primary : scheme.onSurfaceVariant,
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  Widget _packRow(AppLanguage lang, ColorScheme scheme) {
    final pack = _packs[lang]!;
    final sizeMb = (pack.sizeBytes / (1024 * 1024)).toStringAsFixed(1);
    final (trailing, subtitle) = switch (pack.state) {
      _PackState.checking => (
        const SizedBox(
          width: 18,
          height: 18,
          child: CircularProgressIndicator(strokeWidth: 2),
        ),
        'Checking…',
      ),
      _PackState.downloading => (
        const SizedBox(
          width: 18,
          height: 18,
          child: CircularProgressIndicator(strokeWidth: 2),
        ),
        'Downloading… keep the app open',
      ),
      _PackState.ready => (
        Icon(Icons.check_circle, color: scheme.primary),
        'Ready — $sizeMb MB on disk',
      ),
      _PackState.missing => (
        TextButton(
          onPressed: _downloadBusy ? null : () => _download(lang),
          child: const Text('Download'),
        ),
        voicePackLabel(lang),
      ),
      _PackState.error => (
        TextButton(
          onPressed: _downloadBusy ? null : () => _download(lang),
          child: const Text('Retry'),
        ),
        pack.error ?? 'Something failed',
      ),
    };
    return ListTile(
      dense: true,
      contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 2),
      leading: Icon(
        Icons.download_for_offline_outlined,
        color: scheme.onSurfaceVariant,
      ),
      title: Text(lang.label),
      subtitle: Text(subtitle),
      trailing: trailing,
    );
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final locale = voiceLocaleTag(settings.language);
    final offline = settings.voiceEngine == 'offline';

    final (pillLabel, pillColor, pillIcon) = switch (_micGranted) {
      true => ('Allowed', AppPalette.success, Icons.mic_none),
      false => ('Blocked', AppPalette.danger, Icons.mic_off),
      null => ('Not checked', scheme.onSurfaceVariant, Icons.mic_none),
    };

    return ListView(
      padding: const EdgeInsets.all(20),
      children: [
        const TgSectionHeader('Voice typing'),
        Semantics(
          container: true,
          label: _micGranted == null
              ? 'Microphone status: Not checked'
              : _micGranted == true
              ? 'Microphone status: Allowed'
              : 'Microphone status: Blocked',
          child: TgSettingsGroup(
            children: <Widget>[
              TgSettingsTile(
                icon: pillIcon,
                title: 'Microphone',
                subtitle: switch (_micGranted) {
                  true => 'Granted — the mic key can dictate',
                  false => 'Denied — allow it to use voice typing',
                  null => 'Tap below to allow the microphone',
                },
                trailing: Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 10,
                    vertical: 5,
                  ),
                  decoration: BoxDecoration(
                    color: pillColor.withValues(alpha: 0.12),
                    borderRadius: BorderRadius.circular(TgTokens.radiusLg),
                  ),
                  child: Text(
                    pillLabel,
                    style: TextStyle(
                      fontSize: 12,
                      fontWeight: FontWeight.w700,
                      color: pillColor,
                    ),
                  ),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 12),
        Card(
          margin: EdgeInsets.zero,
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Text(
              offline
                  ? 'Voice typing runs fully on-device with tinyasr (open '
                        'models) — your audio never leaves the phone, no account '
                        'or network needed. Models download once (~30–38 MB per '
                        'language) and are stored on this device.\n\n'
                        'Tap 🎤 on the keyboard, speak, and tap it again to '
                        'finish. English, Bengali and Hindi are supported.'
                  : 'Voice typing uses Android\'s built-in speech recognition and '
                        'works without AI Key Hub. Microphone permission is asked only '
                        'when you tap the mic key — nothing is recorded in the background.\n\n'
                        'For the best Bengali typing, turn on “Google Voice Typing” in '
                        'Android keyboard settings. The mic key then opens it and '
                        'returns here when you finish.',
              style: TextStyle(color: scheme.onSurfaceVariant, height: 1.4),
            ),
          ),
        ),
        const SizedBox(height: 18),

        // ------------------------------------------------------- engine picker
        TgSectionHeader('Voice engine'),
        _engineOption(
          icon: Icons.graphic_eq,
          title: 'Google voice typing',
          subtitle:
              'Android system recognizer. Best effort per language; audio '
              'goes to Google when not available on-device.',
          engine: 'google',
          scheme: scheme,
        ),
        _engineOption(
          icon: Icons.offline_bolt,
          title: 'Offline — tinyasr (on-device)',
          subtitle:
              'Open on-device models (~30–38 MB per language). No network, '
              'no account, nothing leaves the phone.',
          engine: 'offline',
          scheme: scheme,
        ),
        if (offline) ...<Widget>[
          const SizedBox(height: 6),
          Card(
            margin: EdgeInsets.zero,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Padding(
                  padding: EdgeInsets.fromLTRB(16, 14, 16, 4),
                  child: Text(
                    'Offline models',
                    style: TextStyle(fontWeight: FontWeight.w700),
                  ),
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 0, 16, 4),
                  child: Text(
                    'Download once on Wi-Fi. The Bengali and Hindi packs also '
                    'serve nearby languages; the English pack covers English, '
                    'Russian and Ukrainian.',
                    style: TextStyle(
                      fontSize: 12.5,
                      color: scheme.onSurfaceVariant,
                      height: 1.35,
                    ),
                  ),
                ),
                for (final lang in _packLanguages) _packRow(lang, scheme),
                Padding(
                  padding: const EdgeInsets.fromLTRB(12, 2, 12, 12),
                  child: Wrap(
                    spacing: 8,
                    children: [
                      FilledButton.tonalIcon(
                        onPressed: _downloadBusy ? null : _downloadAll,
                        icon: const Icon(Icons.download, size: 18),
                        label: Text(
                          _downloadBusy ? 'Downloading…' : 'Download all',
                        ),
                      ),
                      TextButton.icon(
                        onPressed: _downloadBusy ? null : _removeAll,
                        icon: const Icon(Icons.delete_outline, size: 18),
                        label: const Text('Remove models'),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ],
        const SizedBox(height: 18),

        // Real recognition locale the keyboard will use.
        TgSectionHeader('Recognition language'),
        TgSettingsGroup(
          children: <Widget>[
            TgSettingsTile(
              icon: Icons.translate,
              title: settings.language.label,
              subtitle: 'Follows keyboard language',
              trailing: Container(
                padding: const EdgeInsets.symmetric(
                  horizontal: 10,
                  vertical: 5,
                ),
                decoration: BoxDecoration(
                  color: scheme.primary.withValues(alpha: 0.12),
                  borderRadius: BorderRadius.circular(TgTokens.radiusLg),
                  border: Border.all(
                    color: scheme.primary.withValues(alpha: 0.30),
                  ),
                ),
                child: Text(
                  offline ? settings.language.code : locale,
                  style: TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w700,
                    color: scheme.primary,
                  ),
                ),
              ),
            ),
          ],
        ),
        const SizedBox(height: 18),
        FilledButton.icon(
          icon: const Icon(Icons.mic),
          label: Text(_requesting ? 'Requesting…' : 'Allow microphone'),
          onPressed: _requesting ? null : _requestMic,
        ),
        if (_requestError != null) ...<Widget>[
          const SizedBox(height: 10),
          Semantics(
            liveRegion: true,
            child: Text(_requestError!, style: TextStyle(color: scheme.error)),
          ),
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              icon: const Icon(Icons.refresh, size: 18),
              label: const Text('Retry'),
              onPressed: _requesting ? null : _requestMic,
            ),
          ),
        ],
      ],
    );
  }
}
