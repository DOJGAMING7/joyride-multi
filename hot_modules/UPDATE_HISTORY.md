# Joyride Hot-Module Update History

Visible proof after **Install → Restart Engine** in Settings ⚙️:
- Native 2-second Toast: **`JoyEngine v1.4.0 Ready`** (reads live manifest version).
- Hot-Sync status line shows `Joyride Self-Learning Core v1.4.0 · N files · Engine ready in ...ms`.
- `core/history.js` (`JoyHistory`) saves the **formatted full release notes for every mini-update** into Settings ⚙️ → Workspace → **Facts** → `hot_update_history`, plus `hot_update_summary`, `hot_engine_version`, `hot_engine_history`, `hot_engine_banner`.
- `core/tools_registry.js` (`JoyTools`) saves all 9 active engine tools (name, version, `ACTIVE`, description) into Workspace → **Facts** → `installed_tools` (and `installed_tools_json`, `installed_tools_count`) on every Restart Engine.
- A crisp, pass-through color-coded summary badge (all 10 F1–F10 colors + Green added / Gold fixed / Cyan history markers) flashes on the capture-visible canvas and auto-clears natively in ~480ms.

## v1.4.0 — 2026-12-26 (ZERO-REBUILD HOT ENGINE — FIXER FRAMEWORK + SCRIPT METADATA + TRUST STATE MACHINE)
**Version:** 1.4.0 · **Current Build Summary:** Zero-rebuild v1.4.0 hot engine: FIXER error trigger, script metadata enforcement, trust state machine and 3-strike loop breaker. Error-only detection; screen-diff verification bridge queued for v0.3.3.
**Files:** `manifest.json`, `UPDATE_HISTORY.md`, `config/learning.json`, `core/bridge.js`, `core/fixer.js`, `core/history.js`, `core/minibot.js`, `core/script_runner.js`, `core/tools_registry.js`, `scripts/chess_prediction.js`, `scripts/chess_setup.js`

**FIXER is an error trigger, not a layer.** Happy path `WATCHER → COMPUTE → RUNNER → CORE` stays untouched with zero added native calls; FIXER fires only on `script_throw`, `error_result`, `max_ms_exceeded`, `precondition_fail`, `no_draw`, `metadata_invalid` or `broken_state`. `LEARNER` remains success-only.

- **Trust storage (immutable script files):** `workspace/_global/trust.json` → fact `workspace._global.trust.json`, `workspace/_global/fixer_log.json` → fact `workspace._global.fixer_log.json` (100-entry ring buffer, ≤15,600 chars so SharedPreferences never truncates). Both inspectable in Settings ⚙️ → Workspace → Facts, alongside `fixer_trust_state`, `fixer_decision_log`, `fixer_escalation_queue`, `fixer_breaker_notice`.
- **State machine:** `draft → verified` (Preview PASS via `chess demo` / Quick Test, zero touches), `verified → trusted` (3+ consecutive live successes), `trusted → broken` (2+ consecutive live failures), `verified → draft` (2+ consecutive failures), `draft → broken` (2+ consecutive failures), `broken → draft` (`trust reset <script>` / future System 1 re-author). 3 consecutive failures in any mode fire the **3-strike breaker**: `agent.stopSession()` + `fixer_escalation_queue` for DOJ-AI + log `action_taken:stop_and_escalate`.
- **Script metadata:** `ChessCoPilot.METADATA = {name:'chess_prediction', version:'1.4.0', preconditions:['minimax_loaded','not_broken'], expected_result:'returns_best_backup_threat', on_failure:'demote_to_draft', max_ms:2000, safety:{forbidden_packages:[], max_taps_per_minute:60, require_confirm_for:[], max_session_minutes:30}}` plus guarded CommonJS `module.exports`. `core/script_runner.js` (`JoyScriptRunner.run`) validates all 7 required fields, checks trust + preconditions, wraps execution in `try/catch` + `max_ms`, routes success to `Fixer.onSuccess` and errors to `Fixer.onFailure`.
- **Wiring (zero regression):** `bridge.js` `chessDemo()` and `JoyMiniBot` `chess demo` route through `JoyScriptRunner.run('chess_prediction', {}, {mode:'preview'})`; native Tools Quick Test (`ChessCoPilot.demo()` direct) calls `JoyScriptRunner.onDirectPreview()` once; `skipTrustRecord:true` prevents double counting. v1.3.3.2 compact 155-char JSON, `drawn:0`, `draw_errors:3`, `hint:'ui_thread_blocked'`, `proof:'draw_test'` and main-thread guard remain intact; `main_thread_overlay_deadlock_avoided` is a planned skip, never a FIXER error.
- **MiniBot commands (session-INACTIVE safe):** `fixer test`, `fixer test 3x`, `fixer log`, `fixer log clear`, `trust status <script>`, `trust reset <script>`, `trust list`.
- **v1.4.0 limitation:** error-only detection (no screen-diff). A native pixel-hash before/after verification bridge is queued for v0.3.3; `overlay.setThinking(false)` notification is likewise deferred to v0.3.3 because it would reintroduce the main-thread `AgentBridge.dispatch` 4s stall.

## v1.3.3.2 — 2026-12-26 (ZERO-REBUILD HOT ENGINE — CHESS DEMO INTERCEPT + QUICK TEST ANR FIX)
**Version:** 1.3.3.2 · **Current Build Summary:** Zero-rebuild v1.3.3.2 hot engine: ANR-free main-thread demo, MiniBot `chess demo` interception restored (no LLM fallthrough), safe `drawTest` visible proof, bounded error facts and ready background-thread arrow API. Native async overlay bridge queued for v0.3.3.
**Files:** `manifest.json`, `UPDATE_HISTORY.md`, `config/learning.json`, `core/bridge.js`, `core/history.js`, `core/minibot.js`, `core/tools_registry.js`, `scripts/chess_prediction.js`

**Shared root cause (both issues):** `ToolsView.quickTest()` (`:105`) and `SkydiveForeground.localCommand()` (`:181`, via `SteerActivity.submit()` → `active.steer()`) call `HotEngine.evaluate(...)` **on Android's main thread**. `AgentBridge.dispatch()` (`:140-148`) does `main.post { session.dispatch(...) }` then `runBlocking { withTimeoutOrNull(4_000) { done.await() } ?: false }`. With an active screen-share session the posted work cannot run because the main thread is blocked → **4,000ms per `overlay.*` call**. v1.3.3.1 `renderArrows()` made 16 such calls (`overlay.clear` + 3 × [3 `drawLine` + `animateRipple` + `finger`]) = **64 seconds of UI-thread stall → ANR**. In `localCommand()`, the blocked evaluation threw / returned non-JSON → `runCatching` returned `null` → `SkydiveForeground.steer()` fell through to `peer?.steer(text)` → **LLM interpreted `chess demo` as a normal task and opened chess.com**. `SkydiveForeground.localCommand()` has NO `chess`/`demo` substring intercept; the deployed v1.3.3.1 aliases were correct — the deadlock was the intercept.

### Fix Issue 1 — `chess demo` route intercept
- Removing blocking `overlay.*` calls from `ChessCoPilot.demo()` makes `HotEngine.evaluate` return compact JSON in ~300ms, so `JoyMiniBot.handle("chess demo")` returns a non-null string and `localCommand()` never falls through to `peer.steer()` / LLM.
- No Kotlin edit and no alias workaround required; `chess demo`, `test chess`, `chess`, `chess preview`, `demo chess` all take the same `ChessCoPilot.demo()` path as Tools Quick Test; `chess difficulty` remains separate.
- `chess fen` also passes `allowOverlay=false` to avoid the same main-thread stall.

### Fix Issue 2 — Quick Test ANR
- `renderArrows(specs, allowOverlay)` / `draw(moves, layout, allowOverlay)` / `drawDemoArrows(allowOverlay)`: `allowOverlay=false` performs **zero** `overlay.clear` / `drawLine` / `animateRipple` / `finger` calls, returns honest `{drawn:0, draw_errors:3, skipped:true}` and records `last_chess_draw_error` (capped at 480 chars). Background-thread callers (`refresh()`, `js_call`) keep real verified arrows.
- `demo()` calls `renderArrows(specs, false)` and then exactly ONE safe `overlay.drawTest()` — `NativeDiagnostics.onMain()` executes inline when already on the main Looper, so it draws a 9s colored proof with zero deadlock. Compact JSON (155 chars) includes `drawn:0`, `draw_errors:3`, `hint:"ui_thread_blocked"`, `proof:"draw_test"` and the offline minimax result; full `planned_arrows` are saved in `chess_last_result` for `ChessCoPilot.drawDemoArrows()` on a background `js_call`.
- All v1.3.3.1 honesty improvements preserved (`drawn` counter, `draw_errors`, `hint`, `last_chess_draw_error`, verified `drawLine` truthfulness).

## v1.3.3.1 — 2026-12-26 (ZERO-REBUILD HOT ENGINE — ARROW VISIBILITY + CHESS DEMO ROUTE)
**Version:** 1.3.3.1 · **Current Build Summary:** Zero-rebuild v1.3.3.1 hot engine: verified arrow `drawLine` success, center-screen 10s demo/preview arrows, honest `draw_errors` diagnostics and unified `chess demo` route. Live play arrows remain 4s.
**Files:** `manifest.json`, `UPDATE_HISTORY.md`, `config/learning.json`, `core/cursors.js`, `core/history.js`, `core/minibot.js`, `core/tools_registry.js`, `scripts/chess_prediction.js`

**Root cause:** `JoyCursors.vectorArrow()` called `overlay.drawLine(...)` but discarded its Boolean return and always returned `true`. Because `AgentBridge.dispatch()` returns `false` when no screen-share session (`SkydiveForeground.active`) is running — and `SkydiveForeground.dispatch()` returns `done(false)` when `active !== this` — `drawn:3` was a false positive: zero lines were ever painted. In addition, `demo()` drew arrows on the uncalibrated `DEFAULT_LAYOUT` rect (150,150,700), and `chess demo` could fall through to the cloud LLM (returning difficulty options) instead of `ChessCoPilot.demo()`.

### Fixes
- `core/cursors.js`: `vectorArrow()` tracks every `overlay.drawLine()` result and returns `true` only when **all** segments return `true`; `linesVisible` guard unchanged.
- `scripts/chess_prediction.js`: `renderArrows()` increments `drawn` only on successful `vectorArrow()`; `drawDemoArrows()` draws 3 explicit center-screen 0..1000 preview arrows (`[300,300]→[500,400]`, `[400,400]→[600,500]`, `[500,300]→[700,500]`) for 10s (`DEMO_TTL_MS=10000`) when no workspace board layout exists; live play stays `ARROW_TTL_MS=4000` via `ttlMs('demo'|'live')`.
- Error truth: `memory.saveFact('last_chess_draw_error', ...)` on every draw, `draw_errors` + `hint:"start_share"` in compact `<160 char` demo JSON, full `errors` array in `chess_last_result`; failed draws are never cached.
- `core/minibot.js`: `chess demo` / `test chess` / `chess` / `chess preview` (punctuation-tolerant) now take the exact same `ChessCoPilot.demo()` path as Tools → ChessCoPilot Quick Test; difficulty selection separated into `chess difficulty`.
- Version bumped to `1.3.3.1` across manifest, banner, bridge, learning config, tool registry, history, setup helper and docs.

## v1.3.3 — 2026-12-26 (ZERO-REBUILD HOT ENGINE — CHESSCOPILOT SYSTEM 2 OFFLINE MINIMAX)
**Version:** 1.3.3 · **Current Build Summary:** Zero-rebuild v1.3.3 hot engine: ChessCoPilot System 2 offline minimax, per-app workspace board layout, orientation-correct arrows and compact offline demo(). Screen-share only, no injection; coordinates from live screen, not hardcoded.
**Files:** `manifest.json`, `UPDATE_HISTORY.md`, `config/learning.json`, `core/bridge.js`, `core/history.js`, `core/minibot.js`, `core/tools_registry.js`, `scripts/chess_prediction.js`, `scripts/chess_setup.js`

**Root cause:** `scripts/chess_prediction.js` v1.2.0 called `llm.callTextParallel` with 3 prompts and used a hardcoded `BOARD = { x1:150, y1:150, x2:850, y2:850, square:87.5 }`, so every arrow depended on cloud latency/invention and fixed screen coordinates.

### System 2 — 100% offline minimax engine (`scripts/chess_prediction.js`)
- **Zero `llm.*` / zero `net.*`** in the reflex path. `FEN -> legal moves -> minimax -> arrows -> touch` computed entirely in QuickJS.
- Full legal chess: FEN ↔ 8×8 board (`PNBRQK`/`pnbrqk`), pawn single/double/promotion/en passant, knight, bishop, rook, queen, king, castling rights update, check/checkmate/stalemate and 50-move draw.
- Evaluation: material (`p=100 n=320 b=330 r=500 q=900 k=20000`) + piece-square tables + bishop pair.
- Search: alpha-beta pruning, iterative deepening, MVV-LVA captures, checks/promotions and killer-move ordering, time + node caps so mobile stays <1s; `easy` depth 2 with ±15% deterministic eval noise, `normal` depth 4, `pro` depth 6 (falls back to deepest completed depth when the budget expires).
- Returns `{best, backup, threat, eval, ms, offline:true, ...}`; `threat` is the opponent's best reply to `best` computed by the same offline search.
- `ChessCoPilot.demo()` returns compact `<160 char` JSON (`drawn`, `best`, `backup`, `threat`, `eval`, `offline:true`, `ms`) so Tools → ChessCoPilot Quick Test never truncates before `offline`/`ms`; full details are saved in `chess_last_result`.

### Per-app workspace board layout & live coordinates
- Layout key: `workspace/{package}/chess/board_layout.json`, stored via `memory.saveFact` with `board {x, y, size, cell}`, `orientation` (`white_bottom` / `black_bottom`), `piece_templates`, `last_verified`, `confidence`.
- `square_to_pixel(sq, layout)` maps any square to the 0..1000 normalized grid with orientation flip; green best / yellow backup / red threat arrows are 7px wide via `JoyCursors.vectorArrow` and re-render on FEN change with a 4s visibility window cleared by `refresh()` / `demo()`.
- `readBoard(packageName, sampleSquare)` samples 64 square centers from a live MediaProjection screenshot → template match → FEN; returns clean `NO_LAYOUT`, `NO_PIXEL_BRIDGE` or `LOW_CONFIDENCE` codes instead of guessing. `refresh()` calls `readBoard` → `solveFromFen` → `draw` only when the FEN changes. The pure-JS pixel-bridge seam (`sampleSquare`) is ready for the v1.3.4 native pixel bridge; `solveFromFen(fen, difficulty)` is the full offline acceptance path today.
- `scripts/chess_setup.js` (`ChessSetup.setupBoard(packageName)`) is the **one-time System 1 vision calibration** using `llm.callVision` to save board rect, orientation and 16×16 piece templates into the per-app workspace. It is never called during normal play.
- `JoyMiniBot` adds `chess fen <FEN>` (offline solve + draw), `chess layout <package>` and `chess setup <package>` hints; `JoyrideCore.chessDemo()` added.

## v1.3.2 — 2026-12-26 (ZERO-REBUILD HOT ENGINE — MINIBOT DIAGNOSTIC ROUTING + 10-FINGER SPREAD)
**Version:** 1.3.2 · **Current Build Summary:** Zero-rebuild v1.3.2 hot engine: MiniBot diagnostic commands route directly to native bridge / offline co-pilots with zero LLM fallthrough, raw memory.recall and 10-finger spread proof.
**Files:** `manifest.json`, `UPDATE_HISTORY.md`, `config/learning.json`, `core/bridge.js`, `core/history.js`, `core/minibot.js`, `core/tools_registry.js`

### Fix A — MiniBot diagnostic commands routed locally (never LLM fallthrough)
**Root cause:** `JoyMiniBot.handle()` returned `null` for diagnostic commands, so `SkydiveForeground.localCommand()` forwarded them to `AgentLoop.steer()` → provider pool. The model invented answers (e.g. made-up `memory.recall` text) instead of returning native state.
- `engine status` / `engine probe` → `agent.engineProbe()` (already present, confirmed).
- `draw test` / `test draw` → `overlay.drawTest()` (already present, confirmed).
- `test touch` / `test 10-finger` / `multi-touch test` → `agent.touchTest()` (already present, confirmed).
- `pool demo` / `test pool` → `PoolCoPilot.demo()` via `JSON.stringify`, guarded by `typeof PoolCoPilot`.
- `chess demo` / `test chess` → `ChessCoPilot.demo()` via `JSON.stringify`, guarded by `typeof ChessCoPilot`.
- `touch shield status` / `touchshield status` → `memory.getFact('touch_shield_state', 'unknown')` (native `getFact` ignores defaults, so JS maps `""` → `"unknown"`).
- `touch shield` / `touchshield` → forces `overlay.setTouchLock(false)` and returns the `touch_shield_state` fact.
- `memory.recall("key")` / `memory.recall('key')` / `recall key` → parses the key and returns the raw `memory.recall(key)` bridge value, or literal `"null"` when empty (never LLM-summarized).

### Fix B — 10-finger spread proof (hot module; native coordinate change queued)
**Coordinate owner:** `test 10-finger` → `agent.touchTest()` (`AgentBridge.kt:44`) → `NativeDiagnostics.testTenFinger()` → `SkydiveGesture.testTenFinger()` (`SkydiveGesture.kt:109`), which hard-codes two staggered 5-finger waves at `x=200/350/500/650/800`, `y=260/680`, `duration=110ms`. Hot modules do **not** control those coordinates, so **no Kotlin edits in v1.3.2**; the native spread rewrite is queued in `PROJECT_STATE.md` → `PENDING_NATIVE_CONSOLIDATION` for **v0.3.3**.
- Added `test 10-finger spread` (plus hyphen-free alias `spread 10 fingers` / `spread fingers`, because `SkydiveForeground.localCommand()` intercepts any text containing `"10-finger"` when a session is active) → `JoyCursors.multiTouch` / `agent.multiTouch` with 2 rows of 5: `x=100/300/500/700/900`, `y=350/650` (0..1000 normalized), distinct `id`/`strokeId` 1–10, overlapping `startTimeMs`/`delay` ≈ 0, `durationMs`/`duration` = 300.
- Bumped manifest, bridge, learning config, MiniBot, tool registry, JoyHistory and startup banner to `v1.3.2` (`JoyEngine v1.3.2 Ready`).

## v1.3.1 — 2026-12-25 (NATIVE v0.3.2 + ZERO-REBUILD HOT ENGINE — ROOT-CAUSE FIXES)
**Version:** 1.3.1 · **Current Build Summary:** Native v0.3.2 + hot engine v1.3.1: live overlay draw fix, focusable PiP messenger, verified F1-F10 touch path, separate Engine and Tools screens and reliable in-app Stop.
**Files:** `manifest.json`, `UPDATE_HISTORY.md`, `config/learning.json`, `core/bridge.js`, `core/history.js`, `core/minibot.js`, `core/tools_registry.js`

**Added Features**
- **Engine screen** (Settings ⚙️ → Engine): QuickJS Running/Stopped status, active hot-module version, manifest URL, last probe/touch result, plus **Restart Engine**, **Engine Status Probe**, **Test Draw Lines**, **Test 10-Finger Touch (F1–F10)** and **Stop AI Session**.
- **Tools screen** (Settings ⚙️ → Tools): reads `installed_tools` / `installed_tools_json` and lists all 9 ACTIVE tools with version, description and quick test triggers.
- **SteerActivity focusable messenger** launched from the PiP bar tap / 💬 button: real keyboard input, `<10ms` MiniBot commands (`show lines`, `play normal`, `list tools`, `engine status`, `draw test`, `test 10-finger`), AI pool fallback and immediate inline reply + Toast.
- Native `agent.engineProbe()`, `agent.touchTest()`, `agent.stopSession()`, `overlay.drawTest()` JS bindings and matching `JoyMiniBot` commands.

**Bug Fixes**
- **Draw lines root cause fixed**: `JoyOverlayCanvas` clamped `captureW` (540 on the short edge from `SkydiveVideo.captureSize`) up to 1000, doubling X coordinates and pushing lines/circles/ripples/F1–F10 rings off screen; coordinates now map exactly once from the 0..1000 normalized grid.
- **PipBar messaging root cause fixed**: `TYPE_ACCESSIBILITY_OVERLAY` windows cannot host an IME even after clearing `FLAG_NOT_FOCUSABLE`; `SteerActivity` provides a real focusable input window while the overlay restores non-focusable state on collapse/dismiss.
- **10-finger multi-touch root cause fixed**: removed the `target == null` hard block, added `canPerformGestures` + stroke validation, two staggered 5-finger waves, `last_touch_error` fact and Toast on `onCancelled` / dispatch failure.
- **In-app Stop fixed**: removed `filterTouchesWhenObscured` from Home buttons, added **Stop AI Session** to the overflow menu, and removed the early `return` when `session.muted` was null.

## v1.3.0 — 2026-12-25 (ZERO-REBUILD HOT ENGINE — FEATURES FIRST)
**Version:** 1.3.0 · **Current Build Summary:** Features-first v1.3.0 hot engine: 9-tool live registry, 8 Ball Pool shared trajectory lines + F1/F2 dual-thumb auto-pilot, MiniBot difficulty-aware power scaling. Native UI polish and `tools/*.kt` split queued for one consolidated build at the end.
**Files:** `manifest.json`, `UPDATE_HISTORY.md`, `config/learning.json`, `core/bridge.js`, `core/history.js`, `core/tools_registry.js`, `scripts/pool_aim.js`

**Added Features**
- `core/tools_registry.js` (`JoyTools`): Live Tool Registry registering `MultiCursorTool`, `DrawLinesTool`, `TouchShieldTool`, `ScriptRunnerTool`, `MemoryPlaybookTool`, `ParallelAgentTool`, `MiniBotRouter`, `ChessCoPilot` and `PoolAimCoPilot` with version, `ACTIVE` status and description into `memory.saveFact("installed_tools", ...)` on every Restart Engine — inspect immediately in Settings ⚙️ → Workspace → Facts.
- `scripts/pool_aim.js` (`PoolCoPilot`): 8 Ball Pool Dual-Thumb Co-Pilot & Auto-Pilot with shared trajectory lines (cue stick rotation guide, cue ball → ghost ball → pocket path, gold bank/bounce dashed guide, power pullback vector) rendered on `JoyOverlayCanvas` for both player and screen-share stream.
- Simultaneous 2-cursor F1 + F2 gesture: F1 rotates/aligns the cue stick, F2 spawns directly on the power slider `(500,890)` and pulls back to the calculated shot power; respects `JoyMiniBot` difficulty scaling (`play easy` = gentler power/safer shots, `play pro` = full precision), plus offline `PoolCoPilot.demo()` and `PoolCoPilot.autoPilot()`.

**Bug Fixes**
- Shot geometry (ghost ball, cut angle, distance, power) computed locally in <10ms with zero cloud latency.
- Power pullback clamped to the on-screen power slider for every difficulty mode.
- All active tools immediately discoverable in Workspace → Facts via `installed_tools`.

## v1.2.0 — 2026-12-25 (ZERO-REBUILD HOT ENGINE)
**Version:** 1.2.0 · **Current Build Summary:** Zero-rebuild v1.2.0 hot engine: <10ms MiniBot router, 10-color visual cursors, Chess-Prediction Co-Pilot and full versioned release notes. Native PiP tap/focus fix queued for next consolidated APK.
**Files:** `manifest.json`, `UPDATE_HISTORY.md`, `config/learning.json`, `core/bridge.js`, `core/cursors.js`, `core/history.js`, `core/minibot.js`, `scripts/chess_prediction.js`

**Added Features**
- `core/minibot.js` (`JoyMiniBot`): local millisecond keyword + script router with zero cloud lag — `show lines` / `hide lines` / `clear lines`, `play easy` / `play normal` / `play pro`, `custom move ...` / `try ...`, `start ...` / `switch to ...`; state saved to `minibot_state`.
- `core/cursors.js`: F1–F10 each render with a unique high-contrast color (F1 Cyan, F2 Lime, F3 Magenta, F4 Gold, F5 Coral Red, F6 Violet, F7 Sky Blue, F8 Mint, F9 Orange, F10 Pink), plus teleport-spawn flash rings, hold/anchor pulses and curved drag trails.
- `scripts/chess_prediction.js` (`ChessCoPilot`): fast `llm.callTextParallel` text-only sub-agents evaluate best move, backup and opponent threat; draws Green (best), Yellow (backup) and Red (threat) arrows on the shared overlay.
- Rich Versioned Update History in `core/history.js` + `manifest.json`: every mini-update records Version, Date, Added Features, Bug Fixes and Current Build Summary, saved as full formatted release notes to `memory.saveFact("hot_update_history", ...)`.

**Bug Fixes**
- Overlay line vectors can now be hidden or cleared instantly without an engine restart.
- Custom multi-cursor gestures and speed/power/aggression scaling apply immediately instead of waiting for a model round-trip.
- Task switching cleanly stops the active loop, releases cursors and clears the canvas before launch.
- Runtime state persisted in memory facts (`minibot_state`, `hot_update_summary`) for in-app inspection.

## v1.1.1 — 2026-12-24 (HOT-FIX)
**Version:** 1.1.1 · **Current Build Summary:** Unlocked-by-default screen with explicit restart proof; native self-overlay exclusion queued for v0.3.1 APK.
**Files:** `manifest.json`, `config/learning.json`, `core/bridge.js`, `core/history.js`, `UPDATE_HISTORY.md`

**Added Features**
- Structured `history` array in `manifest.json` and `JoyHistory` startup version badge.
- Facts `hot_engine_version` / `hot_engine_history` / `hot_engine_banner` for in-app inspection.
- Non-blocking startup proof (`JoyEngine v1.1.1 Ready`).

**Bug Fixes**
- Disabled Auto-TouchShield (`touchShieldDefault: false`, `autoLockOnRun: false`).
- `core/bridge.js` explicitly calls `overlay.setTouchLock(false)` and `overlay.clear()` on every engine start/restart, resetting both `TouchShield` and the PiP lock button so the screen is never locked unless manually tapped.
- Fix screen-lock / PiP status-banner overlap during live runs.

## v1.1.0 — 2026-12-24
**Version:** 1.1.0 · **Current Build Summary:** Self-learning playbook engine active: recall before tasks, verify anchors after taps, reflect on failures.
**Files:** `manifest.json`, `core/playbook.js`

**Added Features**
- Self-Learning App & Game Playbook Engine with pre-task recall via `memory.getPlaybook` / `memory.recall` (natively injected into `AgentLoop.system()` before every step).
- Screen-diff-verified auto-save of `{elementRole, normalizedX, normalizedY, actionType}` anchors via `memory.savePlaybook`.
- Failure-Reflection Lesson Writer via `llm.callTextParallel` after 2 repeated failures on the same screen state.
- Starter reflexes: Firefox 1s search (Cursor F1 tap + Cursor F2 paste + Enter), 8 Ball Pool and Chess control zones.

**Bug Fixes**
- Prevented repeated mistakes by injecting recalled rules, anchors and lessons into `AgentLoop.system()`.

## v1.0.0 — 2026-12-24
**Version:** 1.0.0 · **Current Build Summary:** Baseline native core with GitHub Link → Install → Restart Engine hot-reload, provider pool, 10-cursor multi-touch and capture-visible overlay.
**Files:** `manifest.json`, `config/learning.json`, `core/playbook.js`, `core/cursors.js`, `core/parallel.js`, `core/bridge.js`

**Added Features**
- Initial hot-reloadable QuickJS core bundled with the Consolidated Native Core APK (v0.3.0-build.2).
- 10-cursor F1–F10 multi-touch helpers, capture-visible canvas overlay helpers, playbook memory helpers, parallel text reasoning and web lookup wrappers.

**Bug Fixes**
- None (baseline release).
