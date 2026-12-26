// F1-F10 simultaneous cursors with distinct high-contrast colors, teleport-spawn
// flash rings, hold/anchor pulses and curved drag trails. 0..1000 normalized grid.

var JoyCursors = (function () {
  var COLORS = {
    1: '#00e5ff', // F1 Cyan
    2: '#76ff03', // F2 Lime
    3: '#ff00aa', // F3 Magenta
    4: '#ffd600', // F4 Gold
    5: '#ff5252', // F5 Coral Red
    6: '#b388ff', // F6 Violet
    7: '#40c4ff', // F7 Sky Blue
    8: '#00e676', // F8 Mint
    9: '#ff9100', // F9 Orange
    10: '#ff80ab' // F10 Pink
  };
  var linesVisible = true;

  function color(id) { return COLORS[id] || COLORS[1]; }
  function showLines(on) { linesVisible = !!on; return linesVisible; }
  function linesOn() { return linesVisible; }

  /** Teleport-spawn a labeled cursor with a matching flash ring. */
  function spawn(id, x, y) {
    var n = Math.max(1, Math.min(10, Math.round(Number(id) || 1)));
    var c = color(n);
    overlay.finger(n, x, y);
    overlay.animateRipple(x, y, c);
    return c;
  }

  /** Concentric anchor rings while a finger is held down. */
  function holdPulse(id, x, y) {
    if (!linesVisible) return false;
    var c = color(id);
    overlay.drawCircle(x, y, 42, c, false);
    overlay.drawCircle(x, y, 24, c, false);
    overlay.animateRipple(x, y, c);
    return true;
  }

  /** Straight or gently curved vector arrow (quadratic Bezier sampled into lines).
   *  Returns true ONLY when every overlay.drawLine call succeeds (native returns a Boolean).
   *  v1.3.3.1: never swallow a false/failed drawLine — callers must see the error. */
  function vectorArrow(x1, y1, x2, y2, colorName, width, bend) {
    if (!linesVisible) return false;
    var c = colorName || '#00e5ff';
    var w = width || 4;
    var b = Number(bend) || 0;
    var ok = true;
    function seg(ax, ay, bx, by) {
      if (overlay.drawLine(ax, ay, bx, by, c, w) !== true) ok = false;
    }
    if (b === 0) {
      seg(x1, y1, x2, y2);
    } else {
      var dx = x2 - x1, dy = y2 - y1;
      var len = Math.sqrt(dx * dx + dy * dy) || 1;
      var cx = (x1 + x2) / 2 - (dy / len) * b;
      var cy = (y1 + y2) / 2 + (dx / len) * b;
      var px = x1, py = y1;
      for (var i = 1; i <= 8; i++) {
        var t = i / 8, u = 1 - t;
        var nx = u * u * x1 + 2 * u * t * cx + t * t * x2;
        var ny = u * u * y1 + 2 * u * t * cy + t * t * y2;
        seg(px, py, nx, ny);
        px = nx; py = ny;
      }
    }
    var ang = Math.atan2(y2 - y1, x2 - x1);
    var head = 22;
    var a1 = ang + 2.55, a2 = ang - 2.55;
    seg(x2, y2, x2 + Math.cos(a1) * head, y2 + Math.sin(a1) * head);
    seg(x2, y2, x2 + Math.cos(a2) * head, y2 + Math.sin(a2) * head);
    return ok;
  }

  /** Curved drag trail for a moving finger, ending with a spawn flash. */
  function curveTrail(id, fromX, fromY, toX, toY, bend) {
    var n = Math.max(1, Math.min(10, Math.round(Number(id) || 1)));
    vectorArrow(fromX, fromY, toX, toY, color(n), 3, bend === undefined ? 32 : bend);
    spawn(n, toX, toY);
    overlay.animateRipple(toX, toY, color(n));
    return true;
  }

  /** Up to 10 concurrent StrokeDescriptions with per-cursor colors and visual helpers. */
  function multiTouch(strokes) {
    if (!strokes || strokes.length > 10) return false;
    for (var i = 0; i < strokes.length; i++) {
      var s = strokes[i];
      var id = Math.max(1, Math.min(10, Math.round(Number(s.id) || (i + 1))));
      if (s.phase === 'up') continue;
      spawn(id, s.x, s.y);
      if (s.to_x !== undefined && s.to_y !== undefined)
        curveTrail(id, s.x, s.y, s.to_x, s.to_y, s.bend);
      if (s.hold) holdPulse(id, s.x, s.y);
    }
    return agent.multiTouch(JSON.stringify({ strokes: strokes }));
  }

  function fingerDown(id, x, y, hold) {
    return multiTouch([{ id: id, x: x, y: y, phase: 'down', hold: hold !== false, duration: 60 }]);
  }
  function fingerMove(id, x, y, duration) {
    return multiTouch([{ id: id, x: x, y: y, phase: 'down', hold: true, duration: duration || 120 }]);
  }
  function fingerUp(id, x, y) {
    return multiTouch([{ id: id, x: x, y: y, phase: 'up', duration: 20 }]);
  }
  function multiTap(points) {
    var strokes = [];
    for (var i = 0; i < points.length && i < 10; i++) {
      strokes.push({ id: i + 1, x: points[i].x, y: points[i].y, phase: 'down', duration: 60 });
    }
    return multiTouch(strokes);
  }
  function parallelDrag(strokes) { return multiTouch(strokes); }

  function releaseAll() {
    var up = [];
    for (var id = 1; id <= 10; id++) up.push({ id: id, x: 500, y: 500, phase: 'up', duration: 20 });
    return agent.multiTouch(JSON.stringify({ strokes: up }));
  }

  function aimLine(x1, y1, x2, y2, colorName, width) {
    return vectorArrow(x1, y1, x2, y2, colorName || COLORS[1], width || 3, 0);
  }
  function aimCircle(x, y, r, colorName) {
    if (!linesVisible) return false;
    return overlay.drawCircle(x, y, r, colorName || COLORS[1], false);
  }
  function tapRipple(x, y, colorName) { return overlay.animateRipple(x, y, colorName || COLORS[1]); }
  function clearCanvas() { return overlay.clear(); }
  function touchLock(on) { return overlay.setTouchLock(!!on); }
  function thinking(on) { return overlay.setThinking(!!on); }

  return {
    COLORS: COLORS, color: color, showLines: showLines, linesOn: linesOn,
    spawn: spawn, holdPulse: holdPulse, vectorArrow: vectorArrow, curveTrail: curveTrail,
    multiTouch: multiTouch, fingerDown: fingerDown, fingerMove: fingerMove, fingerUp: fingerUp,
    multiTap: multiTap, parallelDrag: parallelDrag, releaseAll: releaseAll,
    aimLine: aimLine, aimCircle: aimCircle, tapRipple: tapRipple,
    clearCanvas: clearCanvas, touchLock: touchLock, thinking: thinking
  };
})();

// Backwards-compatible global helpers.
function multiTouch(strokes) { return JoyCursors.multiTouch(strokes); }
function fingerDown(id, x, y, hold) { return JoyCursors.fingerDown(id, x, y, hold); }
function fingerMove(id, x, y, duration) { return JoyCursors.fingerMove(id, x, y, duration); }
function fingerUp(id, x, y) { return JoyCursors.fingerUp(id, x, y); }
function multiTap(points) { return JoyCursors.multiTap(points); }
function parallelDrag(strokes) { return JoyCursors.parallelDrag(strokes); }
function aimLine(x1, y1, x2, y2, color) { return JoyCursors.aimLine(x1, y1, x2, y2, color); }
function aimCircle(x, y, r, color) { return JoyCursors.aimCircle(x, y, r, color); }
function tapRipple(x, y, color) { return JoyCursors.tapRipple(x, y, color); }
function clearCanvas() { return JoyCursors.clearCanvas(); }
function touchLock(on) { return JoyCursors.touchLock(on); }
function thinking(on) { return JoyCursors.thinking(on); }
