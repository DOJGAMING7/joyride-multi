// CHESS-PREDICTION Co-Pilot — v1.4.0 SYSTEM 2 (100% OFFLINE ENGINE).
// Zero AI API calls, zero network calls. Pixel/FEN -> minimax -> draw -> touch.
// Per-app board layout is read from workspace/{package}/chess/board_layout.json.
// One-time System 1 vision calibration lives in scripts/chess_setup.js only.
// v1.3.3.2: ZERO blocking overlay.* calls inside demo()/MiniBot hot commands
// (fixes main-thread AgentBridge.dispatch 4s-per-call deadlock + LLM fallthrough).
// v1.4.0: FULL script metadata contract for JoyScriptRunner + FIXER Preview gate.
// Honesty preserved: drawn, draw_errors, hint, last_chess_draw_error.

var ChessCoPilot = (function () {
  var VERSION = '1.4.0';
  /** DOJ-Engine script metadata contract (checked by JoyScriptRunner / FIXER). */
  var METADATA = {
    name: 'chess_prediction',
    version: '1.4.0',
    offline: true,
    preconditions: [
      'minimax_loaded',
      'not_broken'
    ],
    expected_result: 'returns_best_backup_threat',
    on_failure: 'demote_to_draft',
    max_ms: 2000,
    safety: {
      forbidden_packages: [],
      max_taps_per_minute: 60,
      require_confirm_for: [],
      max_session_minutes: 30
    }
  };
  var MAX_ERROR_FACT_CHARS = 480;
  var GREEN = '#34c759', YELLOW = '#ffd600', RED = '#ff5252';
  var START_FEN = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1';
  var DEFAULT_LAYOUT = {
    package: 'default',
    board: { x: 150, y: 150, size: 700, cell: 87.5 },
    orientation: 'white_bottom',
    last_verified: '2026-12-26',
    confidence: 1.0
  };
  var DIFFICULTY = {
    easy:   { depth: 2, budgetMs: 60,  nodeCap: 2500,  noise: 0.15 },
    normal: { depth: 4, budgetMs: 170, nodeCap: 10000, noise: 0 },
    pro:    { depth: 6, budgetMs: 300, nodeCap: 20000, noise: 0 }
  };
  var ARROW_TTL_MS = 4000;   // live play: 3-5s visible; cleared on next refresh() tick
  var DEMO_TTL_MS = 10000;   // demo/preview: 10s visible so arrows can be seen after reading JSON
  var ARROW_WIDTH = 7;       // 6-8px thickness
  // Center-screen safe preview coords (0..1000 grid) for demo when no chess board is calibrated.
  var DEMO_ARROWS = [
    { from: [300, 300], to: [500, 400], key: 'best' },
    { from: [400, 400], to: [600, 500], key: 'backup' },
    { from: [500, 300], to: [700, 500], key: 'threat' }
  ];
  var lastDrawAt = 0, lastFen = '', lastDemo = null, lastDemoKey = '', lastDrawErrors = [];
  var VALUES = { p: 100, n: 320, b: 330, r: 500, q: 900, k: 20000 };
  var MATE = 100000;
  var FILES = 'abcdefgh';

  // Piece-square tables (white perspective, index 0 = a8, 63 = h1).
  var PST = {
    p: [0,0,0,0,0,0,0,0, 50,50,50,50,50,50,50,50,
        10,10,20,30,30,20,10,10, 5,5,10,25,25,10,5,5,
        0,0,0,20,20,0,0,0, 5,-5,-10,0,0,-10,-5,5,
        5,10,10,-20,-20,10,10,5, 0,0,0,0,0,0,0,0],
    n: [-50,-40,-30,-30,-30,-30,-40,-50, -40,-20,0,0,0,0,-20,-40,
        -30,0,10,15,15,10,0,-30, -30,5,15,20,20,15,5,-30,
        -30,0,15,20,20,15,0,-30, -30,5,10,15,15,10,5,-30,
        -40,-20,0,5,5,0,-20,-40, -50,-40,-30,-30,-30,-30,-40,-50],
    b: [-20,-10,-10,-10,-10,-10,-10,-20, -10,0,0,0,0,0,0,-10,
        -10,0,5,10,10,5,0,-10, -10,5,5,10,10,5,5,-10,
        -10,0,10,10,10,10,0,-10, -10,10,10,10,10,10,10,-10,
        -10,5,0,0,0,0,5,-10, -20,-10,-10,-10,-10,-10,-10,-20],
    r: [0,0,0,0,0,0,0,0, 5,10,10,10,10,10,10,5,
        -5,0,0,0,0,0,0,-5, -5,0,0,0,0,0,0,-5,
        -5,0,0,0,0,0,0,-5, -5,0,0,0,0,0,0,-5,
        -5,0,0,0,0,0,0,-5, 0,0,0,5,5,0,0,0],
    q: [-20,-10,-10,-5,-5,-10,-10,-20, -10,0,0,0,0,0,0,-10,
        -10,0,5,5,5,5,0,-10, -5,0,5,5,5,5,0,-5,
        0,0,5,5,5,5,0,-5, -10,5,5,5,5,5,0,-10,
        -10,0,5,0,0,0,0,-10, -20,-10,-10,-5,-5,-10,-10,-20],
    k: [-30,-40,-40,-50,-50,-40,-40,-30, -30,-40,-40,-50,-50,-40,-40,-30,
        -30,-40,-40,-50,-50,-40,-40,-30, -30,-40,-40,-50,-50,-40,-40,-30,
        -20,-30,-30,-40,-40,-30,-30,-20, -10,-20,-20,-20,-20,-20,-20,-10,
        20,20,0,0,0,0,20,20, 20,30,10,0,0,10,30,20]
  };

  function useConfig() {
    try { return (typeof learning !== 'undefined' && learning.chessCoPilot) || {}; }
    catch (e) { return {}; }
  }
  function colors() {
    var cfg = useConfig(), c = cfg.colors || cfg;
    return { best: c.best || GREEN, backup: c.backup || YELLOW, threat: c.threat || RED };
  }
  function ttlMs(mode) {
    var cfg = useConfig();
    return Number(mode === 'demo' ? cfg.demoArrowTtlMs : cfg.arrowTtlMs) ||
      (mode === 'demo' ? DEMO_TTL_MS : ARROW_TTL_MS);
  }
  function arrowWidth() { return Number(useConfig().arrowWidth) || ARROW_WIDTH; }
  function saveDrawError(errors) {
    var text = errors.length ? JSON.stringify(errors).slice(0, MAX_ERROR_FACT_CHARS) : '';
    try { memory.saveFact('last_chess_draw_error', text); }
    catch (e) {}
  }

  // ---------- Workspace board layout (per app package) ----------
  function workspaceKey(packageName) {
    return 'workspace/' + String(packageName || 'com.chess').trim() + '/chess/board_layout.json';
  }
  function getBoardLayout(packageName) {
    try {
      var raw = memory.getFact(workspaceKey(packageName));
      if (!raw) return null;
      var layout = JSON.parse(raw);
      if (!layout || !layout.board || !(layout.board.size > 0)) return null;
      if (!(layout.board.cell > 0)) layout.board.cell = layout.board.size / 8;
      return layout;
    } catch (e) { return null; }
  }
  function saveBoardLayout(packageName, layout) {
    if (!layout || !layout.board) return false;
    var pkg = String(packageName || layout.package || 'com.chess').trim();
    var copy = {
      package: pkg,
      board: {
        x: Number(layout.board.x) || 0,
        y: Number(layout.board.y) || 0,
        size: Number(layout.board.size) || 700,
        cell: Number(layout.board.cell) || (Number(layout.board.size) || 700) / 8
      },
      orientation: layout.orientation === 'black_bottom' ? 'black_bottom' : 'white_bottom',
      piece_templates: layout.piece_templates || {},
      last_verified: layout.last_verified || new Date().toISOString().slice(0, 10),
      confidence: Number(layout.confidence) || 0
    };
    try {
      memory.saveFact(workspaceKey(pkg), JSON.stringify(copy));
      return true;
    } catch (e) { return false; }
  }
  function activeLayout(packageName) {
    var candidates = [];
    if (packageName) candidates.push(packageName);
    candidates.push('com.chess', 'org.lichess.mobileapp');
    for (var i = 0; i < candidates.length; i++) {
      var found = getBoardLayout(candidates[i]);
      if (found && (found.confidence === undefined || found.confidence >= 0.6)) return found;
    }
    return DEFAULT_LAYOUT;
  }

  // ---------- FEN <-> 8x8 board ----------
  function parseFen(fen) {
    var parts = String(fen || START_FEN).trim().split(/\s+/);
    var rows = parts[0].split('/');
    if (rows.length !== 8) return null;
    var board = new Array(64);
    for (var r = 0; r < 8; r++) {
      var col = 0;
      for (var i = 0; i < rows[r].length; i++) {
        var ch = rows[r].charAt(i);
        if (ch >= '1' && ch <= '8') { col += parseInt(ch, 10); continue; }
        if (/[pnbrqkPNBRQK]/.test(ch) && col < 8) board[r * 8 + col++] = ch;
        else return null;
      }
      if (col !== 8) return null;
    }
    var s = {
      board: board,
      turn: parts[1] === 'b' ? 'b' : 'w',
      castling: parts[2] || '-',
      ep: parts[3] && parts[3] !== '-' ? parts[3] : '',
      halfmove: parseInt(parts[4], 10) || 0,
      fullmove: parseInt(parts[5], 10) || 1,
      wk: board.indexOf('K'),
      bk: board.indexOf('k')
    };
    return s;
  }
  function toFen(s) {
    var rows = [];
    for (var r = 0; r < 8; r++) {
      var row = '', empty = 0;
      for (var c = 0; c < 8; c++) {
        var p = s.board[r * 8 + c];
        if (!p) empty++;
        else { if (empty) { row += empty; empty = 0; } row += p; }
      }
      if (empty) row += empty;
      rows.push(row);
    }
    return rows.join('/') + ' ' + s.turn + ' ' + (s.castling || '-') + ' ' +
      (s.ep || '-') + ' ' + s.halfmove + ' ' + s.fullmove;
  }
  function sqIndex(name) {
    var m = /^([a-h])([1-8])$/.exec(String(name || '').toLowerCase());
    return m ? (8 - parseInt(m[2], 10)) * 8 + (m[1].charCodeAt(0) - 97) : -1;
  }
  function sqName(idx) {
    if (idx < 0 || idx > 63) return '';
    return FILES.charAt(idx % 8) + (8 - Math.floor(idx / 8));
  }
  function moveUci(m) { return sqName(m.from) + sqName(m.to) + (m.promo || ''); }
  function colorOf(piece) { return piece === piece.toUpperCase() ? 'w' : 'b'; }
  function signOf(color) { return color === 'w' ? 1 : -1; }

  // ---------- Move generation (full legal chess) ----------
  var KNIGHT = [[-2,-1],[-2,1],[-1,-2],[-1,2],[1,-2],[1,2],[2,-1],[2,1]];
  var KING = [[-1,-1],[-1,0],[-1,1],[0,-1],[0,1],[1,-1],[1,0],[1,1]];
  var BISHOP = [[-1,-1],[-1,1],[1,-1],[1,1]];
  var ROOK = [[-1,0],[1,0],[0,-1],[0,1]];
  var QUEEN = BISHOP.concat(ROOK);

  function isAttacked(s, idx, by) {
    var r = Math.floor(idx / 8), c = idx % 8;
    var pawn = by === 'w' ? 'P' : 'p';
    var pr = by === 'w' ? r + 1 : r - 1; // origin rank of attacking pawn
    if (pr >= 0 && pr < 8) {
      if (c > 0 && s.board[pr * 8 + c - 1] === pawn) return true;
      if (c < 7 && s.board[pr * 8 + c + 1] === pawn) return true;
    }
    for (var i = 0; i < 8; i++) {
      var nr = r + KNIGHT[i][0], nc = c + KNIGHT[i][1];
      if (nr >= 0 && nr < 8 && nc >= 0 && nc < 8 &&
          s.board[nr * 8 + nc] === (by === 'w' ? 'N' : 'n')) return true;
    }
    for (var k = 0; k < 8; k++) {
      var kr = r + KING[k][0], kc = c + KING[k][1];
      if (kr >= 0 && kr < 8 && kc >= 0 && kc < 8 &&
          s.board[kr * 8 + kc] === (by === 'w' ? 'K' : 'k')) return true;
    }
    var dirs = [
      { d: BISHOP, p: by === 'w' ? 'B' : 'b', q: by === 'w' ? 'Q' : 'q' },
      { d: ROOK,   p: by === 'w' ? 'R' : 'r', q: by === 'w' ? 'Q' : 'q' }
    ];
    for (var g = 0; g < dirs.length; g++) {
      for (var j = 0; j < dirs[g].d.length; j++) {
        var dr = dirs[g].d[j][0], dc = dirs[g].d[j][1];
        var sr = r + dr, sc = c + dc;
        while (sr >= 0 && sr < 8 && sc >= 0 && sc < 8) {
          var pc = s.board[sr * 8 + sc];
          if (pc) {
            if (pc === dirs[g].p || pc === dirs[g].q) return true;
            break;
          }
          sr += dr; sc += dc;
        }
      }
    }
    return false;
  }
  function kingSquare(s, color) {
    var sq = color === 'w' ? s.wk : s.bk;
    if (sq === undefined || sq < 0) {
      sq = s.board.indexOf(color === 'w' ? 'K' : 'k');
      if (color === 'w') s.wk = sq; else s.bk = sq;
    }
    return sq;
  }
  function inCheck(s, color) {
    var k = kingSquare(s, color);
    return k < 0 ? true : isAttacked(s, k, color === 'w' ? 'b' : 'w');
  }
  function makeMove(s, m) {
    var b = s.board.slice();
    var piece = b[m.from];
    var color = colorOf(piece);
    b[m.from] = '';
    b[m.to] = m.promo ? (color === 'w' ? m.promo.toUpperCase() : m.promo) : piece;
    if (m.ep) b[m.ep] = '';
    var castle = s.castling || '-';
    if (piece === 'K' || piece === 'k') castle = castle.replace(color === 'w' ? 'KQ' : 'kq', '');
    if (piece === 'R' && m.from === 63) castle = castle.replace('K', '');
    if (piece === 'R' && m.from === 56) castle = castle.replace('Q', '');
    if (piece === 'r' && m.from === 7) castle = castle.replace('k', '');
    if (piece === 'r' && m.from === 0) castle = castle.replace('q', '');
    if (m.castle === 'K') { b[63] = ''; b[61] = 'R'; }
    if (m.castle === 'Q') { b[56] = ''; b[59] = 'R'; }
    if (m.castle === 'k') { b[7] = ''; b[5] = 'r'; }
    if (m.castle === 'q') { b[0] = ''; b[3] = 'r'; }
    var wk = s.wk, bk = s.bk;
    if (piece === 'K') wk = m.to;
    if (piece === 'k') bk = m.to;
    if (m.captured === 'K') wk = -1;
    if (m.captured === 'k') bk = -1;
    return {
      board: b,
      turn: color === 'w' ? 'b' : 'w',
      castling: castle || '-',
      ep: m.double ? sqName((m.from + m.to) / 2) : '',
      halfmove: (piece.toLowerCase() === 'p' || m.captured) ? 0 : s.halfmove + 1,
      fullmove: s.fullmove + (color === 'b' ? 1 : 0),
      wk: wk, bk: bk
    };
  }
  function genPseudo(s, onlyCaptures) {
    var moves = [], color = s.turn, enemy = color === 'w' ? 'b' : 'w';
    var dirP = color === 'w' ? -8 : 8;
    var startRank = color === 'w' ? 6 : 1;
    var promoRank = color === 'w' ? 0 : 7;
    for (var i = 0; i < 64; i++) {
      var p = s.board[i];
      if (!p || colorOf(p) !== color) continue;
      var r = Math.floor(i / 8), c = i % 8, low = p.toLowerCase();
      if (low === 'p') {
        var one = i + dirP;
        if (one >= 0 && one < 64 && !s.board[one]) {
          if (!onlyCaptures) {
            if (Math.floor(one / 8) === promoRank) {
              var ps = ['q', 'r', 'b', 'n'];
              for (var a = 0; a < 4; a++) moves.push({ from: i, to: one, piece: p, promo: ps[a] });
            } else moves.push({ from: i, to: one, piece: p });
          }
          var two = i + dirP * 2;
          if (r === startRank && !s.board[two] && !onlyCaptures)
            moves.push({ from: i, to: two, piece: p, double: true });
        }
        for (var dc = -1; dc <= 1; dc += 2) {
          var tc = c + dc, tr = r + (color === 'w' ? -1 : 1);
          if (tc < 0 || tc > 7 || tr < 0 || tr > 7) continue;
          var to = tr * 8 + tc, target = s.board[to];
          if (target && colorOf(target) === enemy) {
            if (Math.floor(to / 8) === promoRank) {
              var qps = ['q', 'r', 'b', 'n'];
              for (var q = 0; q < 4; q++)
                moves.push({ from: i, to: to, piece: p, captured: target, promo: qps[q] });
            } else moves.push({ from: i, to: to, piece: p, captured: target });
          } else if (!target && s.ep === sqName(to)) {
            moves.push({ from: i, to: to, piece: p, captured: color === 'w' ? 'p' : 'P', ep: to + dirP * -1 });
          }
        }
      } else if (low === 'n' || low === 'k') {
        var jumps = low === 'n' ? KNIGHT : KING;
        for (var j = 0; j < jumps.length; j++) {
          var nr = r + jumps[j][0], nc = c + jumps[j][1];
          if (nr < 0 || nr > 7 || nc < 0 || nc > 7) continue;
          var dest = nr * 8 + nc, cap = s.board[dest];
          if (cap && colorOf(cap) === color) continue;
          if (!cap && onlyCaptures && low === 'k' && !isCastleMove(s, color, i, dest)) continue;
          moves.push({ from: i, to: dest, piece: p, captured: cap || '' });
        }
      } else {
        var rays = low === 'b' ? BISHOP : (low === 'r' ? ROOK : QUEEN);
        for (var g = 0; g < rays.length; g++) {
          var sr = r + rays[g][0], sc = c + rays[g][1];
          while (sr >= 0 && sr < 8 && sc >= 0 && sc < 8) {
            var d2 = sr * 8 + sc, hit = s.board[d2];
            if (hit) {
              if (colorOf(hit) === enemy) moves.push({ from: i, to: d2, piece: p, captured: hit });
              break;
            }
            if (!onlyCaptures) moves.push({ from: i, to: d2, piece: p });
            sr += rays[g][0]; sc += rays[g][1];
          }
        }
      }
    }
    if (!onlyCaptures && s.castling && s.castling !== '-') {
      var cr = s.castling;
      if (!inCheck(s, color)) {
        if (color === 'w' && s.board[60] === 'K' && s.board[63] === 'R' &&
            cr.indexOf('K') >= 0 && !s.board[61] && !s.board[62] &&
            !isAttacked(s, 61, 'b') && !isAttacked(s, 62, 'b'))
          moves.push({ from: 60, to: 62, piece: 'K', castle: 'K' });
        if (color === 'w' && s.board[60] === 'K' && s.board[56] === 'R' &&
            cr.indexOf('Q') >= 0 && !s.board[59] && !s.board[58] && !s.board[57] &&
            !isAttacked(s, 59, 'b') && !isAttacked(s, 58, 'b'))
          moves.push({ from: 60, to: 58, piece: 'K', castle: 'Q' });
        if (color === 'b' && s.board[4] === 'k' && s.board[7] === 'r' &&
            cr.indexOf('k') >= 0 && !s.board[5] && !s.board[6] &&
            !isAttacked(s, 5, 'w') && !isAttacked(s, 6, 'w'))
          moves.push({ from: 4, to: 6, piece: 'k', castle: 'k' });
        if (color === 'b' && s.board[4] === 'k' && s.board[0] === 'r' &&
            cr.indexOf('q') >= 0 && !s.board[3] && !s.board[2] && !s.board[1] &&
            !isAttacked(s, 3, 'w') && !isAttacked(s, 2, 'w'))
          moves.push({ from: 4, to: 2, piece: 'k', castle: 'q' });
      }
    }
    return moves;
  }
  function isCastleMove(s, color, from, to) {
    return (color === 'w' && from === 60 && (to === 62 || to === 58)) ||
           (color === 'b' && from === 4 && (to === 6 || to === 2));
  }
  function genLegal(s, onlyCaptures, withChecks) {
    var pseudo = genPseudo(s, onlyCaptures), out = [];
    for (var i = 0; i < pseudo.length; i++) {
      var m = pseudo[i], ns = makeMove(s, m);
      if (!inCheck(ns, s.turn)) {
        m.next = ns;
        m.check = withChecks ? inCheck(ns, ns.turn) : false;
        out.push(m);
      }
    }
    return out;
  }

  // ---------- Evaluation (material + piece-square tables) ----------
  function evaluate(s) {
    var score = 0, bishops = { w: 0, b: 0 };
    for (var i = 0; i < 64; i++) {
      var p = s.board[i];
      if (!p) continue;
      var low = p.toLowerCase(), side = colorOf(p);
      var idx = side === 'w' ? i : (7 - Math.floor(i / 8)) * 8 + (i % 8);
      score += signOf(side) * (VALUES[low] + (PST[low] ? PST[low][idx] : 0));
      if (low === 'b') bishops[side]++;
    }
    if (bishops.w >= 2) score += 30;
    if (bishops.b >= 2) score -= 30;
    return score;
  }
  /** Captures first (MVV-LVA), then killer moves, then checks/promotions. */
  function setOrder(m, killer) {
    var cap = m.captured ? VALUES[m.captured.toLowerCase()] : 0;
    var own = VALUES[m.piece.toLowerCase()];
    var score = cap * 10 - own;
    if (killer && killer[m.from] === m.to) score += 600;
    if (m.promo) score += 800;
    if (m.check) score += 400;
    if (m.castle) score += 40;
    m.order = score;
  }
  function sortByOrder(moves) {
    moves.sort(function (a, b) { return b.order - a.order; });
  }

  // ---------- Alpha-beta + iterative deepening ----------
  function search(s, depth, alpha, beta, ply, ctx) {
    ctx.nodes++;
    if ((ctx.nodes & 511) === 0 && Date.now() > ctx.deadline) { ctx.aborted = true; return 0; }
    if (ctx.nodes >= ctx.nodeCap) { ctx.aborted = true; return 0; }
    if (s.halfmove >= 100) return 0;
    if (depth <= 0) return signOf(s.turn) * evaluate(s);
    var moves = genLegal(s, false);
    if (!moves.length) return inCheck(s, s.turn) ? -MATE + ply : 0;
    var killer = ctx.killers[ply];
    for (var k = 0; k < moves.length; k++) setOrder(moves[k], killer);
    sortByOrder(moves);
    var best = -MATE * 2;
    for (var i = 0; i < moves.length; i++) {
      var val = -search(moves[i].next, depth - 1, -beta, -alpha, ply + 1, ctx);
      if (ctx.aborted) return 0;
      if (val > best) best = val;
      if (val > alpha) alpha = val;
      if (alpha >= beta) {
        if (!moves[i].captured && !moves[i].promo) ctx.killers[ply] = { from: moves[i].from, to: moves[i].to };
        break;
      }
    }
    return best;
  }
  function quiesce(s, alpha, beta, qdepth, ctx) {
    ctx.nodes++;
    if ((ctx.nodes & 255) === 0 && Date.now() > ctx.deadline ||
        ctx.nodes >= ctx.nodeCap) { ctx.aborted = true; return 0; }
    var stand = signOf(s.turn) * evaluate(s);
    if (qdepth <= 0) return stand;
    if (stand >= beta) return beta;
    if (stand > alpha) alpha = stand;
    var caps = genLegal(s, true);
    caps.sort(function (a, b) { return (VALUES[b.captured.toLowerCase()] || 0) - (VALUES[a.captured.toLowerCase()] || 0); });
    for (var i = 0; i < caps.length; i++) {
      var val = -quiesce(caps[i].next, -beta, -alpha, qdepth - 1, ctx);
      if (ctx.aborted) return 0;
      if (val >= beta) return beta;
      if (val > alpha) alpha = val;
    }
    return alpha;
  }
  function prng(seedText) {
    var h = 2166136261;
    for (var i = 0; i < seedText.length; i++) { h ^= seedText.charCodeAt(i); h = (h * 16777619) >>> 0; }
    return function () { h = (h * 1664525 + 1013904223) >>> 0; return h / 4294967296; };
  }
  function iterativeDeepen(state, cfg, rng) {
    var root = genLegal(state, false, true);
    if (!root.length) return { scores: [], depth: 0, nodes: 0 };
    var sign = signOf(state.turn);
    var ctx = { nodes: 0, deadline: Date.now() + cfg.budgetMs, nodeCap: cfg.nodeCap,
                aborted: false, killers: {} };
    var scored = [], reached = 0;
    for (var d = 1; d <= cfg.depth; d++) {
      var next = [], alpha = -MATE * 2, beta = MATE * 2;
      for (var r = 0; r < root.length; r++) setOrder(root[r], ctx.killers[0]);
      sortByOrder(root);
      for (var i = 0; i < root.length; i++) {
        var val = -search(root[i].next, d - 1, -beta, -alpha, 1, ctx);
        if (ctx.aborted) break;
        if (cfg.noise) val += Math.round((rng() - 0.5) * cfg.noise * 2 * Math.max(100, Math.abs(val)));
        next.push({ move: root[i], uci: moveUci(root[i]), score: val });
        if (val > alpha) alpha = val;
      }
      if (ctx.aborted) break;
      next.sort(function (a, b) { return b.score - a.score; });
      scored = next;
      reached = d;
      if (Math.abs(scored[0].score) > MATE - 100) break;
    }
    return { scores: scored, depth: reached, nodes: ctx.nodes, sign: sign };
  }

  /** Pure offline solver: FEN -> {best, backup, threat, eval, ms, offline:true}. */
  function solveFromFen(fen, difficulty, packageName) {
    var t0 = Date.now();
    var cfgName = String(difficulty || useConfig().difficulty || 'pro').toLowerCase();
    var cfg = DIFFICULTY[cfgName] || DIFFICULTY.pro;
    var state = parseFen(fen);
    if (!state) return { error: 'Invalid FEN', offline: true, ms: Date.now() - t0 };
    var rng = prng(toFen(state) + cfgName);
    var main = iterativeDeepen(state, cfg, rng);
    if (!main.scores.length) return { error: 'No legal moves', offline: true, ms: Date.now() - t0 };
    var best = main.scores[0], backup = main.scores.length > 1 ? main.scores[1] : best;
    var after = best.move.next;
    var threatCfg = {
      depth: Math.max(2, Math.min(4, main.depth - 1)),
      budgetMs: Math.max(40, Math.round(cfg.budgetMs / 3)),
      nodeCap: Math.max(1000, Math.round(cfg.nodeCap / 3)),
      noise: 0
    };
    var reply = iterativeDeepen(after, threatCfg, rng);
    var threat = reply.scores.length ? reply.scores[0].uci : '';
    return {
      offline: true,
      best: best.uci,
      backup: backup.uci,
      threat: threat,
      eval: +(best.score * main.sign / 100).toFixed(2),
      ms: Date.now() - t0,
      depth: main.depth,
      nodes: main.nodes,
      difficulty: cfgName,
      fen: toFen(state),
      layout: activeLayout(packageName).package
    };
  }

  // ---------- Drawing arrows at correct squares ----------
  /** Normalized 0..1000 square center from the live per-app board layout. */
  function squareCenter(sq, layout) {
    var m = /^([a-h])([1-8])$/i.exec(String(sq || '').trim());
    if (!m) return null;
    var l = layout || DEFAULT_LAYOUT;
    var file = m[1].toLowerCase().charCodeAt(0) - 97;
    var rank = parseInt(m[2], 10) - 1; // 0 = rank 1
    if (l.orientation === 'black_bottom') { file = 7 - file; rank = 7 - rank; }
    var cell = l.board.cell || l.board.size / 8;
    return {
      x: Math.round(l.board.x + file * cell + cell / 2),
      y: Math.round(l.board.y + (7 - rank) * cell + cell / 2)
    };
  }
  function errText(e) { return e && e.message ? e.message : 'error'; }
  function drawMove(from, to, color, layout, width) {
    var a = squareCenter(from, layout), b = squareCenter(to, layout);
    if (!a || !b) return false;
    var ok = JoyCursors.vectorArrow(a.x, a.y, b.x, b.y, color, width || 7, 0);
    try { overlay.animateRipple(b.x, b.y, color); overlay.finger(1, a.x, a.y); } catch (e) {}
    return ok === true;
  }
  /**
   * v1.3.3.2: allowOverlay MUST be true only when HotEngine.evaluate runs on a
   * background thread (e.g. native js_call). ToolsView.quickTest() and
   * SkydiveForeground.localCommand() evaluate on Android's main thread, where
   * AgentBridge.dispatch() posts to main and blocks 4000ms PER overlay.* call
   * (16 calls = 64s ANR + MiniBot null -> LLM fallthrough). Skipping overlay.*
   * keeps demo() ~300ms and honest; drawn never over-reports.
   */
  function renderArrows(specs, allowOverlay) {
    var errors = [], count = 0, failed = 0, w = arrowWidth();
    if (allowOverlay !== true) {
      for (var k = 0; k < specs.length; k++) errors.push(specs[k].key + ':ui_thread_skipped');
      lastDrawErrors = errors;
      saveDrawError(errors);
      return { drawn: 0, draw_errors: specs.length, errors: errors, skipped: true };
    }
    try {
      if (overlay.clear() !== true) errors.push('overlay.clear_failed');
    } catch (e) { errors.push('overlay.clear:' + errText(e)); }
    for (var i = 0; i < specs.length; i++) {
      var s = specs[i];
      try {
        if (JoyCursors.vectorArrow(s.ax, s.ay, s.bx, s.by, s.color, w, 0) === true) {
          try { overlay.animateRipple(s.bx, s.by, s.color); overlay.finger(1, s.ax, s.ay); } catch (e2) {}
          count++;
        } else { failed++; errors.push(s.key + ':drawLine_false'); }
      } catch (e) { failed++; errors.push(s.key + ':' + errText(e)); }
    }
    lastDrawAt = Date.now();
    lastDrawErrors = errors;
    saveDrawError(errors);
    return { drawn: count, draw_errors: failed, errors: errors, skipped: false };
  }
  function plannedMoveArrows(moves, layout) {
    moves = moves || {};
    var c = colors(), l = layout || activeLayout(), specs = [];
    function add(move, color, key) {
      if (move.length < 4) return;
      var a = squareCenter(move.slice(0, 2), l), b = squareCenter(move.slice(2, 4), l);
      if (a && b) specs.push({ ax: a.x, ay: a.y, bx: b.x, by: b.y, color: color, key: key });
    }
    add(moves.best || '', c.best, 'best');
    add(moves.backup || '', c.backup, 'backup');
    add(moves.threat || '', c.threat, 'threat');
    return specs;
  }
  function plannedDemoArrows(packageName) {
    if (activeLayout(packageName).package === 'default') return demoArrowSpecs();
    return plannedMoveArrows(lastDemo, activeLayout(packageName));
  }
  function draw(moves, layout, allowOverlay) {
    moves = moves || {};
    var r = renderArrows(plannedMoveArrows(moves, layout), allowOverlay === false ? false : true);
    var out = { drawn: r.drawn, draw_errors: r.draw_errors, best: moves.best || '',
                backup: moves.backup || '', threat: moves.threat || '' };
    if (r.skipped) out.skipped = true;
    if (moves.eval !== undefined) out.eval = moves.eval;
    if (moves.ms !== undefined) out.ms = moves.ms;
    if (moves.depth !== undefined) out.depth = moves.depth;
    try { memory.saveFact('chess_last_result', JSON.stringify(out)); } catch (e) {}
    return out;
  }
  function demoArrowSpecs() {
    var c = colors(), specs = [];
    for (var i = 0; i < DEMO_ARROWS.length; i++) {
      var d = DEMO_ARROWS[i];
      specs.push({ ax: d.from[0], ay: d.from[1], bx: d.to[0], by: d.to[1],
                   color: c[d.key], key: d.key });
    }
    return specs;
  }
  /** Center-screen demo arrows (10s visible); pass true only from a background thread. */
  function drawDemoArrows(allowOverlay) {
    return renderArrows(demoArrowSpecs(), allowOverlay === false ? false : true);
  }
  /** Safe 9s visual proof on main thread: NativeDiagnostics.onMain executes inline there. */
  function drawTestProof() {
    try {
      var msg = overlay.drawTest();
      return typeof msg === 'string' && msg.indexOf('Canvas test drawn') === 0;
    } catch (e) { return false; }
  }
  function clearArrows() {
    try { overlay.clear(); } catch (e) {}
    lastDrawAt = 0; lastFen = ''; lastDemo = null; lastDemoKey = ''; lastDrawErrors = [];
    saveDrawError([]);
    return true;
  }

  // ---------- Board reading pipeline (pure JS; native pixel bridge seam) ----------
  /** Compare an 8x8/16x16 downsampled square sample to saved piece templates. */
  function matchTemplate(sample, templates) {
    var bestPiece = '', bestDist = Infinity, count = 0;
    for (var piece in templates) {
      if (!Object.prototype.hasOwnProperty.call(templates, piece)) continue;
      var tpl = templates[piece];
      var a = sample && sample.rgb ? sample.rgb : sample;
      if (!a || !tpl || a.length !== tpl.length) continue;
      var d = 0;
      for (var i = 0; i < a.length; i++) d += Math.abs(a[i] - tpl[i]);
      count++;
      if (d < bestDist) { bestDist = d; bestPiece = piece; }
    }
    return { piece: bestPiece, distance: bestDist, compared: count };
  }
  /**
   * readBoard(packageName, sampleSquare) — offline board reading.
   * sampleSquare(x, y, size) must be supplied by a native pixel bridge (v1.3.4);
   * without it, returns a clean error code rather than guessing.
   */
  function readBoard(packageName, sampleSquare) {
    var layout = getBoardLayout(packageName);
    if (!layout) return { ok: false, code: 'NO_LAYOUT', package: packageName || 'com.chess' };
    if (typeof sampleSquare !== 'function')
      return { ok: false, code: 'NO_PIXEL_BRIDGE', package: layout.package, layout: layout };
    var templates = layout.piece_templates || {};
    var cells = [], lowConf = 0, cell = layout.board.cell;
    for (var row = 0; row < 8; row++) {
      for (var col = 0; col < 8; col++) {
        var fx = col, fr = row;
        if (layout.orientation === 'black_bottom') { fx = 7 - col; fr = 7 - row; }
        var cx = layout.board.x + fx * cell + cell / 2;
        var cy = layout.board.y + fr * cell + cell / 2;
        var match = matchTemplate(sampleSquare(cx, cy, cell), templates);
        cells.push(match.piece || '');
        if (!match.piece || !match.compared || match.distance > (layout.template_max_distance || 9000)) lowConf++;
      }
    }
    if (lowConf > 8) return { ok: false, code: 'LOW_CONFIDENCE', lowConfidenceSquares: lowConf, package: layout.package };
    var fenRows = [];
    for (var r = 0; r < 8; r++) {
      var line = '', empty = 0;
      for (var c = 0; c < 8; c++) {
        var p = cells[r * 8 + c];
        if (!p) empty++;
        else { if (empty) { line += empty; empty = 0; } line += p; }
      }
      if (empty) line += empty;
      fenRows.push(line);
    }
    return {
      ok: true,
      fen: fenRows.join('/') + ' w - - 0 1',
      confidence: +((64 - lowConf) / 64).toFixed(2),
      package: layout.package
    };
  }
  /** Live refresh: readBoard -> solveFromFen -> redraw only when FEN changes; expire arrows after 4s. */
  function refresh(difficulty, packageName, sampleSquare) {
    var read = readBoard(packageName, sampleSquare);
    if (!read.ok) return read;
    var last = '';
    try { last = memory.getFact('chess_last_fen'); } catch (e) {}
    if (last === read.fen) {
      if (lastDrawAt && Date.now() - lastDrawAt >= ttlMs('live')) {
        clearArrows();
        return { ok: true, expired: true, fen: read.fen };
      }
      return { ok: true, unchanged: true, fen: read.fen };
    }
    var solved = solveFromFen(read.fen, difficulty, packageName);
    solved.drawn = draw(solved, activeLayout(packageName)).drawn;
    lastFen = read.fen;
    try { memory.saveFact('chess_last_fen', read.fen); } catch (e) {}
    return solved;
  }

  /**
   * ChessCoPilot.demo() — 100% offline; compact <160 char JSON for Tools Quick Test & MiniBot.
   * v1.3.3.2: ZERO blocking overlay.clear/drawLine/animateRipple/finger calls here — both
   * Quick Test and MiniBot evaluate on Android's main thread, so native dispatch would
   * deadlock 4s per call. One safe overlay.drawTest() gives visible 9s proof instead;
   * planned arrows are saved for ChessCoPilot.drawDemoArrows() on a background thread.
   * Honesty preserved: drawn, draw_errors, hint, last_chess_draw_error.
   */
  function demo(difficulty, packageName, opts) {
    opts = opts || {};
    var layout = activeLayout(packageName);
    var level = difficulty || useConfig().difficulty || 'pro';
    var key = level + '|' + layout.package;
    var solved = (lastDemo && lastDemoKey === key) ? lastDemo :
      solveFromFen(START_FEN, level, layout.package);
    var uncalibrated = layout.package === 'default';
    var specs = uncalibrated ? demoArrowSpecs() : plannedMoveArrows(solved, layout);
    var skipped = renderArrows(specs, false);
    var proof = drawTestProof();
    lastFen = START_FEN;
    lastDemo = solved;
    lastDemoKey = key;
    var result = {
      drawn: skipped.drawn,
      draw_errors: skipped.draw_errors,
      hint: 'ui_thread_blocked',
      best: solved.best,
      backup: solved.backup,
      threat: solved.threat,
      eval: solved.eval,
      offline: true,
      ms: solved.ms
    };
    if (proof) result.proof = 'draw_test';
    lastDrawErrors = skipped.errors.concat([
      'main_thread_overlay_deadlock_avoided',
      'call ChessCoPilot.drawDemoArrows() from background js_call',
      'native async overlay bridge queued for v0.3.3'
    ]);
    saveDrawError(lastDrawErrors);
    var details = {
      offline: true, drawn: skipped.drawn, draw_errors: skipped.draw_errors,
      skipped: true, errors: lastDrawErrors, proof: proof ? 'draw_test' : 'none',
      planned_arrows: specs, best: solved.best, backup: solved.backup,
      threat: solved.threat, eval: solved.eval, ms: solved.ms,
      depth: solved.depth, nodes: solved.nodes, difficulty: solved.difficulty,
      fen: solved.fen,
      source: uncalibrated ? 'center_screen_preview_planned' : 'workspace_layout',
      layout: layout.package
    };
    try { memory.saveFact('chess_last_result', JSON.stringify(details)); } catch (e) {}
    // v1.4.0: Preview PASS promotes draft -> verified via FIXER (zero touches).
    // JoyScriptRunner sets skipTrustRecord:true so run() records exactly once.
    if (opts.skipTrustRecord !== true) {
      try {
        if (typeof JoyScriptRunner !== 'undefined') JoyScriptRunner.onDirectPreview('chess_prediction', METADATA);
      } catch (e) {}
    }
    return result;
  }

  return {
    VERSION: VERSION,
    METADATA: METADATA,
    START_FEN: START_FEN,
    DIFFICULTY: DIFFICULTY,
    ARROW_TTL_MS: ARROW_TTL_MS,
    DEMO_TTL_MS: DEMO_TTL_MS,
    DEMO_ARROWS: DEMO_ARROWS,
    COLORS: colors(),
    DEFAULT_LAYOUT: DEFAULT_LAYOUT,
    lastDrawErrors: function () { return lastDrawErrors.slice(); },
    parseFen: parseFen, toFen: toFen, sqIndex: sqIndex, sqName: sqName,
    makeMove: makeMove, genLegal: genLegal, evaluate: evaluate, solveFromFen: solveFromFen,
    getBoardLayout: getBoardLayout, saveBoardLayout: saveBoardLayout,
    workspaceKey: workspaceKey, activeLayout: activeLayout,
    squareCenter: squareCenter, square_to_pixel: squareCenter, matchTemplate: matchTemplate,
    readBoard: readBoard, refresh: refresh, draw: draw, drawMove: drawMove,
    drawDemoArrows: drawDemoArrows, plannedDemoArrows: plannedDemoArrows,
    drawTestProof: drawTestProof, clearArrows: clearArrows, analyze: solveFromFen, demo: demo
  };
})();

// CommonJS metadata export when a module host exists (QuickJS runs as plain scripts).
if (typeof module !== 'undefined' && module.exports) {
  module.exports = ChessCoPilot.METADATA;
}
