# AGENTS.md — TypeGenius AI (typegenius)

Read this once before touching anything.

## What this repo is

TypeGenius AI (`com.keshabstudios.typegenius`): a premium multilingual
Android keyboard app.

| Area | Path | Stack |
|---|---|---|
| Settings/onboarding app | `lib/` | Flutter (Dart) |
| Keyboard engine | `android/app/src/main/kotlin/com/keshabstudios/typegenius/TypeGeniusIME.kt` | Native Kotlin `InputMethodService` (Android Views, no extra deps) |
| IME support | same dir: `AiHubClient.kt`, `ImePrefs.kt`, `Transliteration.kt` | Kotlin |
| AI backend | **Not in this repo** — the existing AI Key Hub gateway, repo `Keshab1997/ai_key_hub` | `POST /functions/v1/ai-chat`, `x-app-id` + `x-app-token` |

## Non-negotiables

1. **Never commit secrets**: no provider keys, no Connected App tokens,
   `key.properties`, `*.jks`, `*.keystore`, `google-services.json`, `*.pem`.
   Users paste their own AI Key Hub URL/App ID/token in the app; it lives
   only in app-private storage on their device.
2. **Never log user text or tokens.** Errors must use the hub's real codes
   mapped to plain language (see `lib/core/ai/ai_key_hub_client.dart`).
3. **Privacy is a feature**: keystrokes never leave the device. AI runs only
   on an explicit AI Magic tap with selected/current text. Password /
   `NO_SUGGESTIONS` / `noPersonalizedLearning` fields must keep AI, learning
   and clipboard capture disabled. Clipboard history is local-only and clearable.
4. **Do not invent API endpoints.** The contract is `API_GUIDE.md` in the
   `ai_key_hub` repo. Additive changes only.
5. Straight to `main`, conventional commits (`feat:`, `fix(scope):`, `chore:`).
   Ask the owner first for tags/releases, workflow/secret/settings changes,
   and anything public or irreversible.

## Checks

```bash
flutter analyze
flutter test            # or one file: flutter test test/<name>_test.dart
```

- Never run `flutter build apk|aab|web` or `gradlew` just to check locally;
  APK builds belong to CI / a machine with the Android SDK (this repo's
  sandbox rule). Kotlin changes: keep them dependency-free and simple.
- Every new behaviour ships with a test in the same commit.
- Dart formatting must stay clean (`dart format`).

## Key facts for workers

- Dart ↔ IME settings sync: Dart writes one JSON blob (`settings_json`) in
  SharedPreferences; the IME parses the same blob
  (`FlutterSharedPreferences.xml`). Clipboard history is the
  `flutter.clipboardHistory` string-set the IME writes and Dart reads.
- AI abstraction: `AiWritingService` (`lib/core/ai/ai_writing_service.dart`)
  — swap providers there, never in keyboard UI. The IME's `AiHubClient.kt`
  mirrors the same wire contract.
- Transliteration (bn/hi Roman → native script) exists in Dart
  (`lib/core/input/transliteration.dart`) and Kotlin (`Transliteration.kt`);
  keep the dictionaries in sync when adding words.
- The IME must type fully offline; a missing AI config shows a clear
  message, never a fake response.
