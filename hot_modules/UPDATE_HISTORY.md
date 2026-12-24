# Joyride Hot-Module Update History

Visible proof after **Install → Restart Engine** in Settings ⚙️:
- Hot-Sync status line shows `Joyride Self-Learning Core v1.1.1 · N files · Engine ready in ...ms`.
- Settings ⚙️ → Workspace → **Facts** → `hot_engine_version` contains `JoyEngine v1.1.1 Ready` plus this release's changelog.
- On Restart Engine, `JoyHistory` flashes a non-blocking, pass-through bottom-center version pill on the capture-visible canvas and auto-clears it.

## v1.1.1 — 2026-12-24 (HOT-FIX)
**Files changed:** `manifest.json`, `config/learning.json`, `core/bridge.js`, `core/history.js`, `UPDATE_HISTORY.md`
- Disabled Auto-TouchShield (`touchShieldDefault: false`, `autoLockOnRun: false`).
- `core/bridge.js` explicitly calls `overlay.setTouchLock(false)` and `overlay.clear()` on every engine start/restart, resetting both `TouchShield` and the PiP lock button so the screen is never locked unless manually tapped.
- Added structured `history` array in `manifest.json` and `core/history.js` (`JoyHistory`) with startup version badge `JoyEngine v1.1.1 Ready` and facts `hot_engine_version` / `hot_engine_history` / `hot_engine_banner`.
- Addresses the live screen-lock / PiP status-banner overlap; native window-exclusion and compact draggable PiP fixes are queued in `PROJECT_STATE.md` `PENDING_NATIVE_FIXES`.

## v1.1.0 — 2026-12-24
**Files changed:** `manifest.json`, `core/playbook.js`
- Self-Learning App & Game Playbook Engine with pre-task recall via `memory.getPlaybook` / `memory.recall` (natively injected into `AgentLoop.system()` before every step).
- Screen-diff-verified auto-save of `{elementRole, normalizedX, normalizedY, actionType}` anchors via `memory.savePlaybook`.
- Failure-Reflection Lesson Writer via `llm.callTextParallel` after 2 repeated failures on the same screen state.
- Starter reflexes: Firefox 1s search (Cursor F1 tap + Cursor F2 paste + Enter), 8 Ball Pool and Chess control zones.

## v1.0.0 — 2026-12-24
**Files changed:** `manifest.json`, `config/learning.json`, `core/playbook.js`, `core/cursors.js`, `core/parallel.js`, `core/bridge.js`
- Initial hot-reloadable QuickJS core bundled with the Consolidated Native Core APK (v0.3.0-build.2).
- 10-cursor F1–F10 multi-touch helpers, capture-visible canvas overlay helpers, playbook memory helpers, parallel text reasoning and web lookup wrappers.
