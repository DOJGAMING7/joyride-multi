// CHESS-PREDICTION Co-Pilot: fast text-only parallel sub-agents evaluate candidate
// moves, then draw Green (best), Yellow (backup) and Red (opponent threat) arrows
// on the shared capture-visible canvas.

var ChessCoPilot = (function () {
  var GREEN = '#34c759', YELLOW = '#ffd600', RED = '#ff5252';
  var BOARD = { x1: 150, y1: 150, x2: 850, y2: 850, square: 87.5 };

  function squareCenter(sq) {
    var m = /^([a-h])([1-8])$/i.exec(String(sq || '').trim());
    if (!m) return null;
    var file = m[1].toLowerCase().charCodeAt(0) - 97;
    var rank = parseInt(m[2], 10);
    return {
      x: Math.round(BOARD.x1 + file * BOARD.square + BOARD.square / 2),
      y: Math.round(BOARD.y2 - (rank - 1) * BOARD.square - BOARD.square / 2)
    };
  }

  function parseMove(text, fallback) {
    var s = String(text || '');
    var m = /([a-h][1-8])\s*(?:-|–|→|>|to)\s*([a-h][1-8])/i.exec(s);
    if (m) return (m[1] + m[2]).toLowerCase();
    m = /\b([a-h][1-8][a-h][1-8])\b/i.exec(s);
    if (m) return m[1].toLowerCase();
    m = /\b([a-h][1-8])\b/i.exec(s);
    return m ? m[1].toLowerCase() : (fallback || '');
  }

  function drawMove(from, to, color) {
    var a = squareCenter(from), b = squareCenter(to);
    if (!a || !b) return false;
    var ok = JoyCursors.vectorArrow(a.x, a.y, b.x, b.y, color, 5, 18);
    overlay.animateRipple(b.x, b.y, color);
    overlay.finger(1, a.x, a.y);
    return ok;
  }

  /** Draw best (green), backup (yellow) and opponent threat (red) arrows. */
  function draw(moves) {
    if (!moves) return { drawn: 0 };
    var best = moves.best || (moves[0] && moves[0].move) || '';
    var backup = moves.backup || (moves[1] && moves[1].move) || '';
    var threat = moves.threat || (moves[2] && moves[2].move) || '';
    var count = 0;
    if (best.length >= 4) { drawMove(best.slice(0, 2), best.slice(2, 4), GREEN); count++; }
    if (backup.length >= 4) { drawMove(backup.slice(0, 2), backup.slice(2, 4), YELLOW); count++; }
    if (threat.length >= 4) { drawMove(threat.slice(0, 2), threat.slice(2, 4), RED); count++; }
    return { drawn: count, best: best, backup: backup, threat: threat };
  }

  /** Ask fast text-only parallel sub-agents for best, backup and threat. */
  async function analyze(position) {
    var pos = String(position || 'current chess position on screen').slice(0, 1500);
    var prompts = [
      'Chess position: ' + pos + '\nGive ONLY the single best move in algebraic notation (e.g. e2e4). No explanation.',
      'Chess position: ' + pos + '\nGive ONLY the second-best backup move in algebraic notation. No explanation.',
      'Chess position: ' + pos + '\nGive ONLY the opponent\'s strongest immediate threat move in algebraic notation. No explanation.'
    ];
    var raw = await llm.callTextParallel(prompts);
    var answers = [];
    try {
      var parsed = JSON.parse(raw);
      if (parsed && typeof parsed.length === 'number') answers = parsed;
      else if (typeof parsed === 'string') answers = [parsed];
    } catch (e) { answers = [raw]; }
    var result = {
      best: parseMove(answers[0]),
      backup: parseMove(answers[1]),
      threat: parseMove(answers[2])
    };
    draw(result);
    return result;
  }

  /** Instant visual demo without any model call. */
  function demo() { return draw({ best: 'e2e4', backup: 'g1f3', threat: 'f8c5' }); }

  return {
    COLORS: { best: GREEN, backup: YELLOW, threat: RED },
    BOARD: BOARD, squareCenter: squareCenter, parseMove: parseMove,
    draw: draw, analyze: analyze, demo: demo
  };
})();
