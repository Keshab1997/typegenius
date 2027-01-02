# backup-restore-preview — Worker B follow-up

**Repository:** `Keshab1997/typegenius`
**Goal:** Add a safe, explicit preview-and-confirm step to settings backup restore, with tests, on top of the persistence hardening checkpoint.

**Acceptance:**

1. Add a pure, additive helper in `backup_restore.dart` that summarizes which settings fields would change between the current model and a decoded backup. It must return field labels/counts only — never field values, raw JSON, app tokens, or other secrets.
2. Change the backup dialog flow to validate and decode first, show that safe change summary, and require an explicit Restore confirmation before calling `onRestore`. Cancel must leave settings unchanged; success closes the dialog; failures keep it open with a safe message.
3. Preserve the previous checkpoint's duplicate-action protection, effective token handling, and all existing acceptance criteria. Do not weaken or remove its tests.
4. Add tests for changed and unchanged summaries, malicious token input, cancel versus confirm, duplicate taps, and failure/retry behavior.

**Interface / exclusions:** This task stacks on verified branch tip `144828651034d7ee31a5c092254f0ca09d3bf6a0`. Stay on `arena/backup-restore-hardening`; do not create or switch branches. Edit ONLY the four files in `task.json`. Preserve the public signatures of `encodeSettingsBackup`, `decodeSettingsBackup`, and `SettingsRepository`; the new preview helper is additive. Do not edit `settings_model.dart`, `settings_repository.dart`, native code, dependencies, workflows, pubspec files, or other shared surfaces.

**Scope and gate:** See [task.json](task.json). Do not edit it. Run ONLY `flutter test --no-pub --fail-fast test/settings_backup_test.dart` (30s/test, 120s wall). No analyze, full suite, coverage, screenshots, or builds. Timeout → BLOCKED; after two unsuccessful corrective attempts stop and report the exact error and remaining acceptance items.

**Deliver:** One commit with task.json's message, `git push origin HEAD`, then reply with the `AGENT B PUSHED` block for the new task. Do not run CI, open a PR, or touch `main`.

**Skill method:** none — this brief and the Captain playbook rule.

**Report:** worker chat (default).
