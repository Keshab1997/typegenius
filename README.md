# TypeGenius AI — Premium AI Keyboard

`com.keshabstudios.typegenius` · Flutter settings app + native Kotlin IME ·
powered by the existing **AI Key Hub** gateway in this repository.

This is a standalone app repository. It talks to the existing **AI Key Hub**
gateway, which lives in its own repository
([`Keshab1997/ai_key_hub`](https://github.com/Keshab1997/ai_key_hub):
`supabase/functions/`, `client_dart/`). No second backend was created.

## Phase 1 — what already existed in AI Key Hub (inspected, not invented)

From the `ai_key_hub` repo's `API_GUIDE.md`,
`client_dart/lib/src/ai_hub_client.dart` and
`supabase/functions/ai-chat/index.ts`:

| Piece | Actual contract |
|---|---|
| Native chat endpoint | `POST {HUB_URL}/functions/v1/ai-chat` |
| Auth | `x-app-id: <APP_ID>` + `x-app-token: <APP_TOKEN>` (Connected App, **not** a raw provider key) |
| Request | `{messages:[{role,content}], feature, tier: fast\|balanced\|smart, model?, provider?, temperature, max_tokens (1–16384), eco, cache, stream…}` |
| Success | `{text, model, provider, key_name, finish_reason, usage{prompt_tokens,completion_tokens,total_tokens}, cached, latency_ms, attempts}` |
| Error | `{error:{code,message}}` — `AUTH_MISSING`, `AUTH_FAILED`, `APP_DISABLED`, `APP_QUOTA_EXCEEDED`, `ALL_KEYS_EXHAUSTED`, `SERVER_MISCONFIGURED`, … |
| OpenAI route | `POST /v1/chat/completions` (or `/functions/v1/openai-v1/chat/completions`) with `Authorization: Bearer <APP_TOKEN>`; models include `auto`, `hub/speed`, `hub/balanced`, `hub/intelligence` |
| Warm ping | `GET {HUB_URL}/functions/v1/ai-chat?warm=1` |
| Streaming | native endpoint: named SSE `meta`/`delta`/`done`/`error` events when `stream:true` |

TypeGenius implements exactly this contract in two places —
`lib/core/ai/ai_key_hub_client.dart` (Flutter side) and
`android/.../AiHubClient.kt` (IME side) — behind the provider-agnostic
`AiWritingService` abstraction, so providers/models can change without
touching keyboard UI.

**Why not depend on `ai_key_hub_client` by git?** `ai_key_hub` is a private
repository; end users and CI could not `pub get` it. The thin clients here
mirror the SDK's wire format and retry policy (408/429/5xx + `TIMEOUT`/
`NETWORK_ERROR`/`ALL_KEYS_EXHAUSTED` retried; auth/app-disabled/quota never).
(
  The app was originally developed inside `ai_key_hub/typegenius/` and moved
  here as its own repository by owner's request.
)

## Architecture

```
typegenius/
  lib/                         Flutter settings app (premium dark/light UI)
    main.dart                  bootstrap (loads settings_json)
    app/typegenius_app.dart    theme + onboarding/home routing
    core/theme/app_theme.dart  spec palette (#111827/#1F2937/#374151/#8B5CF6/#38BDF8…)
    core/settings/             SettingsModel + SharedPreferences repository
    core/ai/                   AiAction prompts, AiKeyHubClient, AiWritingService
    core/input/                transliteration (bn/hi), suggestions/autocorrect
    features/                  onboarding, dashboard, settings pages
    platform/ime_bridge.dart   MethodChannel -> MainActivity
  android/                     native side (no extra dependencies)
    .../MainActivity.kt        FlutterActivity + IME/mic permission bridge
    .../TypeGeniusIME.kt       InputMethodService keyboard + AI Magic panel
    .../AiHubClient.kt         POST /functions/v1/ai-chat on a background thread
    .../ImePrefs.kt            reads flutter.settings_json (same file Dart writes)
    .../Transliteration.kt     bn/hi Roman -> native script (mirrors Dart)
    res/xml/method.xml         en_US / bn_IN / hi_IN subtypes
  test/                        30 tests (AI contract, prompts, transliteration…)
```

Settings flow: Dart saves one JSON blob (`settings_json`) in
SharedPreferences; the IME parses the same blob
(`FlutterSharedPreferences.xml`). Clipboard history is a string-set the IME
writes and Dart reads back (`flutter.clipboardHistory`).

## Implemented in this batch

- **Native keyboard** (`InputMethodService`, Android Views): QWERTY + toggleable
  number row, shift (long-press backspace repeat), symbol page, comma/period,
  emoji key + full emoji panel with recents, language key (EN ⇄ বাংলা ⇄ हिन्दी),
  enter honoring the editor action, height setting, haptics + optional key sound,
  dark/light/system themes with the spec palette and a user accent colour.
- **Toolbar**: ✨ AI Magic · 😀 Emoji · 📋 Clipboard · 🌐 language · 🎤 voice ·
  ⚙ settings · ⋯ more (voice / AI / clipboard / settings shortcuts).
- **Suggestion row**: on-device prefix completion + next-word bigram hints +
  recently-used words (never learned in password/no-learning fields).
- **AI Magic panel** (all 10 actions): Fix Grammar, Improve, Rewrite,
  Professional, Friendly, Shorter, Longer, Translate (to the keyboard language;
  Roman Bengali/Hindi input is converted to native script), Generate Reply,
  Summarize. Works on the current selection, else the current line. Result is
  **previewed first** — Insert / Copy / Retry / Undo are separate explicit taps;
  nothing is replaced silently. Errors map the hub's real codes to plain
  language (`APP_QUOTA_EXCEEDED`, `AUTH_FAILED`, …). Requests run on a
  background thread; typing is never blocked. No AI config ⇒ a clear message,
  never a fake answer.
- **Multilingual typing**: English QWERTY; Bengali/Hindi accept Roman typing
  (`ami bhalo achi` → `আমি ভালো আছি`, `main theek hoon` → `मैं ठीक हूँ`) via a
  common-word dictionary + phonetic fallback, converted on space/punctuation
  so the user sees and can correct it. Full-sentence translation is AI
  Translate's job (see above) — we don't claim otherwise.
- **Clipboard**: system clipboard + on-device history (cap 20), tap to insert,
  one-tap clear; never uploaded; disabled in password fields and when the
  user turns it off in Settings → Clipboard.
- **Voice typing**: two engines — Google/Android `SpeechRecognizer` with
  `en-IN`/`bn-IN`/`hi-IN` by keyboard language, or a fully on-device offline
  engine ([tinyasr_kit](https://github.com/Keshab1997/tinyasr_kit),
  ~30–38 MB models downloaded on demand from HuggingFace, Kotlin
  `OfflineVoiceController` + JNI); RECORD_AUDIO is requested at runtime from
  the app (with an explanation), works without AI Key Hub. Offline mode
  captures audio in the IME itself — nothing leaves the phone.
- **Settings app**: onboarding (welcome → enable-keyboard instructions →
  language → theme; never switches the default keyboard silently), dashboard
  (IME enabled/selected status, language, model, tier, on-device AI usage
  count), and functioning pages for Languages, Appearance (theme preview,
  accent, height slider), AI settings (build-time status, model,
  provider, tier + warm-ping test + Fix-Grammar sample test), Typing,
  Clipboard (with clear), Voice, Privacy, About.
- **Privacy** (see `PRIVACY.md`): keystrokes never sent anywhere; AI only on
  explicit tap with chosen text; password/`TYPE_TEXT_FLAG_NO_SUGGESTIONS`/
  `noPersonalizedLearning` fields disable AI, learning and clipboard capture;
  no user text or tokens in logs; no hardcoded keys anywhere in this folder.

## Verification (this batch)

- `flutter analyze` — clean. `flutter test` — **30/30 pass** (hub contract
  incl. headers/endpoint/retry/error mapping, AI prompts, transliteration,
  suggestions/autocorrect, settings JSON shape the IME parses, widget flows).
- Kotlin: all 5 files compile clean against `android.jar` (API 35) +
  `flutter.jar` with `kotlinc` (static compile check).
- **Not yet done** (needs an Android SDK machine / device): `flutter build apk`,
  install + enable + select the IME, and the on-device checklist (WhatsApp/
  Gmail/etc., password fields, voice in bn/hi, theme/height on real screens).
  Per this repo's `AGENTS.md`, APK builds are CI/machine work — see next steps.

## Next steps (deliberately not in this batch)

1. ~~CI job~~ **Done** — all six `flutter-builder` caller workflows are in
   `.github/workflows/` plus the v1.19.2 agent pack in `tool/`. Most are
   manual-only (`workflow_dispatch`); the web preview refreshes on pushes.
   Signed builds need the repo secrets listed under
   [CI workflows & agent pack](#ci-workflows--agent-pack).
2. Device QA pass over §13 of the original brief; tune key heights/suggestion quality.
3. Release signing config (`key.properties` stays out of git) for Play/AppGallery.
4. Optional: native streaming (`stream:true` → `meta/delta/done` SSE) in the
   AI panel, and a learned-words corpus upgrade.

## Build/run (on a machine with Android SDK)

```bash
cd typegenius
flutter pub get
flutter analyze && flutter test
flutter build apk --debug        # or: flutter run
# AI-enabled build (token from your Connected App; never commit it):
flutter build apk --release --dart-define=AI_HUB_APP_TOKEN=<your-token>
```

Then: open the app → onboarding → *Open keyboard settings* → enable
**TypeGenius AI** → *Choose keyboard* → select it. AI is configured at
build time: the hub URL (permanent proxy) and Connected App ID default in
code, and the app token arrives via the `AI_HUB_APP_TOKEN` dart-define /
CI secret (see below) — nothing to type into Settings. Model/tier can be
adjusted in the app's **AI settings**, and *Test connection* verifies the
build's credentials against the hub.

> No secrets are committed here. `local.properties`, `key.properties`,
> `*.jks/*.keystore` and `google-services.json` are git-ignored by template.

## CI workflows & agent pack

Adapted from [`Keshab1997/flutter-builder`](https://github.com/Keshab1997/flutter-builder)
(`examples/project-workflows/`, pinned to `v1.19.2`) and its agent pack
(`scripts/install-agent-pack.sh`):

| Workflow | Trigger | What it does |
|---|---|---|
| `ci.yml` | manual | format check + analyze + tests |
| `manual-build.yml` | manual (apk/aab choice) | build artifact, 14-day retention |
| `publish-release.yml` | manual | signed AAB + GitHub Release (+ optional Play internal) |
| `widget-tests.yml` | manual | widget-test diagnostics for a target |
| `ui-screenshots.yml` | manual | CI photographs screens (`tool/see_screen.py`) |
| `web-preview.yml` | push + manual | settings-app web build to GitHub Pages `preview/<branch>` |

Agent tools live in `tool/`: `preflight.py` (run before every push),
`agent_loop.py` (check + commit + push), `ci_watch.py`, `see_screen.py`,
`local_screenshots.py`, and the `screenshots/` harness (`shot_registry.dart`
is this app's file to fill in with real screens).

Repo secrets these workflows expect (Settings → Secrets and variables →
Actions — add them there, never in git):

- `ANDROID_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`
  — signed builds (`manual-build`, `publish-release`); see flutter-builder's
  `docs/ANDROID_SIGNING.md`. Without them, use the debug-signed APK from a
  manual build run.
- `AI_HUB_APP_TOKEN` — **required for AI to work in distributed builds**:
  the TypeGenius Connected App token, injected as a dart-define by
  `manual-build.yml` / `publish-release.yml`. Add it under repo Settings →
  Secrets (never in git or the app's Settings UI). Builds without it still
  succeed; AI is simply disabled in them.
- `AI_HUB_GIT_READ_TOKEN` — optional; only for private git Dart dependencies
  (TypeGenius has none today).
- Google Play upload (optional, in `publish-release`) additionally needs the
  service-account secret from flutter-builder's
  `docs/PLAY_SERVICE_ACCOUNT_SETUP.md`, plus `distribution/whatsnew/` notes.
- Web preview one-time setup: Settings → Pages → Deploy from a branch →
  `gh-pages` (root); the first run creates that branch.

## Word lists

Offline suggestions use lists derived from [FrequencyWords](https://github.com/hermitdave/FrequencyWords)
by Hermit Dave (OpenSubtitles 2018), licensed CC BY-SA 4.0. See `android/app/src/main/assets/dict/LICENSE.txt`.
