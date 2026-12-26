package inc.`fun`.joyride.skydive

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import inc.`fun`.joyride.agent.JoySettings
import org.json.JSONObject

/** A continued stroke keeps one Android pointer down across separate commands. Main thread only. */
internal class SkydiveGesture(private val ax: SkydiveWindows, private val screen: Rect,
    private val overlay: SkydiveOverlays, private val holdLimitMs: Long) {
    private val main = Handler(Looper.getMainLooper())
    private var held: Touch? = null
    private var lastId = 0L
    private val fingers = mutableMapOf<Int, StrokeDescription>()

    private inner class Touch(val id: Long, var x: Float, var y: Float) {
        var stroke = StrokeDescription(at(x, y), 0, 16, true)
        var pending = false
        var cancelled = false
        val expiry = Runnable { if (held === this) cancel() }

        fun send(done: (Boolean) -> Unit) {
            pending = true
            dispatch(stroke) { ok ->
                pending = false
                if (!ok) clear()
                if (cancelled && ok) release {}
                done(ok && !cancelled)
            }
        }

        fun clear() {
            main.removeCallbacks(expiry)
            if (held === this) held = null
        }

        fun release(done: (Boolean) -> Unit) {
            clear()
            // Only continue the original pointer. Never retry a failed release as a new tap.
            dispatch(stroke.continueStroke(at(x, y), 0, 1, false), done)
        }
    }

    /** F1-F10: up to 10 simultaneous strokes. Coordinates are 0..1000 normalized grid. */
    fun multiTouch(p: JSONObject, done: (Boolean) -> Unit) {
        val strokes = p.optJSONArray("strokes") ?: return reject("multiTouch: missing strokes array", done)
        val count = minOf(strokes.length(), 10)
        if (count == 0) return reject("multiTouch: empty strokes array", done)
        if (!ax.canPerformGestures()) return reject("Accessibility canPerformGestures=false (enable gesture access)", done)
        val sx = screen.width() / 1000f
        val sy = screen.height() / 1000f
        val builder = GestureDescription.Builder()
        var added = 0
        for (i in 0 until count) {
            val s = strokes.optJSONObject(i) ?: continue
            val id = s.optInt("id", i + 1).coerceIn(1, 10)
            val x = s.optDouble("x", 500.0).toFloat() * sx
            val y = s.optDouble("y", 500.0).toFloat() * sy
            if (!screen.contains(x.toInt(), y.toInt())) {
                recordFailure("F$id outside screen bounds ($x,$y)")
                continue
            }
            val phase = s.optString("phase", "down")
            if (phase == "up") {
                val heldStroke = fingers.remove(id)
                if (heldStroke != null) {
                    runCatching { builder.addStroke(heldStroke.continueStroke(at(x, y), 0, 16, false)) }
                    added++
                }
                continue
            }
            val toX = if (s.has("to_x")) s.optDouble("to_x", 500.0).toFloat() * sx else x
            val toY = if (s.has("to_y")) s.optDouble("to_y", 500.0).toFloat() * sy else y
            val path = if (toX == x && toY == y) at(x, y) else at(x, y).apply { lineTo(toX, toY) }
            val duration = s.optLong("duration", 90L).coerceIn(16L, 2_000L)
            val delay = s.optLong("delay", 0L).coerceIn(0L, 300L)
            val hold = s.optBoolean("hold", false)
            val stroke = runCatching { StrokeDescription(path, delay, duration, hold) }.getOrElse {
                recordFailure("F$id stroke failed: ${it.message}")
                continue
            }
            if (hold) fingers[id] = stroke
            // Zero-travel spawn: a fresh stroke at the target teleports the cursor there.
            if (s.optBoolean("spawn", true)) overlay.canvasLayer().finger(id,
                s.optDouble("x", 500.0).toFloat(), s.optDouble("y", 500.0).toFloat())
            overlay.point(x, y, true, 120)
            runCatching { builder.addStroke(stroke) }.onFailure {
                recordFailure("F$id addStroke failed: ${it.message}")
                continue
            }
            added++
        }
        if (added == 0 && fingers.isEmpty()) return reject("multiTouch: no valid strokes built", done)
        dispatch(builder.build(), done)
    }

    private data class FingerPoint(val id: Int, val x: Float, val y: Float)

    /** Full-screen spread F1-F10 proof: 2 rows of 5 at x=100/300/500/700/900, y=350/650.
     *  Two overlapping staggered waves of 5 (Android devices often cap concurrent pointers
     *  at 5); failures are recorded in last_touch_error for honest diagnostics. */
    fun testTenFinger(onResult: (String) -> Unit) {
        val points = listOf(
            FingerPoint(1, 100f, 350f), FingerPoint(2, 300f, 350f), FingerPoint(3, 500f, 350f),
            FingerPoint(4, 700f, 350f), FingerPoint(5, 900f, 350f),
            FingerPoint(6, 100f, 650f), FingerPoint(7, 300f, 650f), FingerPoint(8, 500f, 650f),
            FingerPoint(9, 700f, 650f), FingerPoint(10, 900f, 650f)
        )
        for (p in points) {
            overlay.canvasLayer().finger(p.id, p.x, p.y)
            overlay.canvasLayer().ripple(p.x, p.y, "#00e5ff")
        }
        val sx = screen.width() / 1000f
        val sy = screen.height() / 1000f
        if (!ax.canPerformGestures()) {
            val reason = "Test F1-F10 failed: canPerformGestures=false"
            recordFailure(reason)
            return onResult(reason)
        }
        sendWave(points.take(5), sx, sy, 0L) { first ->
            main.postDelayed({
                sendWave(points.drop(5), sx, sy, 220L) { second ->
                    val ok = first && second
                    val message = if (ok) "F1-F10 touch test dispatched OK (2 waves x 5 fingers)"
                    else "F1-F10 touch test failed — see last_touch_error fact"
                    JoySettings(ax).saveFact("last_touch_test", message)
                    onResult(message)
                }
            }, 260)
        }
    }

    private fun sendWave(points: List<FingerPoint>,
                         sx: Float, sy: Float, delay: Long, done: (Boolean) -> Unit) {
        val builder = GestureDescription.Builder()
        for ((id, x, y) in points) {
            val px = x * sx
            val py = y * sy
            val path = at(px, py).apply { lineTo(px + 20f * sx, py + 10f * sy) }
            builder.addStroke(StrokeDescription(path, delay, 220L, false))
        }
        dispatch(builder.build(), done)
    }

    fun cancel(id: Long? = null) {
        // A cancel may arrive before its down, or after a later gesture has begun.
        if (id != null) {
            if (id < lastId) return
            lastId = id
        }
        releaseFingers()
        val touch = held ?: return
        if (touch.cancelled) return
        touch.cancelled = true
        main.removeCallbacks(touch.expiry)
        if (!touch.pending) touch.release {}
    }

    private fun at(x: Float, y: Float) = Path().apply { moveTo(x, y) }

    fun apply(method: String, p: JSONObject, width: Int, height: Int, done: (Boolean) -> Unit) {
        val sx = screen.width().toFloat() / width
        val sy = screen.height().toFloat() / height
        val x = p.optInt("x", p.optInt("from_x", -1)) * sx
        val y = p.optInt("y", p.optInt("from_y", -1)) * sy
        if (!screen.contains(x.toInt(), y.toInt())) return done(false)
        val phase = p.optString("phase")
        val id = p.optLong("gesture_id", -1)
        val touch = held
        if (touch != null && (touch.pending || touch.cancelled || method != "drag" ||
                id != touch.id || id <= 0 || (phase != "move" && phase != "up"))) return done(false)
        if (phase == "down" && id <= lastId) return done(false)
        overlay.point(x, y, method == "click" || phase == "down" || (method == "drag" && phase.isEmpty()))
        when (method) {
            "skydive_cursor" -> done(true)
            "click" -> dispatch(StrokeDescription(at(x, y), 0,
                if (p.optString("mouse_button") == "right") 600 else 45), done)
            "drag" -> when (phase) {
                "down" -> {
                    lastId = id
                    val next = Touch(id, x, y)
                    held = next
                    main.postDelayed(next.expiry, holdLimitMs)
                    next.send(done)
                }
                "move" -> {
                    if (touch == null) return done(false)
                    // Android rejects an empty continuation. Keep the existing pointer instead.
                    if (x == touch.x && y == touch.y) return done(true)
                    val path = at(touch.x, touch.y).apply { lineTo(x, y) }
                    touch.stroke = touch.stroke.continueStroke(path, 0, 32, true)
                    touch.x = x
                    touch.y = y
                    touch.send(done)
                }
                "up" -> if (touch != null && touch.x == x && touch.y == y) touch.release(done) else done(false)
                "" -> {
                    val endX = p.getInt("to_x") * sx
                    val endY = p.getInt("to_y") * sy
                    val path = at(x, y).apply { lineTo(endX, endY) }
                    overlay.point(endX, endY, false, 200)
                    dispatch(StrokeDescription(path, 0, 200), done)
                }
                else -> done(false)
            }
            else -> done(false)
        }
    }

    private fun reject(reason: String, done: (Boolean) -> Unit) {
        recordFailure(reason)
        done(false)
    }

    private fun recordFailure(reason: String) {
        Log.w("Joyride", "Touch error: $reason")
        JoySettings(ax).saveFact("last_touch_error", reason.take(400))
        Toast.makeText(ax, "Joy touch: $reason", Toast.LENGTH_SHORT).show()
    }

    private fun dispatch(gestureDescription: GestureDescription, done: (Boolean) -> Unit) {
        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(description: GestureDescription) = done(true)
            override fun onCancelled(description: GestureDescription) {
                recordFailure("Gesture cancelled (${description.strokeCount} strokes) — target window may reject multi-touch")
                done(false)
            }
        }
        val accepted = try { ax.dispatchGesture(gestureDescription, callback, main) }
        catch (e: RuntimeException) {
            recordFailure("dispatchGesture exception: ${e.message ?: e.javaClass.simpleName}")
            false
        }
        if (!accepted) {
            recordFailure("dispatchGesture rejected (${gestureDescription.strokeCount} strokes, canPerformGestures=${ax.canPerformGestures()})")
            done(false)
        }
    }

    private fun releaseFingers() {
        if (fingers.isEmpty()) return
        val builder = GestureDescription.Builder()
        var added = 0
        for ((_, stroke) in fingers) {
            runCatching {
                builder.addStroke(stroke.continueStroke(at(screen.width() / 2f, screen.height() / 2f), 0, 1, false))
                added++
            }
        }
        fingers.clear()
        if (added > 0)
            try { ax.dispatchGesture(builder.build(), null, main) } catch (_: RuntimeException) {}
    }

    private fun dispatch(stroke: StrokeDescription, done: (Boolean) -> Unit) {
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(description: GestureDescription) = done(true)
            override fun onCancelled(description: GestureDescription) {
                recordFailure("Single touch cancelled — target window rejected gesture")
                done(false)
            }
        }
        val accepted = try { ax.dispatchGesture(gesture, callback, main) }
        catch (e: RuntimeException) {
            recordFailure("Touch dispatch exception: ${e.message ?: e.javaClass.simpleName}")
            false
        }
        if (!accepted) {
            recordFailure("Touch dispatch rejected (canPerformGestures=${ax.canPerformGestures()})")
            done(false)
        }
    }
}
