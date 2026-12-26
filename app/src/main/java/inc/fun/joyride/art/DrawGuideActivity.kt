package inc.`fun`.joyride.art

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import inc.`fun`.joyride.agent.JoySettings
import inc.`fun`.joyride.agent.MiniBotBridge
import inc.`fun`.joyride.skydive.SkydiveWindows
import org.json.JSONArray
import org.json.JSONObject

/** Screen 1 — ✏️ Draw Guide finger teaching into Touch Memory (Learn Mode opt-in). */
class DrawGuideActivity : Activity() {
    private data class Stroke(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val color: Int)

    private inner class GuideCanvas(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 6f; strokeCap = Paint.Cap.ROUND }
        val strokes = ArrayList<Stroke>()
        private var startX = 0f
        private var startY = 0f
        var onStroke: ((Stroke) -> Unit)? = null

        init { setWillNotDraw(false) }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val x = event.x.coerceIn(0f, width.toFloat().coerceAtLeast(1f))
            val y = event.y.coerceIn(0f, height.toFloat().coerceAtLeast(1f))
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { startX = x; startY = y; return true }
                MotionEvent.ACTION_UP -> {
                    val s = Stroke(startX, startY, x, y, D.PRIMARY)
                    strokes.add(s)
                    if (strokes.size > 60) strokes.removeAt(0)
                    onStroke?.invoke(s)
                    invalidate()
                    return true
                }
            }
            return true
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(D.OVERLAY)
            for (s in strokes) {
                paint.color = s.color
                canvas.drawLine(s.x1, s.y1, s.x2, s.y2, paint)
                canvas.drawCircle(s.x2, s.y2, 10f, paint)
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val settings = JoySettings(this)
        val canvas = GuideCanvas(this)
        val status = screenText("Learn Mode OFF — strokes preview only. Enable Learn to save Touch Memory.",
            12f, D.MUTED)
        val learn = Switch(this).apply {
            text = "Learn Mode (save to Touch Memory)"
            isChecked = settings.learnEnabled
            textSize = 14f
            setTextColor(D.TEXT)
            setOnCheckedChangeListener { _, on ->
                settings.learnEnabled = on
                status.text = if (on)
                    "Learn Mode ON — draw an arrow or tap; saved to DOJ-Workspace."
                else "Learn Mode OFF — strokes preview only. Enable Learn to save Touch Memory."
            }
        }
        val replay = screenButton("Replay Arrows (0 touches)", true) {
            val batch = JSONArray()
            canvas.strokes.takeLast(10).forEach { s ->
                batch.put(JSONObject()
                    .put("from_x", (s.x1 * 1000f / canvas.width.coerceAtLeast(1)).toDouble())
                    .put("from_y", (s.y1 * 1000f / canvas.height.coerceAtLeast(1)).toDouble())
                    .put("to_x", (s.x2 * 1000f / canvas.width.coerceAtLeast(1)).toDouble())
                    .put("to_y", (s.y2 * 1000f / canvas.height.coerceAtLeast(1)).toDouble())
                    .put("color", "#00e5ff").put("width", 7).put("ttl_ms", 8_000))
            }
            val code = "JSON.stringify({drawn: overlay.drawArrows(" +
                JSONObject.quote(batch.toString()) + ")})"
            MiniBotBridge.evaluateAsync(code, "draw_guide_replay.js") { result ->
                status.text = "Replay: $result"
            }
        }
        val clear = screenButton("Clear", false) { canvas.strokes.clear(); canvas.invalidate() }
        val done = screenButton("Done", false) { finish() }
        canvas.onStroke = { s ->
            if (settings.learnEnabled) {
                val w = canvas.width.coerceAtLeast(1)
                val h = canvas.height.coerceAtLeast(1)
                val x1 = (s.x1 * 1000f / w).toInt()
                val y1 = (s.y1 * 1000f / h).toInt()
                val x2 = (s.x2 * 1000f / w).toInt()
                val y2 = (s.y2 * 1000f / h).toInt()
                val pkg = runCatching { SkydiveWindows.instance?.target()?.app }.getOrNull() ?: "global"
                val isTap = kotlin.math.hypot((x2 - x1).toDouble(), (y2 - y1).toDouble()) < 12.0
                val fn = if (isTap) "recordTap" else "recordSwipe"
                val args = if (isTap)
                    "$fn(${JSONObject.quote(pkg)}, 'draw_guide', $x1, $y1, '', 'guide', {forceChanged:true,stateKey:'draw_guide'})"
                else
                    "$fn(${JSONObject.quote(pkg)}, 'draw_guide', $x1, $y1, $x2, $y2, '', 'guide', {forceChanged:true,stateKey:'draw_guide'})"
                val code = "JSON.stringify(typeof JoyPlaybook !== 'undefined' " +
                    "? JoyPlaybook.$args : {saved:false,reason:'engine_not_ready'})"
                MiniBotBridge.evaluateAsync(code, "draw_guide_save.js") { result ->
                    status.text = "Touch Memory: $result".take(240)
                    settings.saveFact("last_guide_stroke", result.take(480))
                }
            }
        }
        window.setDimAmount(0f)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(D.OVERLAY)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(12), dp(12), dp(12), dp(8))
                addView(learn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(done, WRAP_CONTENT, WRAP_CONTENT)
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(status.apply { setPadding(dp(12), 0, dp(12), dp(8)) },
                MATCH_PARENT, WRAP_CONTENT)
            addView(canvas, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(12))
                addView(replay, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
                addView(clear, WRAP_CONTENT, WRAP_CONTENT)
            }, MATCH_PARENT, WRAP_CONTENT)
            background = GradientDrawable().apply { setColor(D.OVERLAY) }
        }
        setContentView(root)
    }
}
