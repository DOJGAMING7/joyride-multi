// Joyride hot engine entry point, evaluated on every Install -> Restart Engine.
// v1.3.2: Live Tool Registry, 8 Ball Pool Dual-Thumb Co-Pilot & Auto-Pilot,
// MiniBot diagnostic command routing (native bridge, never LLM fallthrough),
// 10-finger spread proof, focusable PiP messenger and versioned history.
// Explicit force-unlock + clear on every start.
var JoyrideCore = {
  version: '1.3.2',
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
  /** Native Engine status / live draw / 10-finger touch diagnostics. */
  probe: function () { return agent.engineProbe(); },
  drawTest: function () { return overlay.drawTest(); },
  touchTest: function () { return agent.touchTest(); },
  stopSession: function () { return agent.stopSession(); },
  /** Current v1.3.2 summary shown via startup badge and facts. */
  summary: function () { return JoyHistory.summary(); }
};

// Explicit force-unlock + clear on engine start/restart (never auto-lock).
JoyrideCore.unlock();
