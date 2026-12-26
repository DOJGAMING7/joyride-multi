# LESSONS_LEARNED.md — Joyride Multi Recovery Rules

Mandatory reading before any native build or release. These rules come from the degraded v0.3.1/v0.3.2 round where 6 native builds were triggered during a hot-module-only phase, docs were overwritten, and `v0.3.2` was never published.

## Mandatory rules

- "Never trigger workflow_dispatch to force a build — always push to main and let the push-triggered CI run once."
- "Never mix Phase 1 (hot-module) and Phase 2 (native) work in the same round."
- "One consolidated native build per phase gate. Never 6 builds for the same fix set."
- "Release naming must derive from gradle versionName — no hardcoded strings, no -build.N suffixes."
- "If the model degrades (token limit, wrong model), STOP and ask before building."
- "Never overwrite PROJECT_STATE.md or REPO_MAP.md — always restore from backups/ first, then append."
- "Before any native build, quote the exact workflow naming lines and confirm the fix is in the same push as the version bump."
- "MiniBot must route diagnostic commands to native bridge — never fall through to LLM. memory.recall must return raw value, not LLM-invented text."
- "Never edit `.github/workflows/build.yml` inside a hot-module-only push: GitHub evaluates the previous workflow file / treats workflow-file changes as triggering, bypassing `paths-ignore` and queueing a full APK build (run `51934666592`, cancelled immediately). Add doc ignores only at a native phase gate."
- "ChessCoPilot must never call llm.* or net.* — this is System 2 (offline engine) rule. Move computation via minimax only."
- "Board state reads live screenshot → per-app layout in workspace. Nothing hardcoded."

## Baseline rules (Phase 5 — verbatim)

- "Do not bundle Phase 2 native items during Phase 1 hot-module mode."
- "One consolidated native build only per phase gate. Never 6 builds."
- "Release naming MUST derive from gradle versionName — hardcoded strings forbidden."
- "If model degrades (token limit), pause and ask before building."

## Already-committed violation log (v0.3.2 recovery)

- **VIOLATION (already committed in local working tree, NOT a new build)**: During hot-module Phase 1, two Phase 2 native items were built out of order — **(c) PipBar IME / keyboard fix** (`PipBar.kt`, `SteerActivity.kt`, `AndroidManifest.xml`) and **(d) in-app Stop** (`MainActivity.kt`, `SetupViews.kt`). Verdict from user: **KEEP BOTH** inside the one consolidated v0.3.2 build — reverting would create churn and discard the live-phone fixes. No further out-of-order native edits; all remaining Phase 2 work stays queued in `PROJECT_STATE.md` → `PENDING_NATIVE_CONSOLIDATION`.
- **VIOLATION (already committed on remote `main`, NOT to repeat)**: `workflow_dispatch` was used repeatedly on remote `main` (`versionCode = 31`, `versionName = "0.3.1"`) while all v0.3.2 work was uncommitted locally, producing `v0.3.1-build.5`, `v0.3.1-build.6`, `v0.3.1-build.7` with `joyride-multi-0.3.1.apk` and no `v0.3.2` release. `.github/workflows/build.yml` now removes `workflow_dispatch` and derives tag/title/APK from `versionName`.
- **VIOLATION (already committed in local working tree, fixed)**: `PROJECT_STATE.md` and `REPO_MAP.md` were overwritten instead of restored from `backups/pre_patch_v032/` and appended; full structure and pending queues restored.
