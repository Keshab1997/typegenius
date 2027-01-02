# settings-persistence-reliability — Worker B follow-up

**Repository:** `Keshab1997/typegenius`
**Goal:** Complete the settings persistence and restore reliability work on top of the existing backup-hardening checkpoint: safe SharedPreferences load/save plus a duplicate-safe, error-safe backup dialog.

**Acceptance:**

1. `SharedPreferencesSettingsRepository.load()` must tolerate malformed JSON, wrong-shaped stored data, and incompatible legacy preference types without throwing; valid settings and the legacy clipboard fallback must still load. `save()` must persist the effective AI defaults so the Flutter app and native IME read the same configuration.
2. Add focused repository tests for corrupt stored JSON, legacy clipboard history, effective-default persistence, and a normal round trip. Keep the `SettingsRepository` public interface unchanged.
3. The backup/restore dialog in `settings_screen.dart` must prevent duplicate copy/restore actions while an async action is running, keep the dialog open with a safe error on failure, and close only after a successful restore. Unexpected restore failures must not expose the raw backup, token, or stack trace.
4. Add widget coverage for duplicate taps, save/restore failure and retry, malformed input, and token exclusion. Preserve all acceptance from the previous `backup-restore-hardening` task; do not weaken its tests or behavior.

**Interface / exclusions:** This task stacks on verified branch tip `de783a498b28773a97c3a30e640773248bcffde0`. Stay on `arena/backup-restore-hardening`; do not create or switch branches. Edit ONLY the four files in `task.json`. Use the existing `decodeSettingsBackup` contract from the previous checkpoint. Do not edit `settings_model.dart`, `backup_restore.dart`, native code, dependencies, workflows, pubspec files, or other shared surfaces.

**Scope and gate:** See [task.json](task.json). Do not edit it. Run ONLY `flutter test --no-pub --fail-fast test/settings_repository_test.dart` (30s/test, 120s wall). No analyze, full suite, coverage, screenshots, or builds. Timeout → BLOCKED; after two unsuccessful corrective attempts stop and report the exact error and remaining acceptance items.

**Deliver:** One commit with task.json's message, `git push origin HEAD`, then reply with the `AGENT B PUSHED` block for the new task. Do not run CI, open a PR, or touch `main`.

**Skill method:** none — this brief and the Captain playbook rule.

**Report:** worker chat (default).
