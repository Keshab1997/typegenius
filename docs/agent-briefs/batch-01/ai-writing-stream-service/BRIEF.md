# ai-writing-stream-service — Worker A follow-up

**Repository:** `Keshab1997/typegenius`
**Goal:** Integrate the new AI Key Hub streaming client into the Flutter writing service, with tests, while preserving every existing non-streaming behavior.

**Acceptance:**

1. Add this exact public method to `AiKeyHubWritingService`:
   `Stream<AiHubStreamEvent> rewriteStream(AiAction action, String input, {required AppLanguage targetLanguage})`.
   It must call the existing `AiKeyHubClient.completeStream` API from base tip `8502f45f0934d49f1510e68b263e181f0618b1a3`.
2. Build messages with the existing `buildAiMessages`; use the existing action `feature`, temperature `0.35`, `maxTokens: action.maxTokensFor(input)`, and `eco: true`. Empty input must fail before any HTTP request.
3. Preserve existing `rewrite`, `AiWritingService`, and `close()` behavior. Do not break other `AiWritingService` implementations; the new method may be concrete on `AiKeyHubWritingService`.
4. Hub errors, malformed streams, and closed-client use must surface as sanitized `AiHubException`s without leaking the app token, app ID, or user input. Stream cancellation must not trigger an unsafe retry.
5. Add focused tests for request mapping, `meta`/`delta`/`done` events, empty input, hub/malformed errors, and close/cancellation behavior.

**Interface / exclusions:** This task stacks on verified branch tip `8502f45f0934d49f1510e68b263e181f0618b1a3`. Stay on `arena/ai-streaming-client`; do not create or switch branches. Edit ONLY the two files in `task.json`. Do not edit `ai_key_hub_client.dart`, AI actions, UI, native code, dependencies, workflows, pubspec files, or other shared surfaces.

**Scope and gate:** See [task.json](task.json). Do not edit it. Run ONLY `flutter test --no-pub --fail-fast test/ai_writing_service_test.dart` (30s/test, 120s wall). No analyze, full suite, coverage, screenshots, or builds. Timeout → BLOCKED; after two unsuccessful corrective attempts stop and report the exact error and remaining acceptance items.

**Deliver:** One commit with task.json's message, `git push origin HEAD`, then reply with the `AGENT A PUSHED` block for the new task. Do not run CI, open a PR, or touch `main`.

**Skill method:** none — this brief and the Captain playbook rule.

**Report:** worker chat (default).
