// JoyHistory: rich versioned hot-update history + startup visual proof.
// Every mini-update records Version, Date, Added Features, Bug Fixes and
// Current Build Summary. On Restart Engine the full formatted release notes are
// saved into memory.saveFact("hot_update_history", ...) and a crisp, pass-through
// color-coded summary flashes on the capture-visible canvas (auto-clears natively).

var JoyHistory = (function () {
  var VERSION = '1.4.0';
  var BANNER = 'JoyEngine v1.4.0 Ready';

  var HISTORY = [
    {
      version: '1.0.0',
      date: '2026-12-24',
      addedFeatures: [
        'Initial hot-reloadable QuickJS core bundled with the Consolidated Native Core APK (v0.3.0-build.2)',
        '10-cursor F1-F10 multi-touch helpers and capture-visible canvas overlay helpers',
        'Playbook memory helpers, parallel text reasoning and web lookup wrappers'
      ],
      bugFixes: [
        'None (baseline release)'
      ],
      currentBuildSummary: 'Baseline native core with GitHub Link -> Install -> Restart Engine hot-reload, provider pool, 10-cursor multi-touch and capture-visible overlay.',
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
      addedFeatures: [
        'Self-Learning App & Game Playbook Engine with pre-task recall',
        'Screen-diff-verified auto-save of learned anchors via memory.savePlaybook',
        'Failure-reflection lesson writer via llm.callTextParallel after 2 repeated failures',
        'Starter reflexes for Firefox, 8 Ball Pool and Chess control zones'
      ],
      bugFixes: [
        'Prevented repeated mistakes by injecting recalled rules, anchors and lessons into AgentLoop.system()'
      ],
      currentBuildSummary: 'Self-learning playbook engine active: recall before tasks, verify anchors after taps, reflect on failures.',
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
      addedFeatures: [
        'Structured history array in manifest.json and JoyHistory startup version badge',
        'Facts hot_engine_version / hot_engine_history / hot_engine_banner for in-app inspection',
        'Non-blocking startup proof (JoyEngine v1.1.1 Ready)'
      ],
      bugFixes: [
        'DISABLE Auto-TouchShield: touchShieldDefault=false and autoLockOnRun=false',
        'Force overlay.setTouchLock(false) + overlay.clear() on every engine start/restart',
        'Fix screen-lock / PiP status-banner overlap during live runs'
      ],
      currentBuildSummary: 'Unlocked-by-default screen with explicit restart proof; native self-overlay exclusion queued for v0.3.1 APK.',
      files: ['manifest.json', 'config/learning.json', 'core/bridge.js', 'core/history.js', 'UPDATE_HISTORY.md'],
      changes: [
        'DISABLE Auto-TouchShield: touchShieldDefault=false and autoLockOnRun=false',
        'Force overlay.setTouchLock(false) + overlay.clear() on every engine start/restart',
        'Fix screen-lock / PiP status-banner overlap during live runs',
        'Add v1.1.1 versioned history and non-blocking startup version badge (JoyEngine v1.1.1 Ready)'
      ]
    },
    {
      version: '1.2.0',
      date: '2026-12-25',
      addedFeatures: [
        'JoyMiniBot local keyword + script router (<10ms, zero cloud lag): show/hide/clear lines, play easy/normal/pro, custom move / try, start / switch to',
        '10-Cursor Distinct Colors (F1 Cyan, F2 Lime, F3 Magenta, F4 Gold, F5 Coral Red, F6 Violet, F7 Sky Blue, F8 Mint, F9 Orange, F10 Pink), teleport-spawn flash rings, hold/anchor pulses and curved drag trails',
        'CHESS-PREDICTION Co-Pilot using llm.callTextParallel text-only sub-agents, drawing Green (best), Yellow (backup) and Red (opponent threat) arrows',
        'Rich Versioned Update History: Version, Date, Added Features, Bug Fixes and Current Build Summary saved to memory.saveFact("hot_update_history", ...)'
      ],
      bugFixes: [
        'Overlay line vectors can now be hidden or cleared instantly without restarting the engine',
        'Custom multi-cursor gestures and mode scaling apply immediately instead of waiting for a model round-trip',
        'Task switching now stops the active loop and clears canvas/cursors before launch',
        'Runtime state persisted in memory facts (minibot_state, hot_update_summary) for in-app inspection'
      ],
      currentBuildSummary: 'Zero-rebuild v1.2.0 hot engine: <10ms MiniBot router, 10-color visual cursors, Chess-Prediction Co-Pilot and full versioned release notes. Native PiP tap/focus fix queued for next consolidated APK.',
      files: [
        'manifest.json', 'UPDATE_HISTORY.md',
        'config/learning.json', 'core/bridge.js', 'core/history.js',
        'core/cursors.js', 'core/minibot.js', 'scripts/chess_prediction.js'
      ],
      changes: [
        'Add JoyMiniBot (<10ms local command + gesture router)',
        'Upgrade 10 cursors with distinct high-contrast colors, spawn rings, hold pulses and curved trails',
        'Add CHESS-PREDICTION Co-Pilot with parallel text sub-agents and Green/Yellow/Red arrows',
        'Upgrade JoyHistory to full structured release notes and startup summary'
      ]
    },
    {
      version: '1.3.0',
      date: '2026-12-25',
      addedFeatures: [
        'Live Tool Registry (core/tools_registry.js): registers MultiCursorTool, DrawLinesTool, TouchShieldTool, ScriptRunnerTool, MemoryPlaybookTool, ParallelAgentTool, MiniBotRouter, ChessCoPilot and PoolAimCoPilot with version, ACTIVE status and description into memory.saveFact("installed_tools", ...) on every Restart Engine',
        '8 Ball Pool Dual-Thumb Co-Pilot & Auto-Pilot (scripts/pool_aim.js): shared cue -> ghost ball -> pocket trajectory and bank/bounce guide lines on JoyOverlayCanvas plus simultaneous F1 cue-aim + F2 power-slider pullback',
        'PoolCoPilot respects JoyMiniBot difficulty scaling (play easy = gentler/safer power and gentler cuts, play pro = full precision power) and provides offline PoolCoPilot.demo()'
      ],
      bugFixes: [
        'Shot geometry is computed locally in <10ms with ghost-ball cut angle and distance, avoiding cloud latency for pool aiming',
        'Power pullback is clamped to the on-screen power slider range for easy/normal/pro modes',
        'All active tools are now discoverable immediately in Workspace -> Facts via installed_tools'
      ],
      currentBuildSummary: 'Features-first v1.3.0 hot engine: 9-tool live registry, 8 Ball Pool shared trajectory lines + F1/F2 dual-thumb auto-pilot, MiniBot difficulty-aware power scaling. Native UI polish and tools/*.kt split queued for one consolidated build at the end.',
      files: [
        'manifest.json', 'UPDATE_HISTORY.md',
        'config/learning.json', 'core/bridge.js', 'core/history.js',
        'core/tools_registry.js', 'scripts/pool_aim.js'
      ],
      changes: [
        'Add core/tools_registry.js with installed_tools fact on Restart Engine',
        'Add scripts/pool_aim.js with shared trajectory lines and F1+F2 dual-thumb co-pilot/auto-pilot',
        'Bump manifest, bridge, learning config and versioned release history to v1.3.0'
      ]
    },
    {
      version: '1.3.1',
      date: '2026-12-25',
      addedFeatures: [
        'Native v0.3.2 Engine screen: Running/Stopped status, active QuickJS version, manifest URL, Restart Engine, Engine Status Probe, Test Draw Lines, Test 10-Finger Touch and Stop AI Session',
        'Native v0.3.2 Tools screen: reads installed_tools and lists all 9 ACTIVE tools with quick test triggers',
        'Focusable SteerActivity messenger launched from the PiP bar for reliable keyboard input, MiniBot <10ms commands and AI fallback with immediate inline reply/Toast',
        'JoyMiniBot local commands: list tools, engine status, draw test, test 10-finger; native agent.engineProbe / agent.touchTest / overlay.drawTest / agent.stopSession bindings'
      ],
      bugFixes: [
        'Fixed JoyOverlayCanvas normalized X coordinate double-scaling (captureW=540 clamped to 1000) that pushed lines, circles, ripples and F1-F10 rings off screen',
        'Fixed PipBar IME focus: TYPE_ACCESSIBILITY_OVERLAY cannot host a keyboard, so a real Activity now handles typing while overlay FLAG_NOT_FOCUSABLE is cleared/restored',
        'Fixed 10-finger multi-touch: removed target==null hard block, added canPerformGestures/stroke validation, two staggered 5-finger waves and last_touch_error fact + Toast reporting',
        'Fixed in-app Stop: removed filterTouchesWhenObscured on Home buttons, added Stop AI Session to the overflow menu and removed the early return when microphone mute state was null'
      ],
      currentBuildSummary: 'Native v0.3.2 + hot engine v1.3.1: live overlay draw fix, focusable PiP messenger, verified F1-F10 touch path, separate Engine and Tools screens and reliable in-app Stop.',
      files: [
        'manifest.json', 'UPDATE_HISTORY.md',
        'config/learning.json', 'core/bridge.js', 'core/history.js',
        'core/minibot.js', 'core/tools_registry.js'
      ],
      changes: [
        'Fix JoyOverlayCanvas 540px capture coordinate double-scaling for live lines/circles/ripples/F1-F10 rings',
        'Add SteerActivity focusable messenger + PipBar tap/keyboard/send fix',
        'Add Engine and Tools screens with live draw and staggered 10-finger touch tests',
        'Fix in-app Stop button and overflow menu; surface last_touch_error fact and Toast'
      ]
    },
    {
      version: '1.3.2',
      date: '2026-12-26',
      addedFeatures: [
        'JoyMiniBot diagnostic command routing: pool demo -> PoolCoPilot.demo(), chess demo -> ChessCoPilot.demo(), touch shield status / touch shield / touchshield -> memory.getFact("touch_shield_state", "unknown") with optional force-unlock, memory.recall("key") / recall key -> raw bridge value or "null"',
        'JoyMiniBot test 10-finger spread (and hyphen-free alias spread 10 fingers): 2 rows x 5 distinct strokes across x=100/300/500/700/900, y=350/650 in the 0..1000 normalized grid via agent.multiTouch; native SkydiveGesture.testTenFinger coordinate change queued for v0.3.3',
        'Version bump to v1.3.2 across manifest, bridge, learning config, tool registry, history and startup banner (JoyEngine v1.3.2 Ready)'
      ],
      bugFixes: [
        'Fixed diagnostic MiniBot commands falling through to the LLM cloud and returning invented text — all diagnostic commands now route to native bridge / offline co-pilots locally in <10ms',
        'Fixed memory.recall returning LLM-invented text instead of the raw bridge value ("null" when absent)',
        'Touch shield status now reads the touch_shield_state fact instead of guessing via the model; manual touch shield command forces the screen unlocked'
      ],
      currentBuildSummary: 'Zero-rebuild v1.3.2 hot engine: MiniBot diagnostic commands route directly to native bridge / offline co-pilots with zero LLM fallthrough, raw memory.recall and 10-finger spread proof.',
      files: [
        'manifest.json', 'UPDATE_HISTORY.md',
        'config/learning.json', 'core/bridge.js', 'core/history.js',
        'core/minibot.js', 'core/tools_registry.js'
      ],
      changes: [
        'Route pool demo, chess demo, touch shield status and memory.recall locally in JoyMiniBot (never LLM fallthrough)',
        'Add test 10-finger spread local 10-stroke coordinate proof via agent.multiTouch',
        'Bump hot engine to v1.3.2 with versioned history, banner and tool registry update'
      ]
    },
    {
      version: '1.3.3',
      date: '2026-12-26',
      addedFeatures: [
        'ChessCoPilot v1.3.3 SYSTEM 2 (100% offline): pure-JS full legal chess move generator, material + piece-square tables, alpha-beta + iterative deepening + MVV-LVA/check/killer move ordering, easy depth 2 with +/-15% eval noise, normal depth 4, pro depth 6 (time/node-capped <1s on mobile), returning {best, backup, threat, eval, ms, offline:true}',
        'Per-app workspace board layout at workspace/{package}/chess/board_layout.json (board {x,y,size,cell}, orientation, piece_templates, last_verified, confidence), square_to_pixel with orientation flip on the 0..1000 normalized grid, readBoard(packageName) 64-square template matching with NO_LAYOUT / NO_PIXEL_BRIDGE / LOW_CONFIDENCE codes, and live refresh re-render on FEN change with 4s arrow visibility',
        'scripts/chess_setup.js: one-time System 1 vision calibration (setupBoard(packageName), never called during normal play), plus MiniBot chess fen / chess layout / chess setup commands and compact <160 char offline ChessCoPilot.demo() for Tools Quick Test',
        'Version bump to v1.3.3 across manifest, bridge, learning config, tool registry, history and startup banner (JoyEngine v1.3.3 Ready)'
      ],
      bugFixes: [
        'Removed all llm.* and net.* calls from scripts/chess_prediction.js — reflex path is 100% offline with zero cloud latency',
        'Removed hardcoded board square coordinates from normal play: real board reads require a live-captured per-app workspace layout; arrows map from that layout or the orientation-flipped square_to_pixel grid',
        'Compact demo() JSON (<160 chars) so Tools Quick Test no longer truncates before offline:true and ms'
      ],
      currentBuildSummary: 'Zero-rebuild v1.3.3 hot engine: ChessCoPilot System 2 offline minimax, per-app workspace board layout, orientation-correct arrows and compact offline demo(). Screen-share only, no injection; coordinates from live screen, not hardcoded.',
      files: [
        'manifest.json', 'UPDATE_HISTORY.md',
        'config/learning.json', 'core/bridge.js', 'core/history.js',
        'core/minibot.js', 'core/tools_registry.js',
        'scripts/chess_prediction.js', 'scripts/chess_setup.js'
      ],
      changes: [
        'Replace ChessCoPilot llm.callTextParallel with pure-JS offline minimax (alpha-beta, iterative deepening, move ordering)',
        'Add per-app workspace board layout, square_to_pixel orientation flip, readBoard template matching and live refresh',
        'Add scripts/chess_setup.js one-time System 1 vision calibration and MiniBot chess fen/layout/setup commands',
        'Bump hot engine to v1.3.3 with versioned history, banner and compact offline demo()'
      ]
    },
    {
      version: '1.3.3.1',
      date: '2026-12-26',
      addedFeatures: [
        'ChessCoPilot.demo() draws 3 center-screen preview arrows (0..1000 grid) for 10s when no per-app board layout exists; live play stays 4s via ttlMs("demo"|"live")',
        'MiniBot chess demo / test chess / chess follow the exact same path as Tools Quick Test (compact JSON + arrows) with punctuation-tolerant matching; difficulty moved to separate "chess difficulty" command',
        'Version bump to v1.3.3.1 across manifest, bridge, learning config, tool registry, history and startup banner (JoyEngine v1.3.3.1 Ready)'
      ],
      bugFixes: [
        'Fixed false-positive drawn:3: JoyCursors.vectorArrow ignored overlay.drawLine() Boolean return and always returned true; now returns true only when every drawLine succeeds',
        'renderArrows() increments drawn only on successful vectorArrow()/drawLine(), saves last_chess_draw_error fact and surfaces draw_errors + start_share hint in demo JSON',
        'Fixed uncalibrated default-rect arrows landing off-target: demo uses center-screen preview arrows until a live workspace board layout is calibrated'
      ],
      currentBuildSummary: 'Zero-rebuild v1.3.3.1 hot engine: verified arrow drawLine success, center-screen 10s demo/preview arrows, honest draw_errors diagnostics and unified chess demo route. Live play arrows remain 4s.',
      files: [
        'manifest.json', 'UPDATE_HISTORY.md',
        'config/learning.json', 'core/cursors.js', 'core/history.js',
        'core/minibot.js', 'core/tools_registry.js', 'scripts/chess_prediction.js'
      ],
      changes: [
        'Make JoyCursors.vectorArrow verify every overlay.drawLine() Boolean return',
        'Add renderArrows()/drawDemoArrows(), 10s demo TTL, last_chess_draw_error fact and draw_errors in demo JSON',
        'Route chess demo to ChessCoPilot.demo() with exact Tools Quick Test parity; split out chess difficulty',
        'Bump hot engine to v1.3.3.1 with versioned history, banner and tool registry update'
      ]
    },
    {
      version: '1.3.3.2',
      date: '2026-12-26',
      addedFeatures: [
        'ANR-free ChessCoPilot.demo(): zero blocking overlay.clear/drawLine/animateRipple/finger calls on Android main thread; one safe overlay.drawTest() gives 9s visible proof; planned arrows saved in chess_last_result for ChessCoPilot.drawDemoArrows() on a background js_call',
        'plannedDemoArrows(), plannedMoveArrows(), drawTestProof() and allowOverlay guard on renderArrows()/draw()/drawDemoArrows(); last_chess_draw_error capped at 480 chars',
        'Version bump to v1.3.3.2 across manifest, bridge, learning config, tool registry, history and startup banner (JoyEngine v1.3.3.2 Ready)'
      ],
      bugFixes: [
        'Fixed Quick Test ANR with active screen-share session: AgentBridge.dispatch() posts to main and waits 4000ms per overlay.* call (16 calls = 64s UI thread stall)',
        'Fixed chess demo routing to LLM (opened chess.com): MiniBot null return after blocked draw made localCommand() fall through to peer.steer(); removing blocking overlay calls restores <10ms local interception',
        'Preserved v1.3.3.1 honesty: drawn counter, draw_errors, hint:ui_thread_blocked, last_chess_draw_error fact and verified drawLine truthfulness on background-thread draws'
      ],
      currentBuildSummary: 'Zero-rebuild v1.3.3.2 hot engine: ANR-free main-thread demo, MiniBot chess demo interception restored (no LLM fallthrough), safe drawTest visible proof, bounded error facts and ready background-thread arrow API. Native async overlay bridge queued for v0.3.3.',
      files: [
        'manifest.json', 'UPDATE_HISTORY.md',
        'config/learning.json', 'core/bridge.js', 'core/history.js',
        'core/minibot.js', 'core/tools_registry.js', 'scripts/chess_prediction.js'
      ],
      changes: [
        'Add allowOverlay guard to renderArrows()/draw()/drawDemoArrows() so main-thread evaluations skip blocking overlay.* calls',
        'Add plannedDemoArrows(), plannedMoveArrows(), drawTestProof() and 480-char error fact cap',
        'Protect MiniBot chess fen against main-thread overlay deadlock; bump hot engine to v1.3.3.2'
      ]
    },
    {
      version: '1.4.0',
      date: '2026-12-26',
      addedFeatures: [
        'FIXER error trigger (core/fixer.js): fires ONLY on script_throw, error_result, max_ms_exceeded, precondition_fail, no_draw, metadata_invalid or broken_state; never a layer between WATCHER -> COMPUTE -> RUNNER -> CORE',
        'Trust state machine in workspace/_global/trust.json (draft -> verified -> trusted -> broken) with Preview gate, 3-strike loop breaker (stop session + DOJ-AI escalation queue) and 100-entry ring-buffer decision log in workspace/_global/fixer_log.json',
        'JoyScriptRunner metadata gate (core/script_runner.js) enforcing {name, version, preconditions, expected_result, on_failure, max_ms, safety}; ChessCoPilot.METADATA + CommonJS module.exports; MiniBot fixer test / fixer test 3x / fixer log / fixer log clear / trust status / trust reset / trust list',
        'Version bump to v1.4.0 across manifest (13 installed files), bridge, learning config, tool registry, history and startup banner (JoyEngine v1.4.0 Ready)'
      ],
      bugFixes: [
        'Zero silent failures: every script exception, timeout, precondition failure or broken-state refusal is logged with trust_before/trust_after and action_taken',
        'Repetitive failure loops are broken after 3 consecutive failures with agent.stopSession() and a bounded fixer_escalation_queue fact',
        'v1.3.3.2 offline chess, honesty improvements, main-thread overlay guard and drawTest proof line remain intact'
      ],
      currentBuildSummary: 'Zero-rebuild v1.4.0 hot engine: FIXER error trigger, script metadata enforcement, trust state machine and 3-strike loop breaker. Error-only detection; screen-diff verification bridge queued for v0.3.3.',
      files: [
        'manifest.json', 'UPDATE_HISTORY.md',
        'config/learning.json', 'core/bridge.js', 'core/fixer.js',
        'core/history.js', 'core/minibot.js', 'core/script_runner.js',
        'core/tools_registry.js', 'scripts/chess_prediction.js', 'scripts/chess_setup.js'
      ],
      changes: [
        'Add core/fixer.js (error trigger, trust state machine, escalation queue, decision log)',
        'Add core/script_runner.js (metadata validation, precondition gate, timeout + error classification)',
        'Add ChessCoPilot.METADATA, wire bridge/MiniBot through JoyScriptRunner and add FIXER/Trust MiniBot commands'
      ]
    }
  ];

  function latest() { return HISTORY[HISTORY.length - 1]; }

  function notes(entry) {
    if (!entry) return '';
    var out = [
      'JOYRIDE HOT UPDATE | v' + entry.version + ' | ' + entry.date,
      'CURRENT BUILD SUMMARY: ' + entry.currentBuildSummary,
      'ADDED FEATURES:',
      formatBullets(entry.addedFeatures),
      'BUG FIXES:',
      formatBullets(entry.bugFixes),
      'FILES: ' + (entry.files || []).join(', ')
    ];
    return out.join('\n');
  }

  function formatBullets(list) {
    var rows = list || [];
    if (!rows.length) return ' - (none)';
    var out = [];
    for (var i = 0; i < rows.length; i++) out.push(' - ' + rows[i]);
    return out.join('\n');
  }

  function allNotes() {
    var parts = ['JOYRIDE HOT-MODULE FULL RELEASE HISTORY'];
    for (var i = 0; i < HISTORY.length; i++) parts.push(notes(HISTORY[i]));
    return parts.join('\n\n');
  }

  function summary() {
    var e = latest();
    return BANNER + ' | v' + e.version + ' (' + e.date + ') | ' +
      'Added: 100% offline ChessCoPilot minimax, per-app workspace board layout, orientation-correct arrows and one-time System 1 board setup | ' +
      'Fixed: zero llm.*/net.* in reflex path, no hardcoded play coordinates, compact <160 char demo()';
  }

  /** Crisp, self-expiring pass-through badge: F1-F10 color spectrum + green/gold markers. */
  function flash() {
    try {
      overlay.clear();
      overlay.setTouchLock(false);
      overlay.setThinking(false);
      var colors = ['#00e5ff', '#76ff03', '#ff00aa', '#ffd600', '#ff5252',
                    '#b388ff', '#40c4ff', '#00e676', '#ff9100', '#ff80ab'];
      for (var i = 0; i < colors.length; i++) {
        overlay.animateRipple(150 + i * 78, 940, colors[i]);
      }
      // Green = added features, Gold = bug fixes, Cyan = history saved.
      overlay.animateRipple(370, 890, '#34c759');
      overlay.animateRipple(500, 890, '#ffd600');
      overlay.animateRipple(630, 890, '#00e5ff');
      return BANNER;
    } catch (e) { return BANNER; }
  }

  function banner() { return BANNER; }

  function install() {
    var full = allNotes();
    try { memory.saveFact('hot_update_history', full); } catch (e) {}
    try { memory.saveFact('hot_update_summary', summary()); } catch (e) {}
    try { memory.saveFact('hot_engine_version', summary()); } catch (e) {}
    try { memory.saveFact('hot_engine_history', JSON.stringify(HISTORY)); } catch (e) {}
    try { memory.saveFact('hot_engine_banner', BANNER); } catch (e) {}
    return flash();
  }

  return {
    VERSION: VERSION,
    BANNER: BANNER,
    HISTORY: HISTORY,
    latest: latest,
    notes: notes,
    allNotes: allNotes,
    summary: summary,
    banner: banner,
    flash: flash,
    clear: function () { try { overlay.clear(); } catch (e) {} return true; },
    install: install
  };
})();

// Automatic startup proof on every Restart Engine.
JoyHistory.install();
