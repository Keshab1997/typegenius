# voice-offline-reliability — Worker B follow-up

**Repository:** `Keshab1997/typegenius`  
**Base:** `a1fc63466847cfe6a087b8698329424f086d9fcc`  
**Branch:** `arena/voice-offline-reliability` (new branch from the base; never touch `main`)

**Goal:** Harden the existing offline voice-model manager without changing the app's public voice-page API or the microphone-permission flow.

**Acceptance:**

1. Preserve the existing `VoiceSettingsPage` constructor callers and all current microphone permission behavior.
2. Make offline model download state transitions safe: duplicate taps must not start duplicate downloads, failures must leave a safe retry path, and disposal/cancellation must not update state after the page is gone. Never expose raw network errors, credentials, or user data.
3. Add focused tests for download success, failure/retry, duplicate taps, language-pack states, and disposal. Any test injection must be additive and preserve existing callers; tests must not make real network requests.
4. Keep the change offline and dependency-free. Do not weaken or remove existing tests.

**Interface / exclusions:** Edit ONLY the two files in `task.json`: `lib/features/settings/pages/voice_page.dart` and `test/voice_page_test.dart`. Do not edit AI settings files, home/sandbox files, settings model/repository, native code, dependencies, workflows, pubspec files, `task.json`, or other shared surfaces.

**Scope and gate:** Run `python3 tool/preflight.py` and ONLY `flutter test --no-pub --fail-fast test/voice_page_test.dart` (30s/test, 120s wall). No analyze, full suite, coverage, screenshots, or builds. Timeout -> BLOCKED; after two unsuccessful corrective attempts stop and report the exact error and remaining acceptance items.

**Deliver:** One commit with task.json's message, push `HEAD` to `arena/voice-offline-reliability`, verify the remote SHA, then reply with the `AGENT B PUSHED` block. Do not run CI, open a PR, or touch `main`.

**Skill method:** none — this brief and the Captain playbook rule.

**Report:** worker chat (default).
