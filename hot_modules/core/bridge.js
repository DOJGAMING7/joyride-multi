// Joyride hot engine entry point, evaluated on every Install -> Restart Engine.
// v1.3.0: Live Tool Registry, 8 Ball Pool Dual-Thumb Co-Pilot & Auto-Pilot,
// MiniBot router, 10-color cursors, Chess-Prediction Co-Pilot and versioned history.
// Explicit force-unlock + clear on every start.
var JoyrideCore = {
  version: '1.3.0',
  cursors: 10,
  touchShieldDefault: false,
  autoLockOnRun: false,
  unlock: function () {
    try { overlay.setTouchLock(false); } catch (e) {}
    try { overlay.clear(); } catch (e) {}
    return true;
  },
  reload: function () { return agent.hotRestart(); },
  /** <10ms local command router; returns null for cloud fallback. */
  command: function (text) { return JoyMiniBot.handle(text); },
  /** Live registry of all ACTIVE engine tools (also saved to installed_tools fact). */
  tools: function () { return JoyTools.list(); },
  /** Offline 8 Ball Pool check: trajectory lines + F1 aim / F2 power gesture. */
  poolDemo: function () { return JSON.stringify(PoolCoPilot.demo()); },
  /** Full structured release notes for every hot update. */
  releaseNotes: function () { return JoyHistory.allNotes(); },
  /** Current v1.3.0 summary shown via startup badge and facts. */
  summary: function () { return JoyHistory.summary(); }
};

// Explicit force-unlock + clear on engine start/restart (never auto-lock).
JoyrideCore.unlock();
