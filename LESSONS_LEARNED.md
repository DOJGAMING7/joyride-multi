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

## v1.3.3.1 Mandatory rules (10 exact — arrow visibility + DOJ architecture lock)

1. "Never count an overlay draw as successful without checking overlay.drawLine()'s Boolean return — vectorArrow() must propagate false from every segment; drawn:3 with invisible arrows is a false positive."
2. "AgentBridge.dispatch() returns false when SkydiveForeground.active is null and SkydiveForeground.dispatch() returns done(false) when active !== this — always start a screen-share session before drawing arrows, and surface draw_errors + hint:start_share instead of claiming success."
3. "Never cache demo() JSON to skip drawing: cache only the offline solve and ALWAYS redraw, so overlay.clear() or a restarted session can never leave stale drawn:3 with no arrows."
4. "Demo/preview arrows must land screen-center (0..1000 grid) when no per-app board layout is calibrated; live play arrows derive from workspace/{package}/chess/board_layout.json and stay 4s while demo/preview stays 10s."
5. "Every ChessCoPilot draw must persist last_chess_draw_error fact and include draw_errors in demo JSON; failed draws must never be swallowed or silently retried."
6. "chess demo must follow the exact same path as Tools Quick Test (ChessCoPilot.demo() → compact JSON + arrows), with punctuation-tolerant MiniBot matching; put difficulty selection in a separate chess difficulty command so no LLM difficulty-options answer can appear."
7. "JoyCursors.vectorArrow must return false on ANY single failed overlay.drawLine() segment — never return true merely because the function reached the end."
8. "LOCKED DOJ naming: DOJ-AI, DOJ-Engine, DOJ-Agent (INTERPRETER + FINDER + LEARNER, never 'Thinker'), DOJ-Commander, DOJ-Tools, DOJ-Workspace; happy path WATCHER → COMPUTE → RUNNER → CORE, FIXER on errors only, LEARNER on success only, no BALANCER."
9. "DOJ safety/learning contract: phrases.json fuzzy match ≥0.7 offline → System 1 on miss → save phrase; script metadata {name, version, preconditions, expected_result, on_failure, max_ms, safety}; trust draft→verified→trusted→broken with Preview gate (draw arrows, zero touches); theme_hash per board_layout.json; 5 learning types via Observe→Distill→Crystallize gate; rails forbidden_packages, max_taps_per_minute 60, require_confirm_for, max_session_minutes 30."
10. "Native overlay draw truthfulness (SkydiveForeground.dispatch done(true) even when controls==null) is queued for the ONE consolidated v0.3.3 native build — never patch Kotlin inside a hot-module-only push."

## v1.3.3.2 Mandatory rules (4 exact — main-thread ANR + MiniBot LLM fallthrough)

11. "Never call overlay.* synchronously from a HotEngine.evaluate invoked on Android's main thread (ToolsView.quickTest, SteerActivity.localMiniBotReply, SkydiveForeground.localCommand): AgentBridge.dispatch posts to main and blocks 4000ms per call, so 16 calls = 64s ANR."
12. "A MiniBot command that throws or times out inside HotEngine.evaluate returns null from localCommand() and silently falls through to peer.steer() (LLM) — protect hot commands against native bridge blocking so 'chess demo' can never become an AI task that opens chess.com."
13. "overlay.drawTest() is the ONLY safe visual proof on the main thread because NativeDiagnostics.onMain() executes inline when Looper.myLooper() == main; use it for 9s visible proof while keeping drawn/draw_errors/hint/last_chess_draw_error honest."
14. "Cap last_chess_draw_error at 480 chars and persist planned_arrows in chess_last_result; real background-thread arrows belong to ChessCoPilot.drawDemoArrows() behind a native async/batch overlay bridge queued for v0.3.3 — never revert v1.3.3.1 honesty improvements to hide a deadlock."

## v1.4.0 Mandatory rules (5 exact — FIXER trigger, trust state, breaker, storage, screen-diff)

15. "FIXER is an event trigger. Never sits between layers. Never adds latency to happy path."
16. "Trust state machine: draft → verified → trusted → broken. Preview PASS = verified. 3+ live successes = trusted. 2+ consecutive live failures = broken."
17. "3-strike breaker: 3 consecutive failures → stop session + escalate + log. No silent looping."
18. "FIXER log capped at 100 entries (ring buffer). Trust state storage is workspace/_global/trust.json — script files immutable."
19. "v1.4.0 FIXER is error-only detection. Screen-diff verification is v0.3.3 native."
20. "4 compile errors from the v0.3.3 first build (android:dimAmount theme attr, missing R/LinearLayout.LayoutParams in ScreenKit, return@when label, and two lambda-type mismatches) were fixed in corrective commit e08bc33. Lesson: run gradle locally when possible; if no JDK/Android SDK is available, expect 1–2 CI correction cycles for large native builds and validate every new Kotlin file's imports, labels and lambda types before pushing."

## Baseline rules (Phase 5 — verbatim)

- "Do not bundle Phase 2 native items during Phase 1 hot-module mode."
- "One consolidated native build only per phase gate. Never 6 builds."
- "Release naming MUST derive from gradle versionName — hardcoded strings forbidden."
- "If model degrades (token limit), pause and ask before building."

## Already-committed violation log (v0.3.2 recovery)

- **VIOLATION (already committed in local working tree, NOT a new build)**: During hot-module Phase 1, two Phase 2 native items were built out of order — **(c) PipBar IME / keyboard fix** (`PipBar.kt`, `SteerActivity.kt`, `AndroidManifest.xml`) and **(d) in-app Stop** (`MainActivity.kt`, `SetupViews.kt`). Verdict from user: **KEEP BOTH** inside the one consolidated v0.3.2 build — reverting would create churn and discard the live-phone fixes. No further out-of-order native edits; all remaining Phase 2 work stays queued in `PROJECT_STATE.md` → `PENDING_NATIVE_CONSOLIDATION`.
- **VIOLATION (already committed on remote `main`, NOT to repeat)**: `workflow_dispatch` was used repeatedly on remote `main` (`versionCode = 31`, `versionName = "0.3.1"`) while all v0.3.2 work was uncommitted locally, producing `v0.3.1-build.5`, `v0.3.1-build.6`, `v0.3.1-build.7` with `joyride-multi-0.3.1.apk` and no `v0.3.2` release. `.github/workflows/build.yml` now removes `workflow_dispatch` and derives tag/title/APK from `versionName`.
- **VIOLATION (already committed in local working tree, fixed)**: `PROJECT_STATE.md` and `REPO_MAP.md` were overwritten instead of restored from `backups/pre_patch_v032/` and appended; full structure and pending queues restored.
