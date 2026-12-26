package inc.`fun`.joyride.art

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import inc.`fun`.joyride.agent.JoySettings
import inc.`fun`.joyride.agent.MiniBotBridge
import org.json.JSONArray
import org.json.JSONObject

/** Screen 2 — Preview UI + trust gate: draft scripts draw arrows with ZERO touches. */
class PreviewActivity : Activity() {
    private lateinit var output: TextView
    private lateinit var trust: TextView
    private lateinit var settings: JoySettings

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        settings = JoySettings(this)
        trust = screenText(loadTrust(), 13f, D.MUTED, mono = true).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(D.ELEVATED)
                setStroke(1, D.DIVIDER)
            }
        }
        output = screenText("Preview gate ready: draws vectors only, zero touches.", 13f, D.TEXT, mono = true)
            .apply {
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(D.ELEVATED)
                    setStroke(1, D.DIVIDER)
                }
            }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(screenButton("Run Preview", true) { runJs("JoyScriptRunner.run('chess_prediction', {}, {mode:'preview'})") },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(screenButton("Show Preview Arrows", false) { drawPreviewArrows() },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(screenButton("Trust List", false) { runJs("JoyMiniBot.handle('trust list')") },
                WRAP_CONTENT, WRAP_CONTENT)
        }
        val secondRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(screenButton("Trust Status", false) { runJs("JoyMiniBot.handle('trust status chess_prediction')") },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(screenButton("Reset Trust", false) { runJs("JoyMiniBot.handle('trust reset chess_prediction')") },
                WRAP_CONTENT, WRAP_CONTENT)
        }
        setContentView(screenRoot("Preview", ::finish) {
            addView(screenCard {
                addView(screenText("Trust state (workspace/_global/trust.json)", 14f, D.MUTED),
                    MATCH_PARENT, WRAP_CONTENT)
                addView(trust, MATCH_PARENT, WRAP_CONTENT)
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(screenCard {
                addView(screenText("Preview gate · 0 touches", 14f, D.MUTED),
                    MATCH_PARENT, WRAP_CONTENT)
                addView(actions, MATCH_PARENT, WRAP_CONTENT)
                addView(secondRow, MATCH_PARENT, WRAP_CONTENT)
                addView(output, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                    .apply { topMargin = dp(10) })
            }, MATCH_PARENT, WRAP_CONTENT)
        })
    }

    private fun loadTrust(): String {
        val raw = settings.getFact("workspace._global.trust.json")
        return runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            val lines = ArrayList<String>()
            while (keys.hasNext()) {
                val key = keys.next()
                val state = obj.optJSONObject(key)?.optString("state", "?") ?: "?"
                lines.add("$key: $state")
            }
            if (lines.isEmpty()) "No scripts in trust.json yet (all draft)." else lines.joinToString("\n")
        }.getOrDefault("No trust state yet (all draft).")
    }

    private fun runJs(expr: String) {
        output.text = "Running…"
        MiniBotBridge.evaluateAsync("JSON.stringify($expr)", "preview_ui.js") { result ->
            output.text = result.take(4000)
            trust.text = loadTrust()
        }
    }

    private fun drawPreviewArrows() {
        val batch = JSONArray()
        val specs = listOf(
            PreviewArrow(300f, 300f, 500f, 400f, "#34c759"),
            PreviewArrow(400f, 400f, 600f, 500f, "#ffd600"),
            PreviewArrow(500f, 300f, 700f, 500f, "#ff5252")
        )
        for (s in specs) {
            batch.put(JSONObject().put("from_x", s.x1).put("from_y", s.y1)
                .put("to_x", s.x2).put("to_y", s.y2).put("color", s.color)
                .put("width", 7).put("ttl_ms", 10_000))
        }
        runJs("({drawn: overlay.drawArrows(${JSONObject.quote(batch.toString())})})")
    }

    private data class PreviewArrow(val x1: Float, val y1: Float, val x2: Float,
                                    val y2: Float, val color: String)
}
