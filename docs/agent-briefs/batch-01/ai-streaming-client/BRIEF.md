# ai-streaming-client — Worker A

**Repository:** `Keshab1997/typegenius`
**Goal:** Add complete, opt-in streaming support to the Flutter AI Key Hub client, with regression tests, while keeping the existing non-streaming API intact.

**Acceptance:**

1. Add an additive public streaming API (for example `completeStream`) and a public event type for the hub's named `meta`, `delta`, `done`, and `error` SSE events. The existing `complete()` method and its callers must remain source-compatible.
2. The streaming request must use the existing endpoint, headers, model/tier/provider options, and request options, with `stream: true`. Do not change the non-streaming request contract.
3. Parse SSE correctly across chunk boundaries, CRLF, comments, multi-line `data:` fields, and named events. Malformed frames and hub error events must surface as sanitized `AiHubException`s, never raw cast/parser errors or credential/user-text leaks.
4. Preserve the existing timeout, close, retry, and error-sanitization behavior of `complete()`. Streaming after a response has started must not claim a retry that cannot be safely replayed.
5. Add focused tests in the existing client test file for successful events, chunk boundaries, hub errors, malformed responses, and credential redaction.

**Interface / exclusions:** Edit ONLY the two files in `task.json`. Do not add dependencies, change `AiWritingService`, touch UI, native Android code, workflows, pubspec files, or any shared surface. Keep all existing public APIs source-compatible; any new streaming API is additive.

**Branch:** Stay on the `arena/*` branch this chat is bound to — never `main`, never a new branch. `git push origin HEAD` is the only push you make.

**Scope and gate:** See [task.json](task.json) at this same commit. Do not edit it. Run ONLY the named targeted test with `--fail-fast` (30s/test, 120s wall). No analyze, full suite, coverage, screenshots, or builds. Timeout → BLOCKED; after two unsuccessful corrective attempts stop and report the exact error and remaining acceptance items. Never bypass a failed gate.

**Deliver:** One commit with task.json's message, `git push origin HEAD`, then reply with the `AGENT A PUSHED` block. Do not run CI, open a PR, or touch `main` — the Captain dispatches CI and fixes reds.

**Skill method:** none — this brief and the Captain playbook rule.

**Report:** worker chat (default).
