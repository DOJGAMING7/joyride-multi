// JoyTools: Live Tool Registry. Registers every active engine tool with its version,
// ACTIVE status and description into memory.saveFact("installed_tools", ...) on every
// Restart Engine so Settings ⚙️ -> Workspace -> Facts shows all present tools immediately.

var JoyTools = (function () {
  var TOOLS = [
    {
      name: 'MultiCursorTool',
      version: '1.2.0',
      status: 'ACTIVE',
      description: 'F1-F10 simultaneous 10-cursor multi-touch with distinct high-contrast colors, teleport-spawn flash rings, hold/anchor pulses and curved drag trails (core/cursors.js).',
      module: 'core/cursors.js',
      probe: function () { return typeof JoyCursors !== 'undefined'; }
    },
    {
      name: 'DrawLinesTool',
      version: '1.2.0',
      status: 'ACTIVE',
      description: 'Capture-visible JoyOverlayCanvas vectors: drawLine, drawCircle, animateRipple, clear and instant show/hide lines via JoyMiniBot (core/cursors.js).',
      module: 'core/cursors.js',
      probe: function () { return typeof JoyCursors !== 'undefined'; }
    },
    {
      name: 'TouchShieldTool',
      version: '1.1.1',
      status: 'ACTIVE',
      description: 'Pass-through touch shield, unlocked by default (FLAG_NOT_TOUCHABLE); only a manual PiP lock tap enables touch blocking (core/bridge.js, core/cursors.js).',
      module: 'core/bridge.js',
      probe: function () { return typeof JoyrideCore !== 'undefined'; }
    },
    {
      name: 'ScriptRunnerTool',
      version: '1.4.0',
      status: 'ACTIVE',
      description: 'QuickJS hot-module loader + JoyScriptRunner metadata gate and FIXER error trigger: trust draft->verified->trusted->broken, 3-strike breaker and bounded decision log (core/fixer.js, core/script_runner.js, core/bridge.js).',
      module: 'core/script_runner.js',
      probe: function () { return typeof JoyrideCore !== 'undefined'; }
    },
    {
      name: 'MemoryPlaybookTool',
      version: '1.1.0',
      status: 'ACTIVE',
      description: 'Self-learning app/game playbook: pre-task recall, screen-diff anchor auto-save, failure reflection and starter reflexes (core/playbook.js).',
      module: 'core/playbook.js',
      probe: function () { return typeof JoyPlaybook !== 'undefined'; }
    },
    {
      name: 'ParallelAgentTool',
      version: '1.0.0',
      status: 'ACTIVE',
      description: 'Fast text-only llm.callTextParallel sub-agents, visionAsk and dependency-free web lookup (core/parallel.js).',
      module: 'core/parallel.js',
      probe: function () { return typeof parallelReason === 'function'; }
    },
    {
      name: 'MiniBotRouter',
      version: '1.4.0',
      status: 'ACTIVE',
      description: '<10ms local keyword + script router: show/hide/clear lines, play easy/normal/pro, custom move / try, start / switch to, engine/pool/chess/draw/touch/memory.recall diagnostics, chess fen/layout/setup, 10-finger spread, fixer test/test 3x/log, trust status/reset/list (core/minibot.js).',
      module: 'core/minibot.js',
      probe: function () { return typeof JoyMiniBot !== 'undefined'; }
    },
    {
      name: 'ChessCoPilot',
      version: '1.4.0',
      status: 'ACTIVE',
      description: 'System 2 100% offline Chess Co-Pilot: pure-JS minimax + per-app workspace board layout; Green best, Yellow backup, Red opponent threat arrows (scripts/chess_prediction.js, scripts/chess_setup.js).',
      module: 'scripts/chess_prediction.js',
      probe: function () { return typeof ChessCoPilot !== 'undefined'; }
    },
    {
      name: 'PoolAimCoPilot',
      version: '1.3.0',
      status: 'ACTIVE',
      description: '8 Ball Pool dual-thumb co-pilot & offline auto-pilot: cue->ghost->pocket trajectory and bank guide lines plus simultaneous F1 aim + F2 power pullback respecting MiniBot difficulty (scripts/pool_aim.js).',
      module: 'scripts/pool_aim.js',
      probe: function () { return typeof PoolCoPilot !== 'undefined'; }
    }
  ];

  function format() {
    var lines = ['JOYRIDE INSTALLED TOOLS | v1.3.2 | ' + TOOLS.length + ' ACTIVE'];
    for (var i = 0; i < TOOLS.length; i++) {
      var t = TOOLS[i];
      lines.push('[' + t.status + '] ' + t.name + ' v' + t.version + ' — ' + t.description);
    }
    return lines.join('\n');
  }

  function json() {
    var slim = [];
    for (var i = 0; i < TOOLS.length; i++) {
      slim.push({ name: TOOLS[i].name, version: TOOLS[i].version,
        status: TOOLS[i].status, description: TOOLS[i].description, module: TOOLS[i].module });
    }
    return JSON.stringify(slim);
  }

  function list() { return format(); }

  function status(name) {
    for (var i = 0; i < TOOLS.length; i++) {
      if (TOOLS[i].name === name) {
        var loaded = TOOLS[i].probe ? TOOLS[i].probe() : true;
        return TOOLS[i].name + ' v' + TOOLS[i].version + ' [' +
          (loaded ? TOOLS[i].status : 'REGISTERED') + ']';
      }
    }
    return 'Unknown tool: ' + name;
  }

  /** Runs on every Restart Engine (and can be re-called after all scripts load). */
  function install() {
    try { memory.saveFact('installed_tools', format()); } catch (e) {}
    try { memory.saveFact('installed_tools_json', json()); } catch (e) {}
    try { memory.saveFact('installed_tools_count', String(TOOLS.length)); } catch (e) {}
    return TOOLS.length + ' tools registered';
  }

  return {
    VERSION: '1.3.2',
    TOOLS: TOOLS,
    format: format,
    json: json,
    list: list,
    status: status,
    install: install
  };
})();

// Automatic registry write on every Restart Engine.
JoyTools.install();
