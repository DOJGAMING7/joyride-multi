// Joyride Self-Learning App & Game Playbook Engine (Phase 1, zero-rebuild hot module).
// State lives in native SharedPreferences/JSON through memory.getPlaybook/savePlaybook.
// Native AgentLoop.system() calls settings.contextFor(pkg) before EVERY model step,
// so rules, anchors, lessons and macro names stored here become the agent's priority
// prompt automatically -- no APK rebuild required.

var JoyPlaybook = (function () {
  var VERSION = '1.1.0';
  var MAX_RULES = 30;
  var MAX_ANCHORS = 40;
  var MAX_LESSONS = 40;
  var MAX_ANCHOR_MAP = 60;

  // Out-of-the-box starter reflexes, loaded on Restart Engine and merged without
  // overwriting anything the agent has already learned.
  var STARTERS = {
    'org.mozilla.firefox': {
      label: 'Firefox',
      starterVersion: VERSION,
      rules: [
        'INSTANT SEARCH REFLEX (1 second, skip discovery frames): Cursor F1 taps the Firefox address/search bar at normalized (500,105); Cursor F2 pastes the query into the focused bar and presses Enter (native type with clear:true, submit:true). Never browse menus or tap suggestions first.',
        'Firefox address bar anchor is (500,105) on a 0..1000 grid. If a sync/Continue popup covers it, dismiss once with back, then run the search reflex immediately.',
        'When a query is already in the clipboard, use multi_touch with F1 at (500,105) and F2 at (500,105), then type/paste + Enter -- one verification frame only.'
      ],
      anchors: [
        'search_bar@x=500,y=105 (tap) [F1]',
        'search_input@x=500,y=150 (type+enter) [F2]',
        'tab_counter@x=760,y=105 (tap)',
        'menu_more@x=920,y=105 (tap)'
      ],
      anchorMap: [
        { elementRole: 'search_bar', normalizedX: 500, normalizedY: 105, actionType: 'tap', cursor: 'F1' },
        { elementRole: 'search_input', normalizedX: 500, normalizedY: 150, actionType: 'type_submit', cursor: 'F2' },
        { elementRole: 'tab_counter', normalizedX: 760, normalizedY: 105, actionType: 'tap' },
        { elementRole: 'menu_more', normalizedX: 920, normalizedY: 105, actionType: 'tap' }
      ],
      macros: [
        { name: 'Firefox 1s search: F1 tap (500,105) -> F2 paste query -> Enter',
          steps: [
            { action: 'multi_touch', strokes: [
              { id: 1, x: 500, y: 105, phase: 'down', hold: false, duration: 60 },
              { id: 2, x: 500, y: 105, phase: 'down', hold: false, duration: 60 }
            ] },
            { action: 'type', text: '$QUERY', clear: true, submit: true }
          ] }
      ],
      reflexes: [
        { name: 'firefox_search_1s',
          description: '1-second search: Cursor 1 tap address bar + Cursor 2 paste + Enter',
          cursors: [
            { id: 1, x: 500, y: 105, duration: 60 },
            { id: 2, x: 500, y: 105, duration: 60 }
          ],
          nativeSteps: [
            { action: 'tap', x: 500, y: 105 },
            { action: 'type', text: '$QUERY', clear: true, submit: true }
          ] }
      ]
    },
    'com.miniclip.eightballpool': {
      label: '8 Ball Pool',
      starterVersion: VERSION,
      rules: [
        '8 BALL POOL CONTROL ZONES (0..1000 grid): cue stick and pullback power live in the lower band y=700..940; aim direction is set by dragging along the cue/aim guide from the cue ball toward a pocket; pullback distance controls shot power. Aim with geometry before releasing.',
        'Pocket anchors: top-left (180,180), top-right (820,180), bottom-left (180,820), bottom-right (820,820), middle-left (120,500), middle-right (880,500). Aim the cue ball through the object ball into the nearest pocket using a straight line.',
        'Use parallel text-only reasoning to check cut angle and pocket line before taking a hard shot; tap the spin widget at (880,860) only when draw/follow is needed.'
      ],
      anchors: [
        'cue_aim_zone@x=500,y=760 (swipe)',
        'power_pullback@x=500,y=890 (swipe down)',
        'pocket_top_left@x=180,y=180',
        'pocket_top_right@x=820,y=180',
        'pocket_bottom_left@x=180,y=820',
        'pocket_bottom_right@x=820,y=820',
        'spin_control@x=880,y=860 (tap)',
        'chat_dismiss@x=900,y=130 (tap)'
      ],
      anchorMap: [
        { elementRole: 'cue_aim_zone', normalizedX: 500, normalizedY: 760, actionType: 'swipe' },
        { elementRole: 'power_pullback', normalizedX: 500, normalizedY: 890, actionType: 'swipe' },
        { elementRole: 'pocket_top_left', normalizedX: 180, normalizedY: 180, actionType: 'aim' },
        { elementRole: 'pocket_top_right', normalizedX: 820, normalizedY: 180, actionType: 'aim' },
        { elementRole: 'pocket_bottom_left', normalizedX: 180, normalizedY: 820, actionType: 'aim' },
        { elementRole: 'pocket_bottom_right', normalizedX: 820, normalizedY: 820, actionType: 'aim' }
      ],
      controlZones: {
        cueAim: { x1: 200, y1: 700, x2: 800, y2: 900 },
        powerPullback: { x1: 300, y1: 820, x2: 700, y2: 960 },
        pockets: [[180, 180], [820, 180], [180, 820], [820, 820], [120, 500], [880, 500]]
      },
      reflexes: [
        { name: 'pool_aim_and_shoot',
          description: 'Aim with F1 along ghost-ball line, power-pull with F2, release both',
          cursors: [
            { id: 1, x: 500, y: 760, to_x: 500, to_y: 400, duration: 180, hold: true },
            { id: 2, x: 500, y: 890, to_x: 500, to_y: 970, duration: 160, hold: false }
          ] }
      ]
    },
    'com.chess': {
      label: 'Chess.com',
      starterVersion: VERSION,
      rules: [
        'CHESS CONTROL ZONES (0..1000 grid): board occupies roughly x=150..850, y=150..850. Each square is ~87.5 units wide/tall; file a=150..237, h=762..850; rank 8=y150..237, rank 1=y762..850. Tap your piece, then tap the destination square.',
        'Before moving, use parallel text-only reasoning to verify the move is legal and check captures, checks and hung pieces. Pieces move from the bottom for White and from the top for Black.',
        'Do not tap resign or the clock; use the move list at (930,500) only to review notation.'
      ],
      anchors: [
        'board_center@x=500,y=500',
        'white_pieces@x=500,y=760 (tap)',
        'black_pieces@x=500,y=240 (tap)',
        'move_list@x=930,y=500 (scroll)',
        'clock_white@x=820,y=910',
        'clock_black@x=820,y=90'
      ],
      anchorMap: [
        { elementRole: 'board_center', normalizedX: 500, normalizedY: 500, actionType: 'tap' },
        { elementRole: 'white_pieces', normalizedX: 500, normalizedY: 760, actionType: 'tap' },
        { elementRole: 'black_pieces', normalizedX: 500, normalizedY: 240, actionType: 'tap' }
      ],
      controlZones: {
        board: { x1: 150, y1: 150, x2: 850, y2: 850, square: 87.5 },
        whiteHomeRank: { y: 806 },
        blackHomeRank: { y: 194 }
      },
      reflexes: [
        { name: 'chess_square_center',
          description: 'Compute normalized center of square file 1..8, rank 1..8',
          squareCenter: function (file, rank) {
            return { x: Math.round(150 + (file - 1) * 87.5 + 43.75),
                     y: Math.round(850 - (rank - 1) * 87.5 - 43.75) };
          } }
      ]
    },
    'org.lichess.mobileapp': {
      label: 'Lichess',
      starterVersion: VERSION,
      rules: [
        'LICHESS CONTROL ZONES: board x=150..850, y=150..850 on a 0..1000 grid (~87.5 per square). Tap piece then destination; verify legality with parallel text-only reasoning first.',
        'Never touch the resign button; use analysis or move list on the right edge only for review.'
      ],
      anchors: [
        'board_center@x=500,y=500',
        'white_pieces@x=500,y=760 (tap)',
        'black_pieces@x=500,y=240 (tap)'
      ],
      controlZones: {
        board: { x1: 150, y1: 150, x2: 850, y2: 850, square: 87.5 }
      },
      reflexes: []
    }
  };

  function clone(o) { return JSON.parse(JSON.stringify(o)); }
  function arr(v) { return v && typeof v.length === 'number' ? v : []; }
  function clamp(v, lo, hi) { return Math.max(lo, Math.min(hi, v)); }

  function load(pkg) {
    if (!pkg) return {};
    try {
      var raw = memory.getPlaybook(pkg);
      var pb = JSON.parse(raw || '{}');
      return pb && typeof pb === 'object' ? pb : {};
    } catch (e) { return {}; }
  }

  function save(pkg, pb) {
    if (!pkg || !pb || typeof pb !== 'object') return false;
    try { return !!memory.savePlaybook(pkg, JSON.stringify(pb)); }
    catch (e) { return false; }
  }

  function pushUnique(list, value, max) {
    var text = String(value || '').trim().replace(/[\r\n]+/g, ' ').slice(0, 180);
    if (!text) return list;
    if (list.indexOf(text) >= 0) return list;
    list.push(text);
    while (list.length > max) list.shift();
    return list;
  }

  function signature(v) {
    if (v === undefined || v === null) return '';
    if (typeof v === 'string') return v.trim();
    try { return JSON.stringify(v); } catch (e) { return String(v); }
  }

  /** Merge starter rules/anchors/macros into an existing playbook without erasing learned data. */
  function mergeStarter(pkg, starter) {
    var pb = load(pkg);
    if (pb.starterVersion === starter.starterVersion) return false;
    pb.package = pkg;
    pb.label = pb.label || starter.label;
    pb.rules = arr(pb.rules);
    pb.anchors = arr(pb.anchors);
    pb.anchorMap = arr(pb.anchorMap);
    pb.macros = arr(pb.macros);
    pb.reflexes = arr(pb.reflexes);
    pb.lessons = arr(pb.lessons);
    var i;
    for (i = 0; i < arr(starter.rules).length; i++) pushUnique(pb.rules, starter.rules[i], MAX_RULES);
    for (i = 0; i < arr(starter.anchors).length; i++) pushUnique(pb.anchors, starter.anchors[i], MAX_ANCHORS);
    if (starter.anchorMap) pb.anchorMap = starter.anchorMap.slice(0, MAX_ANCHOR_MAP);
    if (starter.controlZones) pb.controlZones = starter.controlZones;
    if (starter.macros) {
      for (i = 0; i < starter.macros.length; i++) {
        if (!pb.macros.some(function (m) { return m && m.name === starter.macros[i].name; }))
          pb.macros.push(clone(starter.macros[i]));
      }
    }
    if (starter.reflexes) {
      for (i = 0; i < starter.reflexes.length; i++) {
        var ref = clone(starter.reflexes[i]);
        if (typeof ref.squareCenter === 'function') delete ref.squareCenter;
        if (!pb.reflexes.some(function (r) { return r && r.name === ref.name; })) pb.reflexes.push(ref);
      }
    }
    pb.starterVersion = starter.starterVersion;
    return save(pkg, pb);
  }

  function seed() {
    var seeded = [];
    var pkg;
    for (pkg in STARTERS) {
      if (Object.prototype.hasOwnProperty.call(STARTERS, pkg)) {
        mergeStarter(pkg, STARTERS[pkg]);
        seeded.push(pkg);
      }
    }
    return seeded;
  }

  /** Pre-Task Recall: native memory.recall() is also injected directly into AgentLoop.system(). */
  function preTask(pkg) {
    if (!pkg) return '';
    var pb = load(pkg);
    var nativeRecall = '';
    try { nativeRecall = memory.recall(pkg) || ''; } catch (e) {}
    var parts = [];
    if (nativeRecall) parts.push(nativeRecall);
    if (pb.label) parts.push('App profile: ' + pb.label);
    if (pb.controlZones) parts.push('Control zones: ' + JSON.stringify(pb.controlZones));
    if (arr(pb.reflexes).length) {
      var names = pb.reflexes.map(function (r) { return r.name; });
      parts.push('Ready reflexes: ' + names.join(', '));
    }
    return parts.join('\n').trim();
  }

  /** Auto-Save Learned Anchors after a screen-diff confirms the action changed state. */
  function observe(pkg, action, beforeState, afterState, opts) {
    opts = opts || {};
    var before = signature(beforeState);
    var after = signature(afterState);
    var changed = !!opts.forceChanged || (before !== after && after.length > 0);
    if (!changed) return { saved: false, reason: 'no-screen-change', pkg: pkg || '' };
    var x = clamp(Math.round(Number(action.normalizedX !== undefined ? action.normalizedX : action.x)), 0, 1000);
    var y = clamp(Math.round(Number(action.normalizedY !== undefined ? action.normalizedY : action.y)), 0, 1000);
    if (!isFinite(x) || !isFinite(y)) return { saved: false, reason: 'bad-coordinates', pkg: pkg || '' };
    var role = String(action.elementRole || action.role || action.element || 'target').slice(0, 48);
    var type = String(action.actionType || action.type || 'tap').slice(0, 24);
    var pb = load(pkg);
    pb.rules = arr(pb.rules);
    pb.anchors = arr(pb.anchors);
    pb.anchorMap = arr(pb.anchorMap);
    pb.failures = pb.failures && typeof pb.failures === 'object' ? pb.failures : {};
    pb.successes = (Number(pb.successes) || 0) + 1;
    pb.failures[signature(opts.stateKey || before)] = 0;
    var anchor = {
      elementRole: role, normalizedX: x, normalizedY: y,
      actionType: type, screenState: String(opts.stateKey || '').slice(0, 80),
      savedAt: Date.now ? Date.now() : 0
    };
    var exists = pb.anchorMap.some(function (a) {
      return a && a.elementRole === role && a.normalizedX === x && a.normalizedY === y;
    });
    if (!exists) {
      pb.anchorMap.push(anchor);
      while (pb.anchorMap.length > MAX_ANCHOR_MAP) pb.anchorMap.shift();
      pushUnique(pb.anchors, role + '@x=' + x + ',y=' + y + ' (' + type + ')', MAX_ANCHORS);
    }
    var ok = save(pkg, pb);
    return { saved: ok, changed: true, anchor: anchor, successes: pb.successes };
  }

  /** Convenience wrappers for tap / swipe / multi_touch success logging. */
  function recordTap(pkg, role, x, y, beforeState, afterState, opts) {
    return observe(pkg, { elementRole: role, normalizedX: x, normalizedY: y, actionType: 'tap' },
      beforeState, afterState, opts);
  }
  function recordSwipe(pkg, role, x, y, toX, toY, beforeState, afterState, opts) {
    return observe(pkg, { elementRole: role, normalizedX: x, normalizedY: y, actionType: 'swipe' },
      beforeState, afterState, opts);
  }

  /** Optional vision-based screen diff when the caller has no accessibility signature. */
  async function observeVision(pkg, action, beforeDesc, afterDesc, opts) {
    opts = opts || {};
    var q = 'Compare these two Android screen states for the app ' + (pkg || 'current app') +
      '. State A: ' + String(beforeDesc || '') + '\nState B: ' + String(afterDesc || '') +
      '\nReply with exactly one word: CHANGED or SAME.';
    try {
      var verdict = await llm.callVision(q);
      if (!/CHANGED/i.test(String(verdict || ''))) return { saved: false, reason: 'vision-no-change' };
      opts.forceChanged = true;
      return observe(pkg, action, beforeDesc, afterDesc, opts);
    } catch (e) { return { saved: false, reason: 'vision-error' }; }
  }

  /**
   * Failure-Reflection Lesson Writer.
   * Counts failures per screen state; on the 2nd identical-state failure it asks a
   * fast text-only model via llm.callTextParallel for a 1-sentence root-cause rule
   * and permanently appends it to the app's Playbook.
   */
  function failure(pkg, stateKey, reason) {
    var key = signature(stateKey) || 'default';
    var pb = load(pkg);
    pb.failures = pb.failures && typeof pb.failures === 'object' ? pb.failures : {};
    pb.lessons = arr(pb.lessons);
    var count = (Number(pb.failures[key]) || 0) + 1;
    pb.failures[key] = count;
    save(pkg, pb);
    if (count >= 2) {
      reflect(pkg, key, reason).catch(function () { return null; });
      return { count: count, reflecting: true, pkg: pkg };
    }
    return { count: count, reflecting: false, pkg: pkg };
  }

  async function reflect(pkg, stateKey, reason) {
    var pb = load(pkg);
    var context = 'App: ' + (pkg || 'unknown') + '. Screen state: ' + String(stateKey || '') +
      '. Failed action or reason: ' + String(reason || 'repeated failure') +
      '. Existing lessons: ' + arr(pb.lessons).slice(-5).join(' | ');
    var prompt = 'You are a concise Android automation coach. Given a repeated UI failure, ' +
      'write exactly ONE short sentence (max 140 chars) stating the root cause and the concrete ' +
      'fix for the next attempt. No preamble, no numbering, no quotes.\n' + context;
    var raw = await llm.callTextParallel([prompt]);
    var text = '';
    try {
      var answers = JSON.parse(raw);
      if (answers && typeof answers.length === 'number') text = String(answers[0] || '');
      else if (typeof answers === 'string') text = answers;
    } catch (e) { text = String(raw || ''); }
    text = String(text || '').trim().replace(/^["'\s]+|["'\s]+$/g, '').replace(/[\r\n]+/g, ' ');
    var dot = text.search(/[.!?]/);
    if (dot > 20) text = text.slice(0, dot + 1);
    text = text.slice(0, 180);
    if (!text) return null;
    pb = load(pkg);
    pb.lessons = arr(pb.lessons);
    pb.rules = arr(pb.rules);
    pushUnique(pb.lessons, text, MAX_LESSONS);
    pushUnique(pb.rules, 'Lesson: ' + text, MAX_RULES);
    pb.failures = pb.failures && typeof pb.failures === 'object' ? pb.failures : {};
    pb.failures[signature(stateKey) || 'default'] = 0;
    pb.lastReflection = text;
    save(pkg, pb);
    return text;
  }

  /**
   * Firefox 1-second search reflex: Cursor F1 taps the address/search bar,
   * Cursor F2 focuses/pastes, then Enter submits. Draws F1/F2 on the capture-visible
   * canvas, dispatches the 2-cursor stroke, and steers the native agent to paste+Enter.
   */
  function reflexFirefox(query) {
    var q = String(query || '').trim();
    var strokes = [
      { id: 1, x: 500, y: 105, phase: 'down', hold: false, duration: 60, spawn: true },
      { id: 2, x: 500, y: 150, phase: 'down', hold: false, duration: 60, spawn: true }
    ];
    overlay.finger(1, 500, 105);
    overlay.finger(2, 500, 150);
    overlay.animateRipple(500, 105, '#00c8ff');
    var dispatched = agent.multiTouch(JSON.stringify({ strokes: strokes }));
    var steerText = 'Firefox 1s search reflex: F1 tapped address bar (500,105), F2 ready at (500,150). ' +
      (q ? 'Paste "' + q.slice(0, 300) + '" into the focused bar and press Enter now. ' : '') +
      'Skip discovery frames.';
    try { agent.steer(steerText); } catch (e) {}
    return {
      dispatched: dispatched,
      cursors: ['F1', 'F2'],
      nativeSteps: [
        { action: 'tap', x: 500, y: 105 },
        { action: 'type', text: q, clear: true, submit: true }
      ]
    };
  }

  /** Generic starter-reflex runner by name (firefox_search_1s, pool_aim_and_shoot, ...). */
  function runReflex(pkg, name, query) {
    if (pkg === 'org.mozilla.firefox' && name === 'firefox_search_1s') return reflexFirefox(query);
    var pb = load(pkg);
    var found = null;
    for (var i = 0; i < arr(pb.reflexes).length; i++) {
      if (pb.reflexes[i].name === name) { found = pb.reflexes[i]; break; }
    }
    if (!found || !arr(found.cursors).length) return { dispatched: false, reason: 'unknown-reflex' };
    var strokes = found.cursors.slice(0, 10);
    for (var j = 0; j < strokes.length; j++) overlay.finger(strokes[j].id || (j + 1), strokes[j].x, strokes[j].y);
    return { dispatched: agent.multiTouch(JSON.stringify({ strokes: strokes })), cursors: found.cursors.length };
  }

  function remember(pkg, rule) {
    var pb = load(pkg);
    pb.rules = arr(pb.rules);
    pushUnique(pb.rules, rule, MAX_RULES);
    return save(pkg, pb);
  }

  function forget(pkg) { return save(pkg, { package: pkg, starterVersion: '' }); }

  return {
    VERSION: VERSION,
    STARTERS: STARTERS,
    seed: seed,
    load: load,
    save: save,
    preTask: preTask,
    recall: preTask,
    remember: remember,
    observe: observe,
    observeVision: observeVision,
    recordTap: recordTap,
    recordSwipe: recordSwipe,
    failure: failure,
    reflect: reflect,
    reflexFirefox: reflexFirefox,
    runReflex: runReflex,
    forget: forget
  };
})();

// Backwards-compatible global helpers used by other hot modules.
function pbLoad(pkg) { return JoyPlaybook.load(pkg); }
function pbSave(pkg, obj) { return JoyPlaybook.save(pkg, obj); }
function pbRemember(pkg, rule) { return JoyPlaybook.remember(pkg, rule); }
function pbAnchor(pkg, name, x, y) {
  var pb = JoyPlaybook.load(pkg);
  pb.anchors = pb.anchors || [];
  var line = name + '@x=' + x + ',y=' + y + ' (tap)';
  if (pb.anchors.indexOf(line) < 0) {
    pb.anchors.push(line);
    while (pb.anchors.length > 40) pb.anchors.shift();
  }
  return JoyPlaybook.save(pkg, pb);
}
function pbRecall(pkg) { return JoyPlaybook.preTask(pkg); }
function factGet(key) { return memory.getFact(key); }
function factSet(key, value) { return memory.saveFact(key, value); }

// Seed starter reflexes on every engine restart (idempotent; learned data preserved).
JoyPlaybook.seed();
