# PROJECT_STATE.md — Joyride Multi Upgrade Continuity

Update this file after every DO/PASS cycle so a fresh agent can resume from one file.
Source map: `REPO_MAP.md`. Repo: `https://github.com/Manishkumarsingh41/joyride-multi` @ `bf83df44` (matches installed APK `joyride-multi-0.3.0.apk`, package `inc.fun.joyride.multi`, v0.3.0).

## PASSED
- **Custom OpenAI-Compatible Provider Pool (baseline, present in installed APK 0.3.0)**: `LlmProvider` enum (11 providers incl. `CUSTOM` OpenAI-compatible endpoint), encrypted key storage in `LlmSettings` (AndroidKeyStore alias `joyride.llm`), `/models` browsing, `ProviderView` UI, `LlmRouter` auto-switch backups. Confirmed by APK DEX + source commit match; phone live test by user TBD.
- **MediaProjection screen-share + AccessibilityService pipeline (baseline, preserve intact)**: `MainActivity.share()` → `SkydiveForeground` → `ScreenGrabber` (API path) / `SkydivePeer` WebRTC (Skydive path) + `SkydiveWindows` + `SkydiveGesture` + `SkydiveOverlays`.
- **QuickJS runtime (baseline)**: `io.github.dokar3:quickjs-kt-android:1.0.3` + `libquickjs.so` already bundled.
- **GitHub Actions APK build (baseline)**: `.github/workflows/build.yml` publishes release APK on push to main/master.

## DO (ACTIVE)
- **Phase 0 — REA, backup & continuity (this document + `REPO_MAP.md`)**: COMPLETE in Plan mode (read-only). User confirmed (2026-12-24): fork upstream into `DOJGAMING7/joyride-multi`, working copy at `/data/user/0/ai.antigem/files/home/projects/joyride-multi`, first DO item = hot-reload scaffold. Awaiting switch out of Plan mode to execute fork/clone/backup and start DO.
- **First DO item once confirmed (single modular sub-feature, GitHub hot-reload only)**: `hot_modules/` scaffold + in-app Hot-Reload Bar (GitHub Raw Manifest URL → validate JS/JSON with QuickJS → Install → Restart Engine <1s) + `build.yml` `paths-ignore` for `hot_modules/**` so Phase 1 pushes never trigger APK rebuilds. No native code changes.

## PENDING

### Order 0 — Cleanup & safety (native build batch)
1. Remove stock promos: Discord link in `MainActivity.kt:147`, `"Join our Discord"` banner in `SetupViews.kt:452,515-520`, `home_credit` x.com link in `strings.xml:10`.
2. Add `/backups/pre_patch/` copies of every file before first edit; keep `PROJECT_STATE.md` at repo root.
3. Add `paths-ignore` in `.github/workflows/build.yml` (and/or hot-modules branch) to eliminate rebuild spam.

### Pillar 4 — Hot-reload & script engine (Phase 1, JS/JSON modules)
4. `hot_modules/` manifest format + safe downloader + JS/JSON syntax validator + in-app Hot-Reload Bar + Restart Engine.
5. Native Bridge API (thin Kotlin adapter over existing hooks): `overlay.drawLine()`, `overlay.clear()`, `agent.multiTouch()`, `memory.getPlaybook()`.
6. Embedded QuickJS local script runner (`<50ms`, zero tokens) for deterministic macros.

### Pillar 1 — Self-learning engine (Phase 1 modules + Phase 2 persistence)
7. Persistent App Playbooks keyed by `packageName + resolution/orientation`; Pre-Task Recall injected into `AgentLoop` prompt.
8. Persistent Game Rulebooks & Control Anchors keyed by game packageName.
9. Failure-Reflection Self-Correction: screen-diff no-change / loop → 1-sentence root-cause lesson saved to Playbook.
10. Auto-Skill Crystallization: save successful multi-step sequences as reusable local macros.

### Pillar 2 — 10-cursor multi-touch (Phase 2 native OS feature)
11. 10 concurrent `StrokeDescription` paths in `SkydiveGesture` (F1–F10) via `GestureDescription.Builder`.
12. Zero-travel Smart Cursor Summoning (park F1; teleport-spawn F2–F10 at target).
13. Batch Multi-Cursor Combos in one API turn (e.g. open app → recall playbook → tap + set text + enter).

### Pillar 3 — Dual-brain routing (Phase 1 classifier + Phase 2 parallel coroutines)
14. Capability-aware Vision vs Text-Only classification of saved provider pool models.
15. Parallel text-only sub-agents (`coroutineScope { async }`): chess branching, geometry/math (pool aim), background web search.

### Pillar 4 — Overlay canvas & animations (Phase 2 native)
16. Transparent pass-through `FLAG_NOT_TOUCHABLE` draw-lines canvas captured in MediaProjection, tap ripples, swipe trails, F1–F10 indicators, pulsing thinking border, 1-tap toggle/clear.

### Pillar 5 — UI/UX & Control Hub (Phase 2 native)
17. Settings menu (⚙️) next to Start: Provider Pool with Vision/Text-Only tags, Hot-Sync URL, Global Instructions, Personality, Touch-Shield, Overlay/Animation toggles, Workspace.
18. Unified TaskLauncher: Start button + Chatbox text input → one immediate launch path.
19. Text-First Floating PiP bar over other apps: text command, mid-task steer, Touch-Shield lock, Hard Stop.
20. Touch-Shield transparent WindowManager layer (yield ~50ms during `dispatchGesture`), PiP clickable above shield.
21. Control Hub: ChatGPT-style chatbox with live tool/cursor logs, persistent Instructions Box, personality presets, Workspace viewer/edit/delete for memories, playbooks, scripts, keys.
22. Consolidated native build + `BUILD_REPORT.md` verifying imports, Gradle deps, manifest entries, Bridge signatures.

## ARCHITECTURE_NOTES
- **Repo identity**: `Manishkumarsingh41/joyride-multi` commit `bf83df44d91cb9f2ab4599ef2d81281d92f7a90a`; namespace `inc.fun.joyride`, applicationId `inc.fun.joyride.multi`, minSdk 26 / targetSdk 37 / compileSdk 37, AGP 9.4.1, JDK 21, Java 17.
- **Key files** (full paths in `REPO_MAP.md`):
  - `app/src/main/java/inc/fun/joyride/MainActivity.kt` — `Page` enum, `show()`, `typeTask()`, `startTask(task)`, `share()`, `onActivityResult(SCREEN)`, `options()`, `providerActions`.
  - `app/src/main/java/inc/fun/joyride/art/SetupViews.kt` — `HomeView`, `SetupView`, `SkydiveAccessView`.
  - `app/src/main/java/inc/fun/joyride/art/ProviderView.kt` — provider setup UI, `ProviderView.Actions`.
  - `kernel/service/src/inc/fun/joyride/skydive/SkydiveForeground.kt` — `dispatch(method: String, p: JSONObject, done: (Boolean) -> Unit)`, `scene()`, `frame()`, `end()`, `caption()`; `active` / `session` StateFlow.
  - `kernel/service/src/inc/fun/joyride/skydive/SkydiveWindows.kt` — AccessibilityService; `instance`, `target()`, `keepEndPill()`, `navigationAllowed()`.
  - `kernel/service/src/inc/fun/joyride/skydive/SkydiveGesture.kt` — single-pointer `apply(method, p, width, height, done)`; `dispatch(stroke, done)` calls `ax.dispatchGesture`.
  - `kernel/service/src/inc/fun/joyride/skydive/SkydiveOverlays.kt` — `TYPE_ACCESSIBILITY_OVERLAY` + `FLAG_NOT_TOUCHABLE`; `announce()`, `draw(params,w,h)`, `point(x,y,press,travelMs)`, `hideCaption()`, `close()`.
  - `kernel/service/src/inc/fun/joyride/agent/ScreenGrabber.kt` — MediaProjection VirtualDisplay → `Shot(jpeg, width, height)`.
  - `kernel/service/src/inc/fun/joyride/agent/AgentLoop.kt` — `Look`, `AgentPhone`, `Reply`, `Outcome`, `run(words)`, `system(normalized)`, `usesGrid(model)` (gemini/gemma/qwen-3 → 0..1000).
  - `kernel/service/src/inc/fun/joyride/agent/AgentPeer.kt` — ties `ScreenGrabber`, `LlmRouter`, `AgentLoop`, `SkydiveForeground.dispatch`; `openRunner(context, config, patient)`.
  - `kernel/service/src/inc/fun/joyride/agent/LlmProvider.kt` / `LlmSettings.kt` / `LlmRouter.kt` / `LlmClient.kt` / `Backups.kt` — provider pool & auto-switch.
- **Bridge API signatures to implement (thin facade, no changes to core signatures)**:
  - `overlay.drawLine(x1,y1,x2,y2,color,width)` → `SkydiveForeground.dispatch("skydive_ink", {"xy":[...],"size":...,"color":...})` → `SkydiveOverlays.draw()`
  - `overlay.clear()` → `dispatch("skydive_ink", {"clear":true})`
  - `agent.multiTouch(fingers:[{id,x,y,phase,...}])` → new `dispatch("multi_touch", ...)` → `SkydiveGesture` builder with up to 10 `StrokeDescription`s
  - `memory.getPlaybook(packageName, width, height)` → local JSON file / SharedPreferences read, injected before `AgentLoop.run()`
- **Lessons learned**:
  - `build.yml` builds APK on **any** push to main → must add `paths-ignore` before Phase 1 pushes or "zero rebuild spam" fails.
  - `DOJGAMING7` GitHub token has pull-only on upstream repo → fork under `DOJGAMING7` (or user grants push) required.
  - QuickJS dependency already bundled; no Room/Compose dependency — prefer SharedPreferences/JSON + View-based UI to avoid new Gradle deps and first-build failures.
  - `SkydiveOverlays` uses `TYPE_ACCESSIBILITY_OVERLAY`, so drawn lines are already captured by MediaProjection; a Touch-Shield must be a separate window with touch interception and PiP above it.
  - `SkydiveForeground.dispatch()` rejects input unless `input_window == generation && w != 0`; any multi-cursor bridge must honor this guard.
