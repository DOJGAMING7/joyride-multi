// JoyScriptRunner — DOJ-Engine metadata gate + FIXER invocation wrapper (v1.4.0).
// Every script must carry {name, version, preconditions, expected_result, on_failure,
// max_ms, safety}. DOJ-Commander/FIXER refuses to run metadata-incomplete or broken
// scripts. Happy path adds no extra overlay/native calls; FIXER fires on errors only.
// Load order note: HotEngine evaluates files alphabetically, so bridge.js/minibot.js
// resolve JoyScriptRunner lazily at call time (not at load time).

var JoyScriptRunner = (function () {
  var VERSION = '1.4.0';
  var REQUIRED = ['name', 'version', 'preconditions', 'expected_result', 'on_failure', 'max_ms', 'safety'];

  /** Synthetic broken script logically stored at workspace/_global/scripts/broken_test.js. */
  var BROKEN_TEST = {
    path: 'workspace/_global/scripts/broken_test.js',
    metadata: {
      name: 'broken_test',
      version: '1.4.0',
      preconditions: ['not_broken'],
      expected_result: 'throws_synthetic_fixer_error',
      on_failure: 'log_and_breaker',
      max_ms: 2000,
      safety: {
        forbidden_packages: [],
        max_taps_per_minute: 60,
        require_confirm_for: [],
        max_session_minutes: 30
      }
    }
  };

  function metadataFor(scriptName) {
    if (scriptName === 'chess_prediction') {
      return typeof ChessCoPilot !== 'undefined' ? ChessCoPilot.METADATA : null;
    }
    if (scriptName === 'broken_test') return BROKEN_TEST.metadata;
    return null;
  }
  function validate(meta) {
    var missing = [];
    for (var i = 0; i < REQUIRED.length; i++) {
      var f = REQUIRED[i];
      if (!meta || meta[f] === undefined || meta[f] === null || meta[f] === '') missing.push(f);
    }
    if (meta && (!Array.isArray(meta.preconditions) || typeof meta.safety !== 'object' ||
        !Number.isFinite(Number(meta.max_ms)) || Number(meta.max_ms) <= 0)) {
      missing.push('malformed_fields');
    }
    return missing;
  }
  function checkPreconditions(meta, scriptName) {
    var list = meta.preconditions || [];
    for (var i = 0; i < list.length; i++) {
      var p = list[i];
      if (p === 'minimax_loaded') {
        if (typeof ChessCoPilot === 'undefined' || typeof ChessCoPilot.solveFromFen !== 'function')
          return { ok: false, failed: p };
      } else if (p === 'not_broken') {
        if (typeof Fixer !== 'undefined' && Fixer.getTrust(scriptName).state === 'broken')
          return { ok: false, failed: p };
      } else if (p === 'offline_engine') {
        if (typeof ChessCoPilot !== 'undefined' && !ChessCoPilot.METADATA.offline)
          return { ok: false, failed: p };
      }
    }
    return { ok: true, failed: '' };
  }
  function isErrorResult(result) {
    if (!result) return false;
    if (result.ok === false) return true;
    if (typeof result.error === 'string' && result.error) return true;
    if (typeof result === 'string' && /^(JS error:|error:)/i.test(result)) return true;
    return false;
  }
  function requiresDraw(meta, opts) {
    if (opts && opts.expectDraw === true) return true;
    return typeof meta.expected_result === 'string' && /drawn\s*>=\s*1/.test(meta.expected_result);
  }
  function execute(scriptName, args, opts) {
    if (scriptName === 'chess_prediction') {
      // v1.3.3.2 main-thread guard: demo() never blocks overlay.*; skipTrustRecord
      // prevents double counting when run() records the outcome itself.
      return ChessCoPilot.demo(undefined, undefined, { skipTrustRecord: true });
    }
    if (scriptName === 'broken_test') {
      throw new Error('synthetic_fixer_error');
    }
    throw new Error('unknown_script:' + scriptName);
  }

  /** run(scriptName, args, {mode:'preview'|'live', synthetic:false, expectDraw:false}). */
  function run(scriptName, args, opts) {
    opts = opts || {};
    args = args || {};
    var mode = opts.mode === 'live' ? 'live' : 'preview';
    var meta = metadataFor(scriptName);
    if (!meta) {
      Fixer.log({ script: scriptName, error: 'metadata_missing', source: 'metadata_invalid',
                  action_taken: 'refused', trust_before: 'draft', trust_after: 'draft' });
      return { ok: false, error: 'metadata_missing', source: 'metadata_invalid', fixer_action: 'refused' };
    }
    var missing = validate(meta);
    if (missing.length) {
      Fixer.log({ script: scriptName, error: 'metadata_invalid:' + missing.join(','),
                  source: 'metadata_invalid', action_taken: 'refused' });
      return { ok: false, error: 'metadata_invalid', missing: missing,
               source: 'metadata_invalid', fixer_action: 'refused' };
    }
    var trust = Fixer.getTrust(scriptName);
    var syntheticTest = scriptName === 'broken_test' && opts.synthetic === true;
    if (trust.state === 'broken' && !syntheticTest) {
      Fixer.log({ script: scriptName, error: 'script_broken', source: 'broken_state',
                  action_taken: 'refused', trust_before: trust.state, trust_after: trust.state });
      return { ok: false, error: 'script_broken', source: 'broken_state', fixer_action: 'refused' };
    }
    var pre = checkPreconditions(meta, scriptName);
    if (!pre.ok) {
      var pf = Fixer.onFailure(scriptName, 'precondition_failed:' + pre.failed,
        'precondition_fail', mode, meta);
      return { ok: false, error: 'precondition_failed', failed: pre.failed,
               source: 'precondition_fail', fixer_action: pf.action,
               breaker_fired: pf.breaker_fired, session_stopped: pf.session_stopped };
    }
    var start = Date.now();
    try {
      var result = execute(scriptName, args, opts);
      var ms = Date.now() - start;
      if (ms > meta.max_ms) {
        var mf = Fixer.onFailure(scriptName, 'max_ms_exceeded:' + ms,
          'max_ms_exceeded', mode, meta);
        return { ok: false, error: 'max_ms_exceeded', source: 'max_ms_exceeded',
                 fixer_action: mf.action, breaker_fired: mf.breaker_fired, ms: ms };
      }
      if (isErrorResult(result)) {
        var msg = typeof result === 'string' ? result : (result.error || 'error_result');
        var ef = Fixer.onFailure(scriptName, msg, 'error_result', mode, meta);
        return { ok: false, error: String(msg).slice(0, 120), source: 'error_result',
                 fixer_action: ef.action, breaker_fired: ef.breaker_fired };
      }
      if (requiresDraw(meta, opts) && result && result.drawn === 0 &&
          result.skipped !== true && result.hint !== 'ui_thread_blocked') {
        var df = Fixer.onFailure(scriptName, 'no_draw', 'no_draw', mode, meta);
        return { ok: false, error: 'no_draw', source: 'no_draw',
                 fixer_action: df.action, breaker_fired: df.breaker_fired };
      }
      var s = Fixer.onSuccess(scriptName, mode, meta);
      return { ok: true, result: result, trust_state: s.state,
               fixer_action: s.action, ms: ms, mode: mode };
    } catch (e) {
      var err = Fixer.errText(e);
      var f = Fixer.onFailure(scriptName, err, 'script_throw', mode, meta);
      return { ok: false, caught: true, error: err, source: 'script_throw',
               fixer_action: f.action, breaker_fired: f.breaker_fired,
               session_stopped: f.session_stopped, trust_state: f.state };
    }
  }

  /** Direct Quick Test / ToolsView entry (ChessCoPilot.demo called natively in JS). */
  function onDirectPreview(scriptName, meta) {
    return Fixer.onSuccess(scriptName || 'chess_prediction', 'preview',
      meta || metadataFor(scriptName || 'chess_prediction'));
  }
  /** Direct live entry (background-thread refresh/draw). */
  function onDirectLive(scriptName, meta) {
    return Fixer.onSuccess(scriptName || 'chess_prediction', 'live',
      meta || metadataFor(scriptName || 'chess_prediction'));
  }

  return {
    VERSION: VERSION,
    REQUIRED: REQUIRED,
    BROKEN_TEST: BROKEN_TEST,
    metadataFor: metadataFor,
    validate: validate,
    run: run,
    onDirectPreview: onDirectPreview,
    onDirectLive: onDirectLive
  };
})();
