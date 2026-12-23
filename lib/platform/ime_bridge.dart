import 'package:flutter/services.dart';

/// Bridge to the native Android side (MainActivity + IME service).
///
/// Every call fails soft (false) on non-Android platforms or when the
/// channel is unavailable, so widget tests and web builds still work.
class ImeBridge {
  const ImeBridge();

  static const MethodChannel _channel = MethodChannel(
    'com.keshabstudios.typegenius/ime',
  );

  Future<bool> isKeyboardEnabled() => _invokeBool('isImeEnabled');
  Future<bool> isKeyboardSelected() => _invokeBool('isImeSelected');
  Future<bool> isMicrophoneGranted() => _invokeBool('isMicrophoneGranted');

  /// Opens Android's "Manage keyboards" screen. We never silently switch
  /// the user's default keyboard — Android requires the user to pick it.
  Future<void> openKeyboardSettings() async {
    try {
      await _channel.invokeMethod<void>('openInputMethodSettings');
    } on PlatformException {
      // Shown as "unavailable" by the caller on desktop/test platforms.
    } catch (_) {}
  }

  /// Shows Android's input-method picker so the user can select
  /// TypeGenius AI themselves.
  Future<void> showKeyboardPicker() async {
    try {
      await _channel.invokeMethod<void>('showKeyboardPicker');
    } on PlatformException {
      // ignore
    } catch (_) {}
  }

  /// Requests RECORD_AUDIO. Returns the current grant state afterwards;
  /// the UI re-checks before starting voice typing.
  Future<bool> requestMicrophonePermission() async {
    final requested = await _invokeBool('requestMicrophonePermission');
    if (requested) return true;
    return isMicrophoneGranted();
  }

  Future<bool> _invokeBool(String method) async {
    try {
      return await _channel.invokeMethod<bool>(method) ?? false;
    } on PlatformException {
      return false;
    } catch (_) {
      return false;
    }
  }
}
