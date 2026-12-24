// JoyHistory: versioned update history + startup visual proof.
// Runs automatically when Restart Engine completes: records the active version in
// memory.saveFact("hot_engine_version", ...) and flashes a clean, non-blocking
// bottom-center version pill on the capture-visible canvas.

var JoyHistory = (function () {
  var VERSION = '1.1.1';
  var BANNER = 'JoyEngine v1.1.1 Ready';

  var HISTORY = [
    {
      version: '1.0.0',
      date: '2026-12-24',
      files: ['manifest.json', 'config/learning.json', 'core/playbook.js', 'core/cursors.js', 'core/parallel.js', 'core/bridge.js'],
      changes: [
        'Initial hot-reloadable QuickJS core with 10-cursor F1-F10 multi-touch helpers',
        'Capture-visible canvas overlay helpers (lines, circles, ripples, touch lock)',
        'Playbook memory helpers, parallel text reasoning and web lookup wrappers'
      ]
    },
    {
      version: '1.1.0',
      date: '2026-12-24',
      files: ['manifest.json', 'core/playbook.js'],
      changes: [
        'Self-Learning App & Game Playbook Engine with pre-task recall',
        'Screen-diff-verified auto-save of learned anchors via memory.savePlaybook',
        'Failure-reflection lesson writer via llm.callTextParallel after 2 repeated failures',
        'Starter reflexes: Firefox 1s search (F1 tap + F2 paste + Enter), 8 Ball Pool and Chess control zones'
      ]
    },
    {
      version: '1.1.1',
      date: '2026-12-24',
      files: ['manifest.json', 'config/learning.json', 'core/bridge.js', 'core/history.js', 'UPDATE_HISTORY.md'],
      changes: [
        'DISABLE Auto-TouchShield: touchShieldDefault=false and autoLockOnRun=false',
        'Force overlay.setTouchLock(false) + overlay.clear() on every engine start/restart',
        'Fix screen-lock / PiP status-banner overlap during live runs',
        'Add v1.1.1 versioned history and non-blocking startup version badge (JoyEngine v1.1.1 Ready)'
      ]
    }
  ];

  function latest() {
    return HISTORY[HISTORY.length - 1];
  }

  /** Non-blocking, self-expiring bottom pill flash (ripple shapes auto-clear natively). */
  function flash() {
    try {
      overlay.clear();
      overlay.setTouchLock(false);
      overlay.setThinking(false);
      // Bottom-center capsule: overlapping expanding rings, capture-visible and pass-through.
      var xs = [410, 445, 480, 520, 555, 590];
      for (var i = 0; i < xs.length; i++) {
        overlay.animateRipple(xs[i], 940, '#00c8ff');
      }
      overlay.animateRipple(500, 940, '#34c759');
      return BANNER;
    } catch (e) { return BANNER; }
  }

  function banner() { return BANNER; }

  function install() {
    var entry = latest();
    var proof = BANNER + ' | docs ' + entry.date + ' | ' + entry.changes.join(' | ');
    try { memory.saveFact('hot_engine_version', proof); } catch (e) {}
    try { memory.saveFact('hot_engine_history', JSON.stringify(HISTORY)); } catch (e) {}
    try { memory.saveFact('hot_engine_banner', BANNER); } catch (e) {}
    return flash();
  }

  return {
    VERSION: VERSION,
    BANNER: BANNER,
    HISTORY: HISTORY,
    latest: latest,
    banner: banner,
    flash: flash,
    clear: function () { try { overlay.clear(); } catch (e) {} return true; },
    install: install
  };
})();

// Automatic startup proof on every Restart Engine.
JoyHistory.install();
