# PROJECT_STATE.md — Joyride Multi Upgrade Continuity

Update this file after every DO/PASS cycle so a fresh agent can resume from one file.
Source map: `REPO_MAP.md`. Build audit: `BUILD_REPORT.md`.
Upstream: `Manishkumarsingh41/joyride-multi` @ `bf83df44` (matches installed APK `joyride-multi-0.3.0.apk`, `inc.fun.joyride.multi`, v0.3.0).
Fork: `DOJGAMING7/joyride-multi` (`main`); local clone `/data/user/0/ai.antigem/files/home/projects/joyride-multi`.

## CURRENT MODE
**Native v0.3.1 APK build (one build) + Phase 1 Zero-Rebuild Hot-Reload Mode afterwards.** The three `PENDING_NATIVE_FIXES` are compiled Kotlin, so this single v0.3.1 build is required. After it is green, return strictly to `hot_modules/**` + `PROJECT_STATE.md` pushes (`paths-ignore` → no APK rebuilds); users tap Install → Restart Engine in Settings ⚙️.

## PASSED
- **Native v0.3.1 Hot-Fixes (commit `680ed41`, CI run `51760242856`) — CI GREEN, awaiting user live PASS**: self-overlay exclusion in `SkydiveWindows`, 48dp collapsed draggable edge `PipBar` below status banner (detached when idle), TouchShield strictly unlocked by default, native 2-second `"JoyEngine v1.1.1 Ready"` Toast on Install/Restart Engine. Release `v0.3.1-build.4`: `https://github.com/DOJGAMING7/joyride-multi/releases/download/v0.3.1-build.4/joyride-multi-0.3.1.apk` (SHA256 `9f5879f46decccb74f5e2162ab469b967bc7b9d822c80bfb17d065455f7d38cb`; debug-signed, uninstall previous build first). `assembleRelease`, `testDebugUnitTest`, `lintRelease`, `node --test` all passed.
- **Consolidated Native Core Scaffold (v0.3.0-build.2, commit `d1a7a93`, CI run `51659921447`) — LIVE PASS CONFIRMED by user**: GitHub Hot-Reload (Install → Restart Engine), native `AgentBridge`, 10-cursor F1–F10 multi-touch, capture-visible overlay canvas, Touch-Shield, text-first floating PiP bar, Settings ⚙️, unified typed task launcher, provider pool with Vision/Text-Only tags, self-learning recall/lessons, no stock promos. `assembleRelease`, `testDebugUnitTest`, `lintRelease`, `node --test` all green.
- **Custom OpenAI-Compatible Provider Pool (baseline)**: `LlmProvider` enum (11 providers incl. `CUSTOM` OpenAI-compatible endpoint), AndroidKeyStore-encrypted keys (`joyride.llm`), `/models` browsing, `ProviderView`, `LlmRouter` auto-switch backups. Preserved intact.
- **MediaProjection screen-share + AccessibilityService pipeline (baseline)**: `MainActivity.share()` → `SkydiveForeground` → `ScreenGrabber` / `SkydivePeer` + `SkydiveWindows` + `SkydiveGesture` + `SkydiveOverlays`. Preserved intact.
- **QuickJS runtime (baseline)**: `io.github.dokar3:quickjs-kt-android:1.0.3` + `libquickjs.so` bundled; no new Gradle deps added.
- **Phase 0 REA, backup & CI spam guard**: `REPO_MAP.md`, `PROJECT_STATE.md`, 13 pre-patch backups in `backups/pre_patch/`, `.github/workflows/build.yml` `paths-ignore` for `hot_modules/**`, `PROJECT_STATE.md`, `REPO_MAP.md`, `BUILD_REPORT.md`, `backups/**`.

## DO (ACTIVE)
- **NATIVE v0.3.1 — All 3 PENDING_NATIVE_FIXES implemented in Kotlin (single APK build)**:
  1. **Self-Overlay Exclusion**: `SkydiveWindows.onAccessibilityEvent` ignores all events from `inc.fun.joyride.multi`; new `AccessibilityWindowInfo.belongsToSelf()` filters our own `PipBar` / `JoyOverlayCanvas` / `TouchShield` windows out of `windows` in `target()` and `onCreateInputMethod()`. `AgentLoop.visible()` can no longer be triggered by our own overlays → never pauses with `"This screen needs you. I'll continue afterwards."`
  2. **Compact Draggable Edge PiP + Detached When Idle**: `PipBar` rewritten as a 48dp collapsed edge pill (`Joy`) docked at `topInset + 64dp` below the status banner with `FLAG_NOT_FOCUSABLE`; tap expands into `Steer Joy…` / `Send` / `🔓` / `Stop` / `–`, drag works in both states, `–` collapses. `SkydiveOverlays.applySettings()` and `SkydiveForeground.end()` detach PipBar and TouchShield whenever no task is running. TouchShield starts `FLAG_NOT_TOUCHABLE` and `applySettings()` forces `setTouchLock(false)` — only a manual lock tap enables blocking.
  3. **Native 2-Second Toast**: `HotSyncBar.engineToast()` shows `Toast.makeText(context, "JoyEngine v$version Ready", Toast.LENGTH_SHORT)` on Install and Restart Engine (reads live manifest version, currently `v1.1.1`).
  - Version bumped to `versionCode = 31`, `versionName = "0.3.1"`; 8 pre-patch Kotlin/Gradle files backed up in `backups/pre_patch_v031/`; `BUILD_REPORT.md` §8 updated.
- **HOT-FIX v1.1.1 — Unlocked Screen + Versioned Update Proof** (pushed to `main`, zero APK rebuild):
  - `config/learning.json`: `touchShieldDefault: false`, `autoLockOnRun: false`.
  - `core/bridge.js`: explicit `overlay.setTouchLock(false)` + `overlay.clear()` on every engine start/restart, resetting both `TouchShield` and the PiP lock button so the screen is never locked unless manually tapped.
  - `manifest.json` v1.1.1 with structured `history` array (1.0.0, 1.1.0, 1.1.1: dates, files changed, bullet changes), `banner: "JoyEngine v1.1.1 Ready"`; new `core/history.js` (`JoyHistory`) auto-runs on Restart Engine, saves `hot_engine_version` / `hot_engine_history` / `hot_engine_banner` facts and flashes a non-blocking, self-clearing bottom-center version pill on the capture-visible canvas; new `UPDATE_HISTORY.md`.
  - Live proof: Settings ⚙️ Hot-Sync status line shows `v1.1.1`, Workspace → Facts → `hot_engine_version` shows `JoyEngine v1.1.1 Ready` + changelog.
- **DO #1 — Self-Learning App & Game Playbook Engine** (`hot_modules/core/playbook.js`, `hot_modules/manifest.json` v1.1.0): implemented, locally validated, pushed to `main` for live Hot-Sync PASS test.
  - **Pre-Task Recall**: `JoyPlaybook.preTask(pkg)` calls `memory.getPlaybook(pkg)` + `memory.recall(pkg)` and returns a priority prompt block (rules, anchors, lessons, macros, control zones, ready reflexes); the native `AgentLoop.system()` already injects `settings.contextFor(pkg)` before every model step, so saved playbooks automatically skip discovery frames.
  - **Auto-Save Learned Anchors**: `JoyPlaybook.observe(pkg, action, beforeState, afterState, opts)` verifies a screen diff, then saves `{elementRole, normalizedX, normalizedY, actionType, screenState, savedAt}` into `pb.anchorMap` plus a native-recall-readable `anchors` string via `memory.savePlaybook`; `recordTap`/`recordSwipe` wrappers and optional `observeVision` (vision-verified diff) included. Duplicate anchors and no-change frames are ignored.
  - **Failure-Reflection Lesson Writer**: `JoyPlaybook.failure(pkg, stateKey, reason)` counts failures per screen state; on the 2nd failure calls `llm.callTextParallel` (fast text-only pool) via `reflect()` for a 1-sentence root-cause rule, permanently appending it to `pb.lessons` and `pb.rules` through `memory.savePlaybook`.
  - **Pre-Loaded Starter Reflexes** (idempotent `JoyPlaybook.seed()` on Restart Engine; learned data never overwritten): Firefox `org.mozilla.firefox` 1-second search reflex (Cursor F1 tap address bar `(500,105)` + Cursor F2 paste + Enter, macro + rules + anchors), 8 Ball Pool `com.miniclip.eightballpool` cue/aim/power/pocket control zones and 2-cursor aim+shoot reflex, Chess `com.chess` + Lichess `org.lichess.mobileapp` board square grid/rules/anchors.
  - Backwards-compatible globals `pbLoad`, `pbSave`, `pbRemember`, `pbAnchor`, `pbRecall`, `factGet`, `factSet` preserved.

## PENDING
- **CI GREEN for v0.3.1**: run `51760242856` on commit `680ed41` — `assembleRelease`, `testDebugUnitTest`, `lintRelease`, `node --test` all passed; artifact `joyride-multi-0.3.1` (`https://github.com/DOJGAMING7/joyride-multi/actions/runs/51760242856/artifacts/17838493875`), release `v0.3.1-build.4`.
- CI fix #2 (run 51759906951): `SkydiveOverlays.applySettings()` compared `SkydiveForeground.active === ax` (incompatible types `SkydiveForeground?` and `SkydiveWindows`); replaced with `SkydiveForeground.active != null`. Re-pushed and re-dispatched `build.yml`.
- User live PASS test of v0.3.1: no `"This screen needs you"` on own overlays, 48dp collapsed edge pill below status banner that expands on tap, unlocked TouchShield by default, `JoyEngine v1.1.1 Ready` native Toast on Install / Restart Engine.
- User live PASS test of v1.1.1 hot modules: Settings ⚙️ → Install → Restart Engine, confirm `v1.1.1` status + `JoyEngine v1.1.1 Ready` badge/fact + unlocked screen (no screen-lock or status-banner overlap).
- User live PASS test: Settings ⚙️ → paste `https://raw.githubusercontent.com/DOJGAMING7/joyride-multi/main/hot_modules/manifest.json` → Install → Restart Engine, then verify starter recall (Firefox / 8 Ball Pool / Chess), anchor auto-save, failure reflection, and Firefox 1s search reflex.
- Phase 1 DO #2+ hot-module iterations (JS/JSON only, no APK rebuild) after PASS/DO feedback.
- Optional Control Hub expansion: live tool/cursor log panel and in-app script editor.

## ARCHITECTURE_NOTES
- **CI**: fork push events did not auto-trigger Actions on the initial commit; workflow was dispatched manually with `gh workflow run build.yml --ref main`. Phase 1 pushes intentionally produce no workflow runs (`paths-ignore`).
- **Release**: `v0.3.0-build.2` → `https://github.com/DOJGAMING7/joyride-multi/releases/download/v0.3.0-build.2/joyride-multi-0.3.0.apk` (debug-signed; uninstall previous build first).
- **Raw manifest URL**: `https://raw.githubusercontent.com/DOJGAMING7/joyride-multi/main/hot_modules/manifest.json` (currently v1.1.1).
- **Versioned history**: `hot_modules/UPDATE_HISTORY.md` and `manifest.json` `history` array (`JoyHistory.HISTORY`).
- **Repo identity**: `Manishkumarsingh41/joyride-multi` commit `bf83df44d91cb9f2ab4599ef2d81281d92f7a90a`; namespace `inc.fun.joyride`, applicationId `inc.fun.joyride.multi`, minSdk 26 / targetSdk 37 / compileSdk 37, AGP 9.4.1, Kotlin 2.3.10, JDK 21, Java 17.
- **Key files** (full paths in `REPO_MAP.md`, bridge table in `BUILD_REPORT.md`):
  - `hot_modules/manifest.json`, `hot_modules/core/{playbook,cursors,parallel,bridge}.js`, `hot_modules/config/learning.json` — Phase 1 zero-rebuild surface.
  - `app/src/main/java/inc/fun/joyride/MainActivity.kt` — `Page` (incl. `SETTINGS`), `show()`, `startTask()`, `launchTask()`, `share()`, `options()`.
  - `app/src/main/java/inc/fun/joyride/art/SetupViews.kt` — `HomeView` (typed task launcher + Settings ⚙️), `SetupView`, `SkydiveAccessView`.
  - `app/src/main/java/inc/fun/joyride/art/{SettingsView,HotSyncBar}.kt` — settings & hot-reload UI.
  - `kernel/service/src/inc/fun/joyride/agent/{JoySettings,HotModules,AgentBridge,WebSearch}.kt` — persistence, QuickJS loader/engine, native bridge, web search.
  - `kernel/service/src/inc/fun/joyride/skydive/{JoyOverlayCanvas,TouchShield,PipBar}.kt` + `SkydiveForeground`, `SkydiveGesture`, `SkydiveOverlays`, `SessionPeer`.
  - `kernel/service/src/inc/fun/joyride/agent/{AgentLoop,AgentPeer,AgentAction,LlmProvider,LlmSettings,LlmRouter,LlmClient}.kt`.
- **Lessons learned**:
  - `JoySettings.recall(pkg)` renders only `rules`, `anchors`, last 8 `lessons` and `macros` names → starter reflexes and learned anchors must be written into those fields to reach `AgentLoop.system()`.
  - `AgentBridge` exposes no direct `type_text`/`press_key`; hot modules steer the native agent via `agent.steer(...)` and `agent.multiTouch(...)`, while the native agent handles type/Enter through its own action set.
  - `AgentLoop` trailing-lambda call sites in `AgentLoopTest.kt` require `ask` to remain the last constructor param; `HomeView` 4-arg call sites in `SetupTest.kt` require default params for new args.
  - `SkydiveForeground.dispatch()` `input_window == generation && w != 0` guard preserved for physical input; passive bridge methods handled before it.
  - `SkydiveOverlays` is `TYPE_ACCESSIBILITY_OVERLAY` + `FLAG_NOT_TOUCHABLE`; Touch-Shield and PiP are separate accessibility-overlay windows, PiP above shield.
  - Voice is strictly optional (`voiceEnabled` default `false`); typed tasks never request microphone permission.
  - Local Node simulation with mocked native globals verifies starter seeding, recall, anchor auto-save, failure reflection, vision diff and Firefox reflex before pushing.
