# ai-action-request-hardening — Worker A follow-up

**Repository:** `Keshab1997/typegenius`
**Base:** `5a2a66ca51f83a4dff4b9fca802614e7d5770d60`
**Branch:** `arena/ai-action-request-hardening` (new branch from the base; never touch `main`)

**Goal:** Harden AI action request construction and token budgeting without changing the established public API or weakening the existing prompt contracts.

**Acceptance:**

1. Preserve all ten `AiAction` values, labels/feature names, `systemPrompt`, `maxTokensFor`, and `buildAiMessages` signatures and existing prompt semantics. Keep the 256–1024 token-budget bounds.
2. Make token estimation Unicode-rune aware and safe for long/mixed-script input. Estimates must remain bounded and monotonic as input grows; `buildAiMessages` must not truncate user input.
3. Preserve empty-input validation before any network call and the system + user message contract. Make only minimal fixes justified by focused tests; do not change AI transport or settings code.
4. Add focused tests for Bengali/Hindi/emoji/mixed-script input, long inputs, whitespace trimming, every action mapping, and empty input. Tests must not make real network requests; do not weaken existing tests.

**Interface / exclusions:** Edit ONLY the two files in `task.json`: `lib/core/ai/ai_actions.dart` and `test/ai_actions_test.dart`. Do not edit `ai_key_hub_client.dart`, `ai_writing_service.dart`, AI settings pages, voice/home/settings files, native code, dependencies, workflows, pubspec files, `task.json`, or other shared surfaces. If a shared change is necessary, stop and report the exact interface need to the Captain.

**Scope and gate:** Run `python3 tool/preflight.py` and ONLY `flutter test --no-pub --fail-fast test/ai_actions_test.dart` (30s/test, 120s wall). No analyze, full suite, coverage, screenshots, or builds. Timeout -> BLOCKED; after two unsuccessful corrective attempts stop and report the exact error and remaining acceptance items.

**Deliver:** One commit with task.json's message, push `HEAD` to `arena/ai-action-request-hardening`, verify the remote SHA, then reply with the `AGENT A PUSHED` block. Do not run CI, open a PR, or touch `main`.

**Skill method:** none — this brief and the Captain playbook rule.

**Report:** worker chat (default).
