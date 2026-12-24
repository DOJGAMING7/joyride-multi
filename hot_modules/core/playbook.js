// Per-app self-learning playbooks backed by native SharedPreferences/JSON.
function pbLoad(pkg) {
  var raw = memory.getPlaybook(pkg);
  try { return JSON.parse(raw || '{}'); } catch (e) { return {}; }
}
function pbSave(pkg, obj) {
  return memory.savePlaybook(pkg, JSON.stringify(obj));
}
function pbRemember(pkg, rule) {
  var pb = pbLoad(pkg);
  var rules = pb.rules || [];
  if (rules.indexOf(rule) < 0) rules.push(rule);
  while (rules.length > 30) rules.shift();
  pb.rules = rules;
  return pbSave(pkg, pb);
}
function pbAnchor(pkg, name, x, y) {
  var pb = pbLoad(pkg);
  var anchors = pb.anchors || [];
  anchors.push(name + '@' + x + ',' + y);
  while (anchors.length > 40) anchors.shift();
  pb.anchors = anchors;
  return pbSave(pkg, pb);
}
function pbRecall(pkg) { return memory.recall(pkg); }
function factGet(key) { return memory.getFact(key); }
function factSet(key, value) { return memory.saveFact(key, value); }
