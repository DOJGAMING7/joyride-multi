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
    VERSION: '1.3.1', state: state, handle: handle, route: handle,
    stop: stop, setMode: setMode, stats: stats, install: install
  };
})();

JoyMiniBot.install();
