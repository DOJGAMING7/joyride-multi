// F1-F10 simultaneous cursors, zero-travel spawn and capture-visible overlay canvas.
// All coordinates use the 0..1000 grid. Up to 10 concurrent StrokeDescriptions.
function multiTouch(strokes) {
  if (!strokes || strokes.length > 10) return false;
  return agent.multiTouch(JSON.stringify({ strokes: strokes }));
}
function fingerDown(id, x, y, hold) {
  return multiTouch([{ id: id, x: x, y: y, phase: 'down', hold: hold !== false, duration: 60 }]);
}
function fingerMove(id, x, y, duration) {
  return multiTouch([{ id: id, x: x, y: y, phase: 'down', hold: true, duration: duration || 120 }]);
}
function fingerUp(id, x, y) {
  return multiTouch([{ id: id, x: x, y: y, phase: 'up', duration: 20 }]);
}
function multiTap(points) {
  var strokes = [];
  for (var i = 0; i < points.length && i < 10; i++) {
    strokes.push({ id: i + 1, x: points[i].x, y: points[i].y, duration: 60 });
  }
  return multiTouch(strokes);
}
function parallelDrag(strokes) { return multiTouch(strokes); }
function aimLine(x1, y1, x2, y2, color) {
  return overlay.drawLine(x1, y1, x2, y2, color || '#00c8ff', 3);
}
function aimCircle(x, y, r, color) {
  return overlay.drawCircle(x, y, r, color || '#00c8ff', false);
}
function tapRipple(x, y, color) { return overlay.animateRipple(x, y, color || '#00c8ff'); }
function clearCanvas() { return overlay.clear(); }
function touchLock(on) { return overlay.setTouchLock(!!on); }
function thinking(on) { return overlay.setThinking(!!on); }
