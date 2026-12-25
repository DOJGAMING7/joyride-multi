// 8 Ball Pool Dual-Thumb Co-Pilot & Auto-Pilot.
// Shared trajectory lines (cue -> ghost ball -> pocket, plus bank/bounce guides) on
// JoyOverlayCanvas, and one simultaneous F1 (cue aim) + F2 (power slider) gesture
// respecting JoyMiniBot difficulty scaling. 100% local, zero cloud lag.

var PoolCoPilot = (function () {
  var VERSION = '1.3.0';
  var BALL_R = 18;
  var DEFAULT_CUE = { x: 500, y: 620 };
  var DEFAULT_TARGET = { x: 520, y: 420 };
  var CUE_AIM_ANCHOR = { x: 500, y: 760 };
  var POWER_ANCHOR = { x: 500, y: 890 };
  var MAX_PULL = 90;
  var POCKETS = [
    { x: 180, y: 180, name: 'top_left' },
    { x: 820, y: 180, name: 'top_right' },
    { x: 180, y: 820, name: 'bottom_left' },
    { x: 820, y: 820, name: 'bottom_right' },
    { x: 120, y: 500, name: 'middle_left' },
    { x: 880, y: 500, name: 'middle_right' }
  ];
  var COLORS = { aim: '#00e5ff', path: '#34c759', ghost: '#ffd600', bank: '#ffd600',
                 cue: '#ff00aa', power: '#76ff03', pocket: '#34c759' };

  function difficulty() {
    var s = (typeof JoyMiniBot !== 'undefined' && JoyMiniBot.state) ? JoyMiniBot.state : null;
    var mode = s ? s.mode : 'normal';
    return {
      mode: mode,
      speed: s ? s.speed : 1.0,
      power: s ? s.power : 55,
      aggression: s ? s.aggression : 'balanced',
      powerFactor: mode === 'easy' ? 0.65 : (mode === 'pro' ? 1.15 : 1.0),
      maxPower: mode === 'easy' ? 48 : (mode === 'pro' ? 100 : 82),
      precision: mode === 'pro' ? 1.0 : (mode === 'easy' ? 0.8 : 0.9)
    };
  }

  function clamp(v, lo, hi) { return Math.max(lo, Math.min(hi, v)); }
  function dist(a, b) {
    var dx = b.x - a.x, dy = b.y - a.y;
    return Math.sqrt(dx * dx + dy * dy);
  }
  function unit(dx, dy) {
    var len = Math.sqrt(dx * dx + dy * dy) || 1;
    return { x: dx / len, y: dy / len };
  }

  /** Pure offline shot geometry: ghost ball, cut angle, difficulty-scaled power, bank guide. */
  function plan(cue, target, pocket) {
    var c = cue || DEFAULT_CUE;
    var t = target || DEFAULT_TARGET;
    var p = pocket || POCKETS[1];
    var d = difficulty();
    var toPocket = unit(p.x - t.x, p.y - t.y);
    var ghost = { x: Math.round(t.x - toPocket.x * BALL_R * 2),
                  y: Math.round(t.y - toPocket.y * BALL_R * 2) };
    var aim = unit(ghost.x - c.x, ghost.y - c.y);
    var dot = clamp(aim.x * toPocket.x + aim.y * toPocket.y, -1, 1);
    var cutDeg = Math.acos(dot) * 180 / Math.PI;
    var rawPower = (28 + dist(c, t) * 0.07 + cutDeg * 0.6) *
                   d.powerFactor * (d.power / 55);
    var power = Math.round(clamp(rawPower, 14, d.maxPower));
    var pull = Math.round(power / 100 * MAX_PULL);
    var bank = cutDeg > 62;
    var bankPoint = null;
    if (bank) {
      // Reflect the target-to-pocket path off the nearest rail for a visible bank guide.
      var railX = Math.abs(t.x - 100) < Math.abs(t.x - 900) ? 100 : 900;
      var railY = Math.abs(t.y - 100) < Math.abs(t.y - 900) ? 100 : 900;
      bankPoint = Math.abs(t.x - railX) < Math.abs(t.y - railY)
        ? { x: railX, y: Math.round(t.y + (p.y - t.y) * 0.5) }
        : { x: Math.round(t.x + (p.x - t.x) * 0.5), y: railY };
    }
    return {
      version: VERSION, mode: d.mode, speed: d.speed, aggression: d.aggression,
      cue: c, target: t, pocket: p, ghost: ghost, aim: aim,
      cutDeg: Math.round(cutDeg * 10) / 10,
      angleDeg: Math.round(Math.atan2(aim.y, aim.x) * 180 / Math.PI * 10) / 10,
      distance: Math.round(dist(c, t)),
      power: power, pull: pull, bank: bank, bankPoint: bankPoint,
      powerEnd: { x: POWER_ANCHOR.x, y: Math.min(980, POWER_ANCHOR.y + pull) }
    };
  }

  function line(x1, y1, x2, y2, color, width) {
    return overlay.drawLine(x1, y1, x2, y2, color, width || 3);
  }
  function dashed(x1, y1, x2, y2, color) {
    for (var i = 0; i < 6; i++) {
      var a = i / 6, b = (i + 0.58) / 6;
      line(x1 + (x2 - x1) * a, y1 + (y2 - y1) * a,
           x1 + (x2 - x1) * b, y1 + (y2 - y1) * b, color, 3);
    }
  }

  /** Draw shared cue -> ghost -> pocket geometry + bank/power guides on JoyOverlayCanvas. */
  function drawTrajectory(p) {
    if (typeof JoyCursors !== 'undefined' && !JoyCursors.linesOn()) return false;
    // Cue stick rotation guide (magenta) and cue -> ghost aim line (cyan).
    JoyCursors.vectorArrow(p.cue.x, p.cue.y,
      Math.round(p.cue.x - p.aim.x * 165), Math.round(p.cue.y - p.aim.y * 165),
      COLORS.cue, 3, 0);
    JoyCursors.vectorArrow(p.cue.x, p.cue.y, p.ghost.x, p.ghost.y, COLORS.aim, 4, 0);
    // Ghost ball ring (gold) and object-ball path to pocket (green).
    overlay.drawCircle(p.ghost.x, p.ghost.y, BALL_R, COLORS.ghost, false);
    JoyCursors.vectorArrow(p.target.x, p.target.y, p.pocket.x, p.pocket.y, COLORS.path, 4, 0);
    overlay.drawCircle(p.pocket.x, p.pocket.y, 34, COLORS.pocket, false);
    overlay.animateRipple(p.pocket.x, p.pocket.y, COLORS.pocket);
    if (p.bank && p.bankPoint) {
      dashed(p.ghost.x, p.ghost.y, p.bankPoint.x, p.bankPoint.y, COLORS.bank);
      dashed(p.bankPoint.x, p.bankPoint.y, p.pocket.x, p.pocket.y, COLORS.bank);
    }
    // Power slider pullback vector (lime), visible to both player and screen-share.
    JoyCursors.vectorArrow(POWER_ANCHOR.x, POWER_ANCHOR.y,
      p.powerEnd.x, p.powerEnd.y, COLORS.power, 4, 0);
    return true;
  }

  /** F1 rotates/aligns the cue while F2 spawns on the power slider and pulls back. */
  function dualThumb(p) {
    var duration = Math.max(60, Math.round(180 / (p.speed || 1)));
    var aimEnd = {
      x: Math.round(clamp(p.cue.x + p.aim.x * 140, 40, 960)),
      y: Math.round(clamp(p.cue.y + p.aim.y * 140, 40, 960))
    };
    var strokes = [
      { id: 1, x: CUE_AIM_ANCHOR.x, y: CUE_AIM_ANCHOR.y,
        to_x: aimEnd.x, to_y: aimEnd.y, phase: 'down', hold: true,
        duration: duration, bend: 0 },
      { id: 2, x: POWER_ANCHOR.x, y: POWER_ANCHOR.y,
        to_x: p.powerEnd.x, to_y: p.powerEnd.y, phase: 'down', hold: false,
        duration: duration, bend: 0 }
    ];
    return JoyCursors.multiTouch(strokes);
  }

  function shoot(cue, target, pocket) {
    var p = plan(cue, target, pocket);
    drawTrajectory(p);
    var fired = dualThumb(p);
    p.fired = !!fired;
    return p;
  }

  /** Offline auto-pilot: choose the safest/highest-percentage pocket for the target ball. */
  function bestPocket(cue, target) {
    var c = cue || DEFAULT_CUE, t = target || DEFAULT_TARGET;
    var d = difficulty();
    var best = null, bestScore = Infinity;
    for (var i = 0; i < POCKETS.length; i++) {
      var p = plan(c, t, POCKETS[i]);
      var score = p.cutDeg * (d.mode === 'easy' ? 2.0 : 1.4) +
                  dist(t, POCKETS[i]) * (d.mode === 'easy' ? 0.05 : 0.12) +
                  (p.bank ? 35 : 0);
      if (score < bestScore) { bestScore = score; best = POCKETS[i]; }
    }
    return best;
  }

  /** Auto-pilot: pick pocket, draw shared trajectory and fire F1+F2 together. */
  function autoPilot(target, cue) {
    var t = target || DEFAULT_TARGET;
    var p = bestPocket(cue, t);
    return shoot(cue, t, p);
  }

  /** Offline check (no model call): draws geometry and fires a demonstration dual-thumb shot. */
  function demo(dryRun) {
    if (dryRun) return plan(DEFAULT_CUE, DEFAULT_TARGET, POCKETS[1]);
    return shoot(DEFAULT_CUE, DEFAULT_TARGET, POCKETS[1]);
  }

  return {
    VERSION: VERSION,
    POCKETS: POCKETS,
    COLORS: COLORS,
    DEFAULT_CUE: DEFAULT_CUE,
    DEFAULT_TARGET: DEFAULT_TARGET,
    CUE_AIM_ANCHOR: CUE_AIM_ANCHOR,
    POWER_ANCHOR: POWER_ANCHOR,
    difficulty: difficulty,
    plan: plan,
    drawTrajectory: drawTrajectory,
    dualThumb: dualThumb,
    bestPocket: bestPocket,
    shoot: shoot,
    autoPilot: autoPilot,
    demo: demo
  };
})();
