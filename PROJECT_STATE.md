# PROJECT_STATE.md — Joyride Multi Upgrade Continuity

Update this file after every DO/PASS cycle so a fresh agent can resume from one file.
Source map: `REPO_MAP.md`. Build audit: `BUILD_REPORT.md`.
Upstream: `Manishkumarsingh41/joyride-multi` @ `bf83df44` (matches installed APK `joyride-multi-0.3.0.apk`, `inc.fun.joyride.multi`, v0.3.0).
Fork: `DOJGAMING7/joyride-multi` (`main`); local clone `/data/user/0/ai.antigem/files/home/projects/joyride-multi`.

## PASSED
- **Custom OpenAI-Compatible Provider Pool (baseline)**: `LlmProvider` enum (11 providers incl. `CUSTOM` OpenAI-compatible endpoint), AndroidKeyStore-encrypted keys (`joyride.llm`), `/models` browsing, `ProviderView`, `LlmRouter` auto-switch backups. Preserved intact; live phone test by user TBD.
- **MediaProjection screen-share + AccessibilityService pipeline (baseline)**: `MainActivity.share()` → `SkydiveForeground` → `ScreenGrabber` / `SkydivePeer` + `SkydiveWindows` + `SkydiveGesture` + `SkydiveOverlays`. Preserved intact.
- **QuickJS runtime (baseline)**: `io.github.dokar3:quickjs-kt-android:1.0.3` + `libquickjs.so` bundled; no new Gradle deps added.
- **Phase 0 REA, backup & CI spam guard**: `REPO_MAP.md`, `PROJECT_STATE.md`, 13 pre-patch backups in `backups/pre_patch/`, `.github/workflows/build.yml` `paths-ignore` for `hot_modules/**`, `PROJECT_STATE.md`, `REPO_MAP.md`, `BUILD_REPORT.md`, `backups/**`.

## DO (ACTIVE — one consolidated native pass, awaiting live PASS test)
- **DO #1 — Consolidated native core scaffold**: implemented and staged locally; single push to `main` to trigger one GitHub Actions APK build.
  - GitHub Hot-Reload: `HotSyncBar` (Raw Manifest URL → Install → Restart Engine <1s), `HotModules` (staged download + JSON parse + QuickJS `compile` validation before atomic swap), `HotEngine` (live QuickJS with per-script error capture), starter `hot_modules/` (manifest + 4 JS modules + learning JSON).
  - Native `AgentBridge`: `agent.multiTouch`, `launch`, `steer`, `hotRestart`; `overlay.drawLine/drawCircle/animateRipple/finger/setThinking/clear/setTouchLock`; `memory.getPlaybook/savePlaybook/getFact/saveFact/recall`; `llm.callVision/callTextParallel`; `net.webSearch`.
  - 10-cursor multi-touch (`SkydiveGesture.multiTouch`, up to 10 `StrokeDescription`, zero-travel teleport spawn, F1–F10 indicators, `continueStroke` release); Touch-Shield (`TouchShield`, ~50 ms yield per gesture); floating text-first PiP bar (`PipBar`, steer/lock/stop).
  - Canvas overlay (`JoyOverlayCanvas` inside existing `TYPE_ACCESSIBILITY_OVERLAY` window, captured in MediaProjection): lines, circles, ripples, F1–F10 badges, pulsing thinking border, toggles/clear.
  - Self-learning: `JoySettings` per-app playbooks, pre-task recall injected into `AgentLoop.system`, failure-reflection lessons on repeated/looping failures, macro storage, global rules + personality, Vision/Text-Only provider tags, parallel text-only sub-agents, DuckDuckGo web search.
  - UI: Settings (⚙️) screen with provider pool tags, Hot-Sync URL, Global Rules, Personality, Touch-Shield/Overlay/Animation/PiP/Voice toggles, Workspace viewer/clear; unified Start button + in-app typed task launcher; all stock Discord / x.com promos removed.
  - `BUILD_REPORT.md` written with import, permission, Gradle and bridge-signature audit.

## PENDING
- CI fix #1 (run 51659445380): 6 Kotlin compile errors fixed cleanly — missing `InputType` import in `SetupViews.kt`, missing `Compat` import in `WebSearch.kt`, `JoyOverlayCanvas.setEnabled` hiding `View.setEnabled` (renamed `setDrawEnabled`), recursive property type in `PipBar.lock` (explicit `Button` type), `GestureDescription.Builder.strokeCount` unavailable (tracked locally in `SkydiveGesture.releaseFingers`). Re-pushed to `main` for the passing build.
- **CI GREEN**: run `51659921447` on commit `d1a7a93` — `assembleRelease`, `testDebugUnitTest`, `lintRelease`, `node --test` all passed. Release `v0.3.0-build.2`: `https://github.com/DOJGAMING7/joyride-multi/releases/download/v0.3.0-build.2/joyride-multi-0.3.0.apk` (debug-signed; uninstall previous build first). Artifact `joyride-multi-0.3.0`: `https://github.com/DOJGAMING7/joyride-multi/actions/runs/51659921447/artifacts/17798309044`. Raw manifest: `https://raw.githubusercontent.com/DOJGAMING7/joyride-multi/main/hot_modules/manifest.json` (HTTP 200). Note: fork push events did not auto-trigger Actions; workflow was dispatched manually with `gh workflow run build.yml --ref main`.
- User live PASS test on phone:
  1. Settings ⚙️ → paste `https://raw.githubusercontent.com/DOJGAMING7/joyride-multi/main/hot_modules/manifest.json` → Install → Restart Engine.
  2. Type a task in the home box → Start → verify screen-share + PiP bar (steer, Touch-Shield lock, Stop).
  3. Verify 10-cursor F1–F10 multi-touch, overlay canvas visible in screen-share, playbook recall/lesson persistence, Vision vs Text-Only tags, parallel text sub-agents, no stock promos.
- Phase 1 hot-module iterations (JS/JSON only, no APK rebuild) after PASS/DO feedback.
- Optional Control Hub expansion: live tool/cursor log panel and in-app script editor.

## ARCHITECTURE_NOTES
- **Repo identity**: `Manishkumarsingh41/joyride-multi` commit `bf83df44d91cb9f2ab4599ef2d81281d92f7a90a`; namespace `inc.fun.joyride`, applicationId `inc.fun.joyride.multi`, minSdk 26 / targetSdk 37 / compileSdk 37, AGP 9.4.1, Kotlin 2.3.10, JDK 21, Java 17.
- **Key files** (full paths in `REPO_MAP.md`, bridge table in `BUILD_REPORT.md`):
  - `app/src/main/java/inc/fun/joyride/MainActivity.kt` — `Page` (incl. `SETTINGS`), `show()`, `startTask()`, `launchTask()`, `share()`, `options()`.
  - `app/src/main/java/inc/fun/joyride/art/SetupViews.kt` — `HomeView` (typed task launcher + Settings ⚙️), `SetupView`, `SkydiveAccessView`.
  - `app/src/main/java/inc/fun/joyride/art/{SettingsView,HotSyncBar}.kt` — settings & hot-reload UI.
  - `kernel/service/src/inc/fun/joyride/agent/{JoySettings,HotModules,AgentBridge,WebSearch}.kt` — persistence, QuickJS loader/engine, native bridge, web search.
  - `kernel/service/src/inc/fun/joyride/skydive/{JoyOverlayCanvas,TouchShield,PipBar}.kt` + `SkydiveForeground`, `SkydiveGesture`, `SkydiveOverlays`, `SessionPeer`.
  - `kernel/service/src/inc/fun/joyride/agent/{AgentLoop,AgentPeer,AgentAction,LlmProvider,LlmSettings,LlmRouter,LlmClient}.kt`.
- **Lessons learned**:
  - `build.yml` builds on any push until `paths-ignore` — now set for hot-module/docs/backups paths.
  - No local Java/JDK/Kotlin/Gradle → GitHub Actions is the only compile check; conservative Kotlin against verified APIs (QuickJS v1.0.3 source checked).
  - `AgentLoop` trailing-lambda call sites in `AgentLoopTest.kt` require `ask` to remain the last constructor param; `HomeView` 4-arg call sites in `SetupTest.kt` require default params for new args.
  - `SkydiveForeground.dispatch()` `input_window == generation && w != 0` guard preserved for physical input; passive bridge methods handled before it.
  - `SkydiveOverlays` is `TYPE_ACCESSIBILITY_OVERLAY` + `FLAG_NOT_TOUCHABLE`; Touch-Shield and PiP are separate accessibility-overlay windows, PiP above shield.
  - Voice is strictly optional (`voiceEnabled` default `false`); typed tasks never request microphone permission.
