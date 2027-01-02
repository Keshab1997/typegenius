# ai-settings-streaming-test — Worker A follow-up

**Repository:** `Keshab1997/typegenius`
**Goal:** Add a complete streaming connection-test experience to AI settings, using the writing service stream from the previous checkpoint, with widget tests.

**Acceptance:**

1. Add a separate streaming test action to `AiSettingsPage` using `AiKeyHubWritingService.rewriteStream(AiAction action, String input, {required AppLanguage targetLanguage})` from base tip `da5b3ceeb8f261274ae8db65011da7cceead3f2f`. Use the existing Fix Grammar sample and target language.
2. Show safe progress/final output for `meta`, `delta`, and `done` events. Preserve the existing non-streaming connection test and all model/provider/tier controls.
3. Prevent duplicate test actions while busy, support cancellation without an unsafe retry, close clients/services on completion and dispose, and keep errors sanitized without leaking tokens or user text.
4. Add widget tests for streaming success, hub/malformed failure, and duplicate-tap/cancel behavior. Any test injection must be additive and preserve the existing widget constructor callers.

**Interface / exclusions:** This task stacks on verified branch tip `da5b3ceeb8f261274ae8db65011da7cceead3f2f`. Stay on `arena/ai-streaming-client`; do not create or switch branches. Edit ONLY the two files in `task.json`. Do not edit `ai_key_hub_client.dart`, `ai_writing_service.dart`, other settings pages, native code, dependencies, workflows, pubspec files, or shared surfaces.

**Scope and gate:** See [task.json](task.json). Do not edit it. Run ONLY `flutter test --no-pub --fail-fast test/settings_pages_test.dart` (30s/test, 120s wall). No analyze, full suite, coverage, screenshots, or builds. Timeout → BLOCKED; after two unsuccessful corrective attempts stop and report the exact error and remaining acceptance items.

**Deliver:** One commit with task.json's message, `git push origin HEAD`, then reply with the `AGENT A PUSHED` block for the new task. Do not run CI, open a PR, or touch `main`.

**Skill method:** none — this brief and the Captain playbook rule.

**Report:** worker chat (default).
