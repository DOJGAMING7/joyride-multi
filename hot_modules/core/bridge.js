// Joyride hot engine entry point, evaluated on every Install -> Restart Engine.
// v1.1.1 hot-fix: force-unlock Touch-Shield and clear the canvas on startup so the
// floating PiP bar never locks the screen or trips the protected-overlay detector.
var JoyrideCore = {
  version: '1.1.1',
  cursors: 10,
  touchShieldDefault: false,
  autoLockOnRun: false,
  unlock: function () {
    try { overlay.setTouchLock(false); } catch (e) {}
    try { overlay.clear(); } catch (e) {}
    return true;
  },
  reload: function () { return agent.hotRestart(); }
};

// Explicit force-unlock + clear on engine start/restart (never auto-lock).
JoyrideCore.unlock();
