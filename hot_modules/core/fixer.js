// FIXER — ERROR TRIGGER ONLY (DOJ-Engine Pillar 4 / v1.4.0).
// Never sits between WATCHER -> COMPUTE -> RUNNER -> CORE; adds ZERO latency to the
// happy path. Fires only on script_throw, error_result, max_ms_exceeded,
// precondition_fail, no_draw, metadata_invalid or broken_state.
// Logical workspace files (no filesystem in QuickJS; persisted via memory.saveFact):
//   workspace/_global/trust.json     -> fact 'workspace._global.trust.json'
//   workspace/_global/fixer_log.json -> fact 'workspace._global.fixer_log.json'
// v1.4.0 detection is error-only; screen-diff verification is queued for v0.3.3 native.

var Fixer = (function () {
  var VERSION = '1.4.0';
  var TRUST_KEY = 'workspace._global.trust.json';
  var LOG_KEY = 'workspace._global.fixer_log.json';
  var ESCALATION_KEY = 'fixer_escalation_queue';
  var MAX_LOG = 100;
  var MAX_LOG_CHARS = 15600; // native memory.saveFact caps values at 16000 chars
  var MAX_ESCALATIONS = 20;
  var STATES = { broken: true, draft: true, verified: true, trusted: true };

  function now() { return Date.now(); }
  function errText(e) { return e && e.message ? String(e.message) : 'error'; }

  function readJson(key, fallback) {
    try {
      var raw = memory.getFact(key);
      return raw ? JSON.parse(raw) : fallback;
    } catch (e) { return fallback; }
  }
  function writeJson(key, obj) {
    try { memory.saveFact(key, JSON.stringify(obj)); return true; }
    catch (e) { return false; }
  }

  function trustDb() {
    var db = readJson(TRUST_KEY, null);
    if (!db || typeof db !== 'object' || !db.scripts || typeof db.scripts !== 'object') {
      db = { version: VERSION, scripts: {} };
    }
    return db;
  }
  function saveTrust(db) {
    writeJson(TRUST_KEY, db);
    var slim = {};
    for (var k in db.scripts) {
      if (Object.prototype.hasOwnProperty.call(db.scripts, k)) {
        slim[k] = db.scripts[k].state;
      }
    }
    try { memory.saveFact('fixer_trust_state', JSON.stringify(slim)); } catch (e) {}
    return db;
  }
  function record(name) {
    var key = String(name || 'unknown').slice(0, 64);
    var db = trustDb();
    if (!db.scripts[key]) {
      db.scripts[key] = {
        state: 'draft',
        successes: 0,
        failures: 0,
        consecutive_failures: 0,
        consecutive_successes: 0,
        last_success_at: '',
        last_failure_at: '',
        first_seen_at: now(),
        preconditions: [],
        expected_result: ''
      };
    }
    return { db: db, rec: db.scripts[key] };
  }

  function getTrust(scriptName) {
    var r = record(scriptName);
    saveTrust(r.db);
    return r.rec;
  }
  function setTrust(scriptName, state) {
    if (!STATES[state]) return false;
    var r = record(scriptName);
    r.rec.state = state;
    r.rec.consecutive_failures = 0;
    r.rec.consecutive_successes = 0;
    saveTrust(r.db);
    return true;
  }
  function reset(scriptName) {
    var r = record(scriptName);
    r.rec.state = 'draft';
    r.rec.successes = 0;
    r.rec.failures = 0;
    r.rec.consecutive_failures = 0;
    r.rec.consecutive_successes = 0;
    r.rec.last_failure_at = '';
    r.rec.last_success_at = '';
    saveTrust(r.db);
    return r.rec;
  }
  function list() {
    var db = trustDb(), out = {};
    for (var k in db.scripts) {
      if (Object.prototype.hasOwnProperty.call(db.scripts, k)) out[k] = db.scripts[k].state;
    }
    return out;
  }

  function log(event) {
    var db = readJson(LOG_KEY, null);
    var entries = (db && Array.isArray(db.entries)) ? db.entries : [];
    var entry = {
      timestamp: event.timestamp || now(),
      script: String(event.script || 'unknown').slice(0, 48),
      error: String(event.error || 'error').replace(/\s+/g, ' ').slice(0, 96),
      source: String(event.source || 'script_throw').slice(0, 32),
      action_taken: String(event.action_taken || event.action || 'logged').slice(0, 32),
      trust_before: String(event.trust_before || 'draft').slice(0, 16),
      trust_after: String(event.trust_after || event.trust_before || 'draft').slice(0, 16)
    };
    entries.push(entry);
    // Ring buffer: max 100 entries and <=15600 chars so SharedPreferences never truncates.
    while (entries.length > MAX_LOG) entries.shift();
    while (JSON.stringify({ entries: entries }).length > MAX_LOG_CHARS && entries.length > 1) {
      entries.shift();
    }
    writeJson(LOG_KEY, { version: VERSION, entries: entries });
    try { memory.saveFact('fixer_decision_log', JSON.stringify(entries.slice(-10))); } catch (e) {}
    return entry;
  }
  function logCount() {
    var db = readJson(LOG_KEY, null);
    return (db && Array.isArray(db.entries)) ? db.entries.length : 0;
  }
  function recent(n) {
    var db = readJson(LOG_KEY, null);
    var entries = (db && Array.isArray(db.entries)) ? db.entries : [];
    return entries.slice(-Math.max(1, Math.min(MAX_LOG, Number(n) || 5)));
  }
  function clearLog() {
    writeJson(LOG_KEY, { version: VERSION, entries: [] });
    try { memory.saveFact('fixer_decision_log', '[]'); } catch (e) {}
    return true;
  }

  /** Queue an escalation request for DOJ-AI; offline v1.4.0 makes zero cloud calls here. */
  function escalate(event) {
    var queue = readJson(ESCALATION_KEY, []);
    if (!Array.isArray(queue)) queue = [];
    queue.push({
      script: String(event.script || 'unknown').slice(0, 48),
      error: String(event.error || 'error').slice(0, 120),
      source: String(event.source || 'script_throw').slice(0, 32),
      target: 'DOJ-AI',
      at: event.at || now()
    });
    while (queue.length > MAX_ESCALATIONS) queue.shift();
    writeJson(ESCALATION_KEY, queue);
    return queue[queue.length - 1];
  }

  /** Non-blocking native session stop (agent.stopSession posts to main without waiting). */
  function stopSession() {
    try { return agent.stopSession() === true; } catch (e) { return false; }
  }

  /** Trust demotion decision; callers own failure counter increments. */
  function action(rec) {
    var cf = rec.consecutive_failures, s = rec.state;
    if (cf >= 3) return 'stop_and_escalate';
    if (cf >= 2) {
      if (s === 'trusted') { rec.state = 'broken'; return 'demoted_to_broken'; }
      if (s === 'verified') { rec.state = 'draft'; return 'demoted_to_draft'; }
      if (s === 'draft') { rec.state = 'broken'; return 'demoted_to_broken'; }
      return 'escalated';
    }
    return 'logged';
  }

  function onFailure(scriptName, error, source, mode, meta) {
    var r = record(scriptName);
    var before = r.rec.state;
    r.rec.failures++;
    r.rec.consecutive_failures++;
    r.rec.consecutive_successes = 0;
    r.rec.last_failure_at = now();
    if (meta && meta.preconditions && meta.preconditions.length) r.rec.preconditions = meta.preconditions.slice();
    if (meta && meta.expected_result) r.rec.expected_result = String(meta.expected_result);
    var act = action(r.rec);
    var breaker = false, stopped = false;
    if (act === 'stop_and_escalate') {
      breaker = true;
      stopped = stopSession();
      escalate({ script: scriptName, error: error, source: source, at: now() });
    } else if (act === 'escalated') {
      escalate({ script: scriptName, error: error, source: source, at: now() });
    }
    saveTrust(r.db);
    log({ timestamp: now(), script: scriptName, error: error, source: source,
          action_taken: act, trust_before: before, trust_after: r.rec.state });
    try { memory.saveFact('fixer_breaker_notice', breaker
      ? 'FIXER: ' + scriptName + ' broken — 3 strikes, session stopped'
      : ''); } catch (e) {}
    return { action: act, breaker_fired: breaker, session_stopped: stopped,
             trust_before: before, state: r.rec.state,
             consecutive_failures: r.rec.consecutive_failures };
  }

  function onSuccess(scriptName, mode, meta) {
    var r = record(scriptName);
    var before = r.rec.state;
    r.rec.successes++;
    r.rec.consecutive_failures = 0;
    r.rec.consecutive_successes++;
    r.rec.last_success_at = now();
    if (meta && meta.preconditions && meta.preconditions.length) r.rec.preconditions = meta.preconditions.slice();
    if (meta && meta.expected_result) r.rec.expected_result = String(meta.expected_result);
    var act = 'logged';
    // Preview gate: draft -> verified via demo/Preview only (zero touches).
    if (r.rec.state === 'draft' && mode === 'preview') {
      r.rec.state = 'verified';
      act = 'promoted_to_verified';
    }
    // 3+ consecutive live successes -> trusted (screen-diff upgrade queued for v0.3.3).
    else if (r.rec.state === 'verified' && mode === 'live' && r.rec.consecutive_successes >= 3) {
      r.rec.state = 'trusted';
      act = 'promoted_to_trusted';
    }
    saveTrust(r.db);
    return { action: act, trust_before: before, state: r.rec.state,
             successes: r.rec.successes, consecutive_successes: r.rec.consecutive_successes };
  }

  /** Error-only entry point. Never called on the happy path. */
  function trigger(event) {
    event = event || {};
    return onFailure(event.script || 'unknown', event.error || 'error',
      event.source || 'script_throw', event.mode, event.meta);
  }

  return {
    VERSION: VERSION,
    TRUST_KEY: TRUST_KEY,
    LOG_KEY: LOG_KEY,
    MAX_LOG: MAX_LOG,
    trigger: trigger,
    log: log,
    logCount: logCount,
    recent: recent,
    clearLog: clearLog,
    action: action,
    escalate: escalate,
    onSuccess: onSuccess,
    onFailure: onFailure,
    getTrust: getTrust,
    setTrust: setTrust,
    reset: reset,
    list: list,
    errText: errText
  };
})();
