// ChessSetup — SYSTEM 1 ONE-TIME BOARD CALIBRATION ONLY.
// Never called during normal play; ChessCoPilot (System 2) stays 100% offline.
// Uses llm.callVision once to capture the per-app board rect, orientation and
// piece templates, then saves them to workspace/{package}/chess/board_layout.json
// via memory.saveFact so all future reads/moves are pixel-based and offline.

var ChessSetup = (function () {
  var DEFAULT_PACKAGE = 'com.chess';

  function layoutKey(packageName) {
    return 'workspace/' + String(packageName || DEFAULT_PACKAGE).trim() + '/chess/board_layout.json';
  }
  function getLayout(packageName) {
    try {
      var raw = memory.getFact(layoutKey(packageName));
      return raw ? JSON.parse(raw) : null;
    } catch (e) { return null; }
  }
  function saveLayout(packageName, layout) {
    if (!layout || !layout.board || !(Number(layout.board.size) > 0)) return false;
    var pkg = String(packageName || layout.package || DEFAULT_PACKAGE).trim();
    var normalized = {
      package: pkg,
      board: {
        x: Number(layout.board.x) || 0,
        y: Number(layout.board.y) || 0,
        size: Number(layout.board.size) || 700,
        cell: Number(layout.board.cell) || (Number(layout.board.size) / 8)
      },
      orientation: layout.orientation === 'black_bottom' ? 'black_bottom' : 'white_bottom',
      piece_templates: layout.piece_templates || {},
      last_verified: layout.last_verified || new Date().toISOString().slice(0, 10),
      confidence: Number(layout.confidence) || 0
    };
    try {
      memory.saveFact(layoutKey(pkg), JSON.stringify(normalized));
      memory.saveFact('workspace_chess_layouts', layoutKey(pkg));
      return true;
    } catch (e) { return false; }
  }
  /** Extract the first JSON object from a vision reply. */
  function extractJson(raw) {
    var s = String(raw || '');
    var start = s.indexOf('{'), end = s.lastIndexOf('}');
    if (start < 0 || end <= start) return null;
    try { return JSON.parse(s.slice(start, end + 1)); } catch (e) { return null; }
  }

  /**
   * One-time System 1 setup. Explicit user trigger only.
   * Open the chess app at the standard starting position, then call:
   *   await ChessSetup.setupBoard('com.chess')
   * Saves layout + 16x16 grayscale piece templates into per-app workspace.
   */
  async function setupBoard(packageName) {
    var pkg = String(packageName || DEFAULT_PACKAGE).trim();
    var prompt = 'Look at the chess board in this screenshot (standard starting position). ' +
      'Return ONLY one JSON object with keys: ' +
      'board: {x, y, size, cell} in the 0..1000 normalized grid (top-left x/y and full board size), ' +
      'orientation: "white_bottom" or "black_bottom", ' +
      'piece_templates: object mapping piece codes (wP,wN,wB,wR,wQ,wK,bP,bN,bB,bR,bQ,bK) ' +
      'to compact 16x16 grayscale arrays sampled around that piece center (0..255), ' +
      'confidence: number 0..1. No explanation, no markdown.';
    var raw = await llm.callVision(prompt);
    var parsed = extractJson(raw);
    if (!parsed || !parsed.board) {
      return { ok: false, package: pkg, error: 'Vision did not return a board layout JSON' };
    }
    parsed.package = pkg;
    parsed.last_verified = new Date().toISOString().slice(0, 10);
    var saved = saveLayout(pkg, parsed);
    return {
      ok: saved,
      package: pkg,
      layout: parsed,
      workspaceKey: layoutKey(pkg)
    };
  }

  return {
    VERSION: '1.3.3.2',
    DEFAULT_PACKAGE: DEFAULT_PACKAGE,
    layoutKey: layoutKey,
    getLayout: getLayout,
    saveLayout: saveLayout,
    extractJson: extractJson,
    setupBoard: setupBoard
  };
})();
