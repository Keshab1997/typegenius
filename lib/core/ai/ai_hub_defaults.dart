/// Build-time AI Key Hub configuration (compile-time constants).
///
/// The hub URL (permanent Vercel proxy) and the Connected App ID are
/// public identifiers and carry defaults, so a normal build works with
/// zero app-side setup. The app token has **no default**: CI injects it
/// at build time from the repository secret `AI_HUB_APP_TOKEN`
/// (`.github/workflows/manual-build.yml` passes it as a dart-define),
/// and local builds can do the same:
///
///   flutter build apk --dart-define=AI_HUB_APP_TOKEN=TOKEN
///
/// The token is never committed to git, never entered in the Settings
/// UI, and never logged. A build made without the define simply has AI
/// disabled and says so. (Like every client-embedded Connected App
/// token, the value is extractable from the APK — the hub scopes it
/// with a daily quota and provider allow-list per Connected App.)
abstract final class AiHubDefaults {
  static const String hubUrl = String.fromEnvironment(
    'AI_HUB_URL',
    defaultValue: 'https://ai-key-hub-pi.vercel.app',
  );

  static const String appId = String.fromEnvironment(
    'AI_HUB_APP_ID',
    defaultValue: 'typegenius',
  );

  static const String appToken = String.fromEnvironment('AI_HUB_APP_TOKEN');
}
