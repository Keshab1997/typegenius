# offline-typing-sandbox — Worker B follow-up

**Repository:** `Keshab1997/typegenius`
**Goal:** Turn the existing home-screen sandbox into a functional offline typing playground using the repository's existing transliteration and suggestion engines, with tests.

**Acceptance:**

1. Add an English/Bengali/Hindi selector to `SandboxCard`. Roman input must show the appropriate native-script preview through `TransliterationService`; suggestions must come only from the existing offline `SuggestionEngine` for the selected language. No network or AI call is allowed.
2. Preserve the existing constructor callers by making the new API additive:
   `SandboxCard({required TextEditingController controller, AppLanguage language = AppLanguage.english, ValueChanged<AppLanguage>? onLanguageChanged})`.
   `HomeScreen` must pass `settings.language` and persist selector changes through its existing `onChanged` callback.
3. Suggestion taps must replace only the current word, preserve surrounding text, punctuation, and cursor/selection behavior. Do not silently autocorrect the text.
4. Add focused widget tests for language switching, Bengali/Hindi Roman preview, suggestion insertion, cursor handling, and the existing home-screen flow.

**Interface / exclusions:** This task stacks on verified branch tip `08aacd903091334dc287ab94dfe7a65431685325`. Stay on `arena/backup-restore-hardening`; do not create or switch branches. Edit ONLY the four files in `task.json`. Do not edit settings files, AI files, `lib/main.dart`, native code, dependencies, workflows, pubspec files, or other shared surfaces.

**Scope and gate:** See [task.json](task.json). Do not edit it. Run ONLY `flutter test --no-pub --fail-fast test/sandbox_card_test.dart` (30s/test, 120s wall). No analyze, full suite, coverage, screenshots, or builds. Timeout → BLOCKED; after two unsuccessful corrective attempts stop and report the exact error and remaining acceptance items.

**Deliver:** One commit with task.json's message, `git push origin HEAD`, then reply with the `AGENT B PUSHED` block for the new task. Do not run CI, open a PR, or touch `main`.

**Skill method:** none — this brief and the Captain playbook rule.

**Report:** worker chat (default).
