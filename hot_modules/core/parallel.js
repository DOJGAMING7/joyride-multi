// Vision, parallel text-only sub-agents, and dependency-free web lookup.
async function visionAsk(prompt) {
  return await llm.callVision(prompt);
}
async function parallelReason(question, angles) {
  var prompts = [];
  for (var i = 0; i < angles.length; i++) {
    prompts.push(question + '\nAngle ' + (i + 1) + ': ' + angles[i]);
  }
  var raw = await llm.callTextParallel(prompts);
  try { return JSON.parse(raw); } catch (e) { return [raw]; }
}
async function webLookup(query) {
  return await net.webSearch(query);
}
function launchTask(text) {
  return agent.launch(text);
}
