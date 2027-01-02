# backup-restore-hardening — Worker B

**Repository:** `Keshab1997/typegenius`
**Goal:** Harden the complete settings backup/restore module so every saved field round-trips safely and malformed input cannot crash restore or leak credentials.

**Acceptance:**

1. Make backup validation cover every field emitted by `SettingsModel.toJson()`, including `voiceEngine` (currently missing from the backup schema), and round-trip all supported preferences.
2. Validate known fields and nested lists (`clipboardHistory`, `pinnedClips`, `macros`, `customAiPrompts`) without raw cast errors. Malformed known data must produce a safe `SettingsBackupException`; unknown fields remain ignored.
3. Keep `SettingsModel.fromJson` backward-compatible with sensible defaults/clamping. Preserve the current device `appToken` on restore, ignore any token in the file, and ensure export never includes `appToken` or its value.
4. Add regression tests in the existing test files for a `voiceEngine`-only backup, wrong nested types, malicious token input, and a full round trip. Error messages must not echo the raw backup or token.

**Interface / exclusions:** Preserve the public signatures of `encodeSettingsBackup`, `decodeSettingsBackup`, `SettingsModel.fromJson`, and `toSafeBackupJson`. Edit ONLY the four files in `task.json`. Do not change the settings UI, repository, native code, dependencies, workflows, pubspec files, or other shared surfaces.

**Branch:** Stay on the `arena/*` branch this chat is bound to — never `main`, never a new branch. `git push origin HEAD` is the only push you make.

**Scope and gate:** See [task.json](task.json) at this same commit. Do not edit it. Run ONLY the named targeted test with `--fail-fast` (30s/test, 120s wall). No analyze, full suite, coverage, screenshots, or builds. Timeout → BLOCKED; after two unsuccessful corrective attempts stop and report the exact error and remaining acceptance items. Never bypass a failed gate.

**Deliver:** One commit with task.json's message, `git push origin HEAD`, then reply with the `AGENT B PUSHED` block. Do not run CI, open a PR, or touch `main` — the Captain dispatches CI and fixes reds.

**Skill method:** none — this brief and the Captain playbook rule.

**Report:** worker chat (default).
