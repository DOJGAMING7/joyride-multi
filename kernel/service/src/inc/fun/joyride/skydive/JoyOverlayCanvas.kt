package inc.`fun`.joyride.skydive

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.os.SystemClock
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Transparent, pass-through Canvas layer inside SkydiveOverlays.
 * Because it is a TYPE_ACCESSIBILITY_OVERLAY window, MediaProjection captures
 * every line, ripple, F1-F10 indicator and pulsing border in the live stream.
 */
internal class JoyOverlayCanvas(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shapes = ArrayList<Shape>()
    private var enabled = true
    private var animations = true
    private var captureW = 0
    private var captureH = 0
    private var thinking = false

    private abstract class Shape(val born: Long, val duration: Long) {
        abstract fun draw(canvas: Canvas, paint: Paint, now: Long)
    }

    private class Line(val x1: Float, val y1: Float, val x2: Float, val y2: Float,
                       val color: Int, val width: Float, born: Long) : Shape(born, 0) {
        override fun draw(canvas: Canvas, paint: Paint, now: Long) {
            paint.color = color
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = width
            paint.alpha = 255
            canvas.drawLine(x1, y1, x2, y2, paint)
        }
    }

    private class Circle(val x: Float, val y: Float, val r: Float, val color: Int,
                         val fill: Boolean, born: Long) : Shape(born, 0) {
        override fun draw(canvas: Canvas, paint: Paint, now: Long) {
            paint.color = color
            paint.style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.alpha = 255
            canvas.drawCircle(x, y, r, paint)
        }
    }

    /** Batch arrow with head; coordinates are norm 0..1000 mapped to the capture size. */
    private class Arrow(val x1: Float, val y1: Float, val x2: Float, val y2: Float,
                        val color: Int, val width: Float, born: Long, ttl: Long) : Shape(born, ttl) {
        override fun draw(canvas: Canvas, paint: Paint, now: Long) {
            paint.color = color
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = width
            paint.alpha = 255
            canvas.drawLine(x1, y1, x2, y2, paint)
            val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
            val head = 24f
            for (offset in listOf(-0.48, 0.48)) {
                canvas.drawLine(x2, y2,
                    (x2 - head * cos(angle + offset)).toFloat(),
                    (y2 - head * sin(angle + offset)).toFloat(), paint)
            }
            paint.style = Paint.Style.FILL
            canvas.drawCircle(x2, y2, width * 0.9f, paint)
        }
    }

    private class Ripple(val x: Float, val y: Float, val color: Int, born: Long) : Shape(born, 480) {
        override fun draw(canvas: Canvas, paint: Paint, now: Long) {
            val t = ((now - born).coerceAtLeast(0)).toFloat() / duration
            paint.color = color
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f * (1f - t) + 1f
            paint.alpha = (255 * (1f - t)).toInt().coerceIn(0, 255)
            canvas.drawCircle(x, y, 12f + 90f * t, paint)
        }
    }

    private class Finger(val id: Int, val x: Float, val y: Float, born: Long) : Shape(born, 4_000) {
        override fun draw(canvas: Canvas, paint: Paint, now: Long) {
            val age = now - born
            paint.style = Paint.Style.FILL
            paint.color = 0xff1b1b20.toInt()
            paint.alpha = 220
            canvas.drawCircle(x, y, 18f, paint)
            paint.color = 0xff00c8ff.toInt()
            paint.alpha = 255
            paint.strokeWidth = 2f
            paint.style = Paint.Style.STROKE
            canvas.drawCircle(x, y, 18f, paint)
            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 15f
            paint.color = Color.WHITE
            canvas.drawText("F$id", x, y + 5f, paint)
        }
    }

    init {
        setWillNotDraw(false)
    }

    fun setCaptureSize(w: Int, h: Int) {
        captureW = w
        captureH = h
    }

    fun setDrawEnabled(on: Boolean) {
        enabled = on
        if (!on) clear()
        invalidate()
    }

    fun setAnimations(on: Boolean) {
        animations = on
        invalidate()
    }

    fun setThinking(on: Boolean) {
        thinking = on
        invalidate()
    }

    fun clear() {
        shapes.clear()
        thinking = false
        invalidate()
    }

    /** Capture size is 540 on the short edge (SkydiveVideo.captureSize); never
     *  clamp it up to 1000 or normalized 0..1000 coordinates are doubled on X. */
    private fun scaleW() = captureW.coerceAtLeast(1)
    private fun scaleH() = captureH.coerceAtLeast(1)

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, colorName: String, width: Float = 3f) {
        if (!enabled) return
        val w = scaleW()
        val h = scaleH()
        shapes.add(Line(x1 * w / 1000f, y1 * h / 1000f, x2 * w / 1000f, y2 * h / 1000f,
            parseColor(colorName), width, SystemClock.uptimeMillis()))
        trim()
        invalidate()
    }

    fun circle(x: Float, y: Float, r: Float, colorName: String, fill: Boolean) {
        if (!enabled) return
        val w = scaleW()
        val h = scaleH()
        shapes.add(Circle(x * w / 1000f, y * h / 1000f, r * w / 1000f,
            parseColor(colorName), fill, SystemClock.uptimeMillis()))
        trim()
        invalidate()
    }

    fun ripple(x: Float, y: Float, colorName: String) {
        if (!enabled || !animations) return
        val w = scaleW()
        val h = scaleH()
        shapes.add(Ripple(x * w / 1000f, y * h / 1000f, parseColor(colorName), SystemClock.uptimeMillis()))
        trim()
        postInvalidateOnAnimation()
    }

    fun finger(id: Int, x: Float, y: Float) {
        if (!enabled) return
        val w = scaleW()
        val h = scaleH()
        shapes.add(Finger(id.coerceIn(1, 10), x * w / 1000f, y * h / 1000f, SystemClock.uptimeMillis()))
        trim()
        invalidate()
    }

    /** One-tap live draw proof: cyan + magenta crosshair, center circle and ripple. */
    fun selfTest(): String {
        if (!enabled) {
            setDrawEnabled(true)
        }
        clear()
        // Standalone test overlays have no capture size yet; use the viewport so 0..1000
        // maps once to the visible screen instead of raw pixels.
        if (captureW <= 0 || captureH <= 0) {
            val metrics = resources.displayMetrics
            setCaptureSize(if (width > 0) width else metrics.widthPixels,
                if (height > 0) height else metrics.heightPixels)
        }
        line(180f, 300f, 820f, 300f, "#00e5ff", 6f)
        line(500f, 200f, 500f, 780f, "#ff00aa", 6f)
        line(220f, 740f, 780f, 740f, "#76ff03", 5f)
        circle(500f, 500f, 110f, "#00e5ff", false)
        circle(500f, 500f, 46f, "#ffd600", false)
        ripple(500f, 500f, "#ff00aa")
        return "Canvas test drawn (${shapes.size} shapes, capture ${captureW}x${captureH}, view ${width}x${height})"
    }

    fun diagnostics(): String =
        "Canvas ${if (enabled) "ON" else "OFF"} · shapes=${shapes.size} · capture=${captureW}x${captureH}" +
            " · view=${width}x${height} · attached=$isAttachedToWindow"

    /** Batch draw up to 10 arrows in one invalidate; only returns true if enabled and drawn. */
    fun fromArrows(arrows: JSONArray?, width: Int, height: Int): Boolean {
        if (!enabled || arrows == null || arrows.length() == 0) return false
        setCaptureSize(width, height)
        val w = scaleW()
        val h = scaleH()
        val count = minOf(arrows.length(), 10)
        var drawn = 0
        for (i in 0 until count) {
            val a = arrows.optJSONObject(i) ?: continue
            val x1 = a.optDouble("from_x", a.optDouble("x1", 0.0)).toFloat()
            val y1 = a.optDouble("from_y", a.optDouble("y1", 0.0)).toFloat()
            val x2 = a.optDouble("to_x", a.optDouble("x2", 0.0)).toFloat()
            val y2 = a.optDouble("to_y", a.optDouble("y2", 0.0)).toFloat()
            val color = parseColor(a.optString("color", "#00e5ff"))
            val stroke = a.optDouble("width", 7.0).toFloat().coerceIn(1f, 16f)
            val ttl = a.optLong("ttl_ms", 4_000L).coerceIn(500L, 15_000L)
            shapes.add(Arrow(x1 * w / 1000f, y1 * h / 1000f, x2 * w / 1000f, y2 * h / 1000f,
                color, stroke, SystemClock.uptimeMillis(), ttl))
            drawn++
        }
        if (drawn == 0) return false
        trim()
        invalidate()
        return true
    }

    /** Returns true only when a real paint/clear happened (native draw truthfulness). */
    fun from(params: JSONObject, width: Int, height: Int): Boolean {
        setCaptureSize(width, height)
        return when {
            params.optBoolean("clear") -> { clear(); true }
            params.has("x1") -> {
                if (!enabled) return@when false
                line(params.optDouble("x1", 0.0).toFloat(), params.optDouble("y1", 0.0).toFloat(),
                    params.optDouble("x2", 0.0).toFloat(), params.optDouble("y2", 0.0).toFloat(),
                    params.optString("color", "#00c8ff"), params.optDouble("width", 3.0).toFloat())
                true
            }
            params.has("r") -> {
                if (!enabled) return@when false
                circle(params.optDouble("x", 500.0).toFloat(), params.optDouble("y", 500.0).toFloat(),
                    params.optDouble("r", 20.0).toFloat(), params.optString("color", "#00c8ff"),
                    params.optBoolean("fill", false))
                true
            }
            params.has("x") && params.has("ripple") -> {
                if (!enabled || !animations) return@when false
                ripple(params.optDouble("x", 500.0).toFloat(),
                    params.optDouble("y", 500.0).toFloat(), params.optString("color", "#00c8ff"))
                true
            }
            params.has("id") -> {
                if (!enabled) return@when false
                finger(params.optInt("id", 1), params.optDouble("x", 500.0).toFloat(),
                    params.optDouble("y", 500.0).toFloat())
                true
            }
            params.has("enabled") || params.has("thinking") -> {
                setThinking(params.optBoolean("enabled", params.optBoolean("thinking", true)))
                true
            }
            else -> false
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        if (!enabled) return
        val now = SystemClock.uptimeMillis()
        shapes.removeAll { it.duration > 0 && now - it.born > it.duration }
        val sx = if (captureW > 0) width.toFloat() / captureW else 1f
        val sy = if (captureH > 0) height.toFloat() / captureH else 1f
        canvas.save()
        canvas.scale(sx, sy)
        for (shape in shapes) shape.draw(canvas, paint, now)
        canvas.restore()
        if (thinking && animations) {
            val pulse = (SystemClock.uptimeMillis() % 1400) / 1400f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 5f
            paint.color = 0xff00c8ff.toInt()
            paint.alpha = (70 + 150 * kotlin.math.sin(pulse * Math.PI)).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(4f, 4f, width - 4f, height - 4f, 24f, 24f, paint)
            postInvalidateOnAnimation()
        }
        if (shapes.any { it.duration > 0 }) postInvalidateOnAnimation()
    }

    private fun trim() {
        while (shapes.size > 120) shapes.removeAt(0)
    }

    private fun parseColor(name: String): Int = when (name.lowercase()) {
        "red" -> 0xffff383c.toInt()
        "green" -> 0xff34c759.toInt()
        "blue" -> 0xff0088ff.toInt()
        "cyan" -> 0xff00c0e8.toInt()
        "yellow" -> 0xffffcc00.toInt()
        "orange" -> 0xffff8d28.toInt()
        "purple" -> 0xffcb30e0.toInt()
        "pink" -> 0xffff2d55.toInt()
        "white" -> Color.WHITE
        "black" -> Color.BLACK
        else -> runCatching { Color.parseColor(name) }.getOrDefault(0xff00c8ff.toInt())
    }
}
