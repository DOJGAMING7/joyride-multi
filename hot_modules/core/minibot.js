// JoyMiniBot: local millisecond keyword + script router. Zero cloud lag.
// handle(text) returns a short status for local commands, or null when the text
// should fall back to AgentLoop.steer(...).

var JoyMiniBot = (function () {
  var MODES = {
    easy:   { speed: 0.6, power: 30, aggression: 'safe',      bend: 45 },
    normal: { speed: 1.0, power: 55, aggression: 'balanced',  bend: 28 },
    pro:    { speed: 1.6, power: 85, aggression: 'aggressive', bend: 12 }
  };
  var state = { mode: 'normal', speed: 1.0, power: 55, aggression: 'balanced',
                bend: 28, linesVisible: true, activeScript: '', running: false, lastCommand: '' };

  function persist() {
    try { memory.saveFact('minibot_state', JSON.stringify(state)); } catch (e) {}
  }

  function stop() {
    try { JoyCursors.releaseAll(); } catch (e) {}
    try { JoyCursors.clearCanvas(); } catch (e) {}
    state.running = false;
    state.activeScript = '';
    persist();
    return 'Stopped: canvas and cursors cleared';
  }

  function setMode(name) {
    var m = MODES[name] || MODES.normal;
    state.mode = name;
    state.speed = m.speed;
    state.power = m.power;
    state.aggression = m.aggression;
    state.bend = m.bend;
    persist();
    return 'Mode ' + name.toUpperCase() + ': speed ' + m.speed + 'x, power ' + m.power +
      '%, ' + m.aggression;
  }

  function numbers(text) {
    var found = [];
    var re = /-?\d+(?:\.\d+)?/g;
    var match;
    while ((match = re.exec(text)) !== null && found.length < 6) found.push(parseFloat(match[0]));
    return found;
  }

  /** Parse `memory.recall("key")` / `memory.recall('key')` / `recall key` -> raw key. */
  function recallKey(raw) {
    var s = String(raw || '').trim().replace(/;+\s*$/, '');
    var m = /^(?:memory\s*\.\s*recall|recall)\s*\(\s*(["']?)(.*?)\1\s*\)$/i.exec(s);
    if (m) return m[2].trim();
    m = /^(?:memory\s*\.\s*recall|recall)\s+(.+)$/i.exec(s);
    if (m) return m[1].trim().replace(/^["']/, '').replace(/["']$/, '').trim();
    return null;
  }

  /** Read raw bridge value only — never invent or summarize recalled facts. */
  function recallFact(raw) {
    var key = recallKey(raw);
    if (key === null || key === '') return 'null';
    var value = null;
    try { value = memory.recall(key); } catch (e) { return 'null'; }
    return value === null || value === undefined || value === '' ? 'null' : String(value);
  }

  function touchShieldStatus(forceUnlock) {
    if (forceUnlock) {
      try { overlay.setTouchLock(false); } catch (e) {}
    }
    var saved = '';
    try { saved = memory.getFact('touch_shield_state', 'unknown'); } catch (e) {}
    var text = saved ? String(saved) : 'unknown';
    return (forceUnlock ? 'Touch shield unlocked · state: ' : 'Touch shield: ') + text;
  }

  /** Spread 10 distinct strokes across 2 rows of 5 in the 0..1000 normalized grid. */
  function tenFingerSpread() {
    var xs = [100, 300, 500, 700, 900];
    var ys = [350, 650];
    var strokes = [];
    for (var row = 0; row < 2; row++) {
      for (var col = 0; col < 5; col++) {
        var id = row * 5 + col + 1;
        strokes.push({
          id: id, strokeId: id,
          x: xs[col], y: ys[row],
          phase: 'down', hold: false, spawn: true,
          delay: 0, startTimeMs: 0,
          duration: 300, durationMs: 300
        });
      }
    }
    var ok = typeof JoyCursors !== 'undefined'
      ? JoyCursors.multiTouch(strokes)
      : agent.multiTouch(JSON.stringify({ strokes: strokes }));
    state.lastCommand = 'test 10-finger spread';
    persist();
    return ok ? 'F1-F10 spread gesture dispatched (2 rows x 5, x=100/300/500/700/900, y=350/650)'
              : 'F1-F10 spread gesture rejected — see last_touch_error';
  }

  function customMove(rest) {
    var raw = rest.trim();
    // Direct multi-cursor JSON: {"strokes":[...]} or [{...}]
    if (raw.charAt(0) === '{' || raw.charAt(0) === '[') {
      var parsed = null;
      try { parsed = JSON.parse(raw); } catch (e) {}
      var strokes = parsed && parsed.strokes ? parsed.strokes : (parsed && parsed.length ? parsed : null);
      if (strokes && strokes.length) {
        var ok = JoyCursors.parallelDrag(strokes.slice(0, 10));
        state.lastCommand = 'custom move (json)';
        return ok ? 'Custom ' + strokes.length + '-cursor gesture fired' : 'Gesture rejected';
      }
    }
    var nums = numbers(raw);
    var angle = /angle\s*(-?\d+)/i.test(raw) ? parseFloat(/angle\s*(-?\d+)/i.exec(raw)[1])
        : (nums.length >= 1 ? nums[0] : 0);
    var power = /power\s*(\d+)/i.test(raw) ? parseFloat(/power\s*(\d+)/i.exec(raw)[1])
        : (nums.length >= 2 ? Math.min(100, Math.max(5, nums[1])) : state.power);
    var offset = /offset\s*(-?\d+)/i.test(raw) ? parseFloat(/offset\s*(-?\d+)/i.exec(raw)[1])
        : (nums.length >= 3 ? nums[2] : 0);
    var rad = angle * Math.PI / 180;
    var reach = 110 + power * 2.4;
    var sx = 500, sy = 760;
    var ex = Math.max(40, Math.min(960, Math.round(sx + Math.cos(rad) * reach)));
    var ey = Math.max(40, Math.min(960, Math.round(sy - Math.sin(rad) * reach)));
    var px = Math.round(-Math.sin(rad) * offset);
    var py = Math.round(-Math.cos(rad) * offset);
    var strokes2 = [
      { id: 1, x: sx, y: sy, to_x: ex + px, to_y: ey + py, phase: 'down',
        hold: false, duration: Math.round(90 / state.speed), bend: offset },
      { id: 2, x: 500, y: 890, to_x: 500, to_y: Math.min(980, 890 + Math.round(power / 2)),
        phase: 'down', hold: false, duration: Math.round(120 / state.speed), bend: 0 }
    ];
    var fired = JoyCursors.parallelDrag(strokes2);
    state.lastCommand = 'custom move';
    persist();
    return 'Custom move: angle ' + angle + ', power ' + power + '%, offset ' + offset +
      (fired ? ' -> F1+F2 fired' : ' (no active session)');
  }

  /** <10ms local router. Returns status text or null to fall back to cloud steer. */
  function handle(text) {
    var raw = String(text || '').trim();
    if (!raw) return null;
    var t = raw.toLowerCase().replace(/\s+/g, ' ');
    state.lastCommand = t;

    if (t === 'show lines' || t === 'show vectors') {
      state.linesVisible = JoyCursors.showLines(true);
      persist();
      return 'Overlay vectors ON';
    }
    if (t === 'hide lines' || t === 'hide vectors') {
      state.linesVisible = JoyCursors.showLines(false);
      JoyCursors.clearCanvas();
      persist();
      return 'Overlay vectors OFF';
    }
    if (t === 'clear lines' || t === 'clear vectors' || t === 'clear canvas') {
      JoyCursors.clearCanvas();
      return 'Overlay vectors cleared';
    }
    if (t === 'play easy' || t === 'play normal' || t === 'play pro')
      return setMode(t.replace('play ', ''));
    if (t === 'stop' || t === 'halt' || t === 'stop script') return stop();
    if (t === 'list tools' || t === 'show tools')
      return typeof JoyTools !== 'undefined' ? JoyTools.list() : 'No installed tool registry';
    if (t === 'engine status' || t === 'engine probe') return agent.engineProbe();
    if (t === 'draw test' || t === 'test draw') return overlay.drawTest();
    if (t === 'test touch' || t === 'test 10-finger' || t === 'multi-touch test') return agent.touchTest();
    if (t === 'pool demo' || t === 'test pool') {
      if (typeof PoolCoPilot === 'undefined') return 'PoolCoPilot not loaded';
      try { return JSON.stringify(PoolCoPilot.demo()); }
      catch (e) { return 'Pool demo error: ' + (e && e.message ? e.message : 'failed'); }
    }
    // v1.4.0: FIXER / Trust state commands (session-INACTIVE safe, <10ms, zero LLM).
    if (t === 'fixer log clear') {
      if (typeof Fixer === 'undefined') return 'Fixer not loaded';
      Fixer.clearLog();
      return JSON.stringify({ cleared: true, entries: 0 });
    }
    if (t === 'fixer log') {
      if (typeof Fixer === 'undefined') return 'Fixer not loaded';
      return JSON.stringify({ entries: Fixer.recent(5), total: Fixer.logCount() });
    }
    if (t === 'fixer test 3x' || t === 'fixer test x3') {
      if (typeof JoyScriptRunner === 'undefined' || typeof Fixer === 'undefined') return 'ScriptRunner not loaded';
      Fixer.reset('broken_test');
      var before = Fixer.logCount();
      var breaker = false, stopped = false, last = null;
      for (var bi = 0; bi < 3; bi++) {
        last = JoyScriptRunner.run('broken_test', {}, { mode: 'preview', synthetic: true });
        if (last.breaker_fired) { breaker = true; stopped = !!last.session_stopped; }
      }
      return JSON.stringify({ breaker_fired: breaker, session_stopped: stopped,
        log_entries: Fixer.logCount() - before, action: last ? last.fixer_action : 'none' });
    }
    if (t === 'fixer test') {
      if (typeof JoyScriptRunner === 'undefined') return 'ScriptRunner not loaded';
      var fr = JoyScriptRunner.run('broken_test', {}, { mode: 'preview', synthetic: true });
      return JSON.stringify({ caught: fr.caught === true, action: fr.fixer_action,
        trust_state: fr.trust_state, error: fr.error, breaker_fired: !!fr.breaker_fired });
    }
    if (t === 'trust list') {
      if (typeof Fixer === 'undefined') return 'Fixer not loaded';
      return JSON.stringify(Fixer.list());
    }
    var trustStatus = /^trust\s+status\s+(\S+)/.exec(t);
    if (trustStatus) {
      if (typeof Fixer === 'undefined') return 'Fixer not loaded';
      var ts = Fixer.getTrust(trustStatus[1]);
      return JSON.stringify({ script: trustStatus[1], state: ts.state,
        successes: ts.successes, failures: ts.failures,
        consecutive_failures: ts.consecutive_failures });
    }
    var trustReset = /^trust\s+reset\s+(\S+)/.exec(t);
    if (trustReset) {
      if (typeof Fixer === 'undefined') return 'Fixer not loaded';
      Fixer.reset(trustReset[1]);
      return JSON.stringify({ reset: true, script: trustReset[1], state: 'draft' });
    }
    // v1.3.3.1/1.4.0: chess demo is ALWAYS the same path as Tools Quick Test (JSON + arrows),
    // now gated by script metadata + FIXER Preview trust promotion.
    // Regex + punctuation stripping prevents any fallthrough to LLM difficulty-option answers.
    var tc = t.replace(/[.!?]+$/, '').trim();
    if (tc === 'chess' || /^chess\s+(demo|preview|test|run|show|arrows)$/.test(tc) ||
        tc === 'demo chess' || tc === 'test chess' || tc === 'test chess demo') {
      if (typeof ChessCoPilot === 'undefined') return 'ChessCoPilot not loaded';
      try {
        var out = typeof JoyScriptRunner !== 'undefined'
          ? JoyScriptRunner.run('chess_prediction', {}, { mode: 'preview' })
          : { ok: true, result: ChessCoPilot.demo() };
        return JSON.stringify(out.ok ? out.result : { error: out.error, fixer_action: out.fixer_action });
      } catch (e) { return 'Chess demo error: ' + (e && e.message ? e.message : 'failed'); }
    }
    if (t === 'chess difficulty' || t === 'chess levels' || t === 'chess modes') {
      return 'Chess difficulty: easy (depth 2, +/-15% noise), normal (depth 4), pro (depth 6 <1s). ' +
        'Set with "play easy" / "play normal" / "play pro". Run "chess demo" for JSON + arrows.';
    }
    if (/^chess\s+fen\b/.test(t)) {
      if (typeof ChessCoPilot === 'undefined') return 'ChessCoPilot not loaded';
      var fen = raw.replace(/^chess\s+fen\s*/i, '').trim();
      try {
        var solved = ChessCoPilot.solveFromFen(fen);
        // v1.3.3.2: MiniBot runs on Android's main thread -> no blocking overlay.* calls.
        var fenDraw = ChessCoPilot.draw(solved, ChessCoPilot.activeLayout(), false);
        solved.drawn = fenDraw.drawn;
        solved.draw_errors = fenDraw.draw_errors;
        solved.skipped = true;
        return JSON.stringify(solved);
      } catch (e) { return 'Chess FEN error: ' + (e && e.message ? e.message : 'failed'); }
    }
    if (/^chess\s+layout\b/.test(t)) {
      if (typeof ChessCoPilot === 'undefined') return 'ChessCoPilot not loaded';
      var pkg = raw.replace(/^chess\s+layout\s*/i, '').trim() || 'com.chess';
      var layout = ChessCoPilot.getBoardLayout(pkg);
      return layout ? JSON.stringify(layout) : 'No board layout saved for ' + pkg;
    }
    if (/^chess\s+setup\b/.test(t)) {
      if (typeof ChessSetup === 'undefined') return 'ChessSetup not loaded';
      var setupPkg = raw.replace(/^chess\s+setup\s*/i, '').trim() || 'com.chess';
      return 'System 1 one-time setup: open ' + setupPkg + ' at the starting position, ' +
        'then run await ChessSetup.setupBoard("' + setupPkg + '") — never called during play';
    }
    if (t === 'touch shield status' || t === 'touchshield status') return touchShieldStatus(false);
    if (t === 'touch shield' || t === 'touchshield') return touchShieldStatus(true);
    if (t === 'test 10-finger spread' || t === 'test 10 finger spread' ||
        t === 'spread 10 fingers' || t === 'spread fingers') return tenFingerSpread();
    if (/^memory\s*\.\s*recall\b|^recall\b/.test(t)) return recallFact(raw);
    if (/^custom move\b|^try\b/.test(t)) return customMove(raw.replace(/^(custom move|try)\s*/i, ''));

    var start = /^(start|switch to|launch|run)\s+(.+)$/.exec(raw);
    if (start) {
      stop();
      var target = start[2].trim();
      state.activeScript = target;
      state.running = true;
      persist();
      var launched = agent.launch(target);
      return 'Switched to "' + target + '"' + (launched ? '' : ' (start a task first)');
    }
    return null;
  }

  function stats() { return JSON.stringify(state); }
  function install() { persist(); return stats(); }

  return {
    VERSION: '1.4.0', state: state, handle: handle, route: handle,
    stop: stop, setMode: setMode, stats: stats, install: install
  };
})();

JoyMiniBot.install();
