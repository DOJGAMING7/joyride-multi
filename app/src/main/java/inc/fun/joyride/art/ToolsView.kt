package inc.`fun`.joyride.art

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import inc.`fun`.joyride.R
import inc.`fun`.joyride.agent.HotEngine
import inc.`fun`.joyride.agent.JoySettings
import inc.`fun`.joyride.agent.MiniBotBridge
import inc.`fun`.joyride.skydive.NativeDiagnostics
import inc.`fun`.joyride.skydive.SkydiveForeground
import org.json.JSONArray
import org.json.JSONObject

/** Reads installed_tools from local memory and lists all active tools + quick test triggers. */
internal class ToolsView(context: Context, private val onBack: () -> Unit) : FrameLayout(context) {
    private val list: LinearLayout
    private val summary: TextView

    init {
        LayoutInflater.from(context).inflate(R.layout.tools_view, this, true)
        findViewById<Button>(R.id.tools_back).setOnClickListener { onBack() }
        summary = findViewById(R.id.tools_summary)
        list = findViewById(R.id.tools_list)
        findViewById<Button>(R.id.tools_refresh).setOnClickListener { refresh() }
        refresh()
    }

    fun refresh() {
        list.removeAllViews()
        val settings = JoySettings(context)
        val tools = parseTools(settings.getFact("installed_tools_json"), settings.getFact("installed_tools"))
        summary.text = if (tools.isEmpty())
            "No installed_tools fact yet — tap Restart Engine in Settings."
        else "${tools.size} registered tools · source: installed_tools"
        for (tool in tools) {
            list.addView(toolCard(tool))
        }
    }

    private fun parseTools(jsonText: String, plainText: String): List<JSONObject> {
        val arr = runCatching { JSONArray(jsonText) }.getOrNull()
        if (arr != null) return (0 until arr.length()).mapNotNull { runCatching { arr.getJSONObject(it) }.getOrNull() }
        if (plainText.isBlank()) return emptyList()
        return plainText.lineSequence().filter { it.startsWith("[") }.mapNotNull { line ->
            val name = line.substringAfter(']').trim().substringBefore(' ').substringBefore('—').trim()
            val version = line.substringAfter(" v", "").substringBefore(' ').trim()
            val desc = line.substringAfter(" — ", "")
            if (name.isEmpty()) null else JSONObject()
                .put("name", name).put("version", version).put("status", "ACTIVE").put("description", desc)
        }.toList()
    }

    private fun toolCard(tool: JSONObject): LinearLayout {
        val name = tool.optString("name", "Tool")
        val version = tool.optString("version", "?")
        val status = tool.optString("status", "ACTIVE")
        val desc = tool.optString("description", "")
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(12))
            background = GradientDrawable().apply {
                cornerRadius = context.dp(14).toFloat()
                setColor(0xff161618.toInt())
            }
            addView(context.label("$name  v$version  [$status]", 15, ink, 700).apply {
                gravity = Gravity.START
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(context.label(desc, 13, muted).apply {
                gravity = Gravity.START
                setPadding(0, context.dp(6), 0, 0)
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(context.pill("Quick Test", false) { quickTest(name) },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(8) })
        }
        return card.apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                bottomMargin = context.dp(10)
            }
        }
    }

    /** Always off main: QuickJS overlay.* calls post to main and would deadlock there. */
    private fun quickTest(name: String) {
        Toast.makeText(context, "$name Quick Test…", Toast.LENGTH_SHORT).show()
        Thread({
            val result = when (name) {
                "MultiCursorTool", "TouchShieldTool" -> {
                    NativeDiagnostics.testTenFinger { msg ->
                        Toast.makeText(context, msg.take(140), Toast.LENGTH_SHORT).show()
                    }
                    "F1–F10 staggered touch test started…"
                }
                "DrawLinesTool" -> NativeDiagnostics.testDrawLines()
                "MiniBotRouter" -> MiniBotBridge.localReply("show lines")
                    ?: "MiniBot router unavailable — Restart Engine."
                "PoolAimCoPilot" -> runCatching {
                    val json = HotEngine.evaluate("JSON.stringify(PoolCoPilot.demo())", "tool_test.js")
                    if (json.startsWith("JS error:")) "Engine error — $json"
                    else {
                        // Native batch proof draws real aim vectors without main-thread deadlock.
                        val drawn = runCatching { HotEngine.evaluate("JSON.stringify(overlay.drawArrows(" +
                            JSONObject.quote(poolArrowBatch()) + "))", "pool_batch.js") }
                            .getOrDefault("false")
                        if (!drawn.contains("true")) NativeDiagnostics.testDrawLines()
                        json.take(160)
                    }
                }.getOrDefault("QuickJS engine not started")
                "ChessCoPilot" -> runCatching {
                    val json = HotEngine.evaluate("JSON.stringify(ChessCoPilot.demo())", "tool_test.js")
                    if (json.startsWith("JS error:")) "Engine error — $json"
                    else {
                        // v1.4.0 demo() saved planned_arrows; paint them in one native batch.
                        if (!MiniBotBridge.paintChessDemoArrows(context)) NativeDiagnostics.testDrawLines()
                        json.take(160)
                    }
                }.getOrDefault("QuickJS engine not started")
                else -> runCatching {
                    val json = HotEngine.evaluate("JoyTools.status(${JSONObject.quote(name)})", "tool_test.js")
                    if (json.startsWith("JS error:")) "Engine error — $json" else json
                }.getOrDefault("QuickJS engine not started")
            }
            post {
                Toast.makeText(context, result.take(160), Toast.LENGTH_LONG).show()
            }
        }, "Joyride-quick-test").start()
    }

    private fun poolArrowBatch(): String {
        val arrows = JSONArray()
        arrows.put(JSONObject().put("from_x", 500).put("from_y", 760).put("to_x", 500)
            .put("to_y", 420).put("color", "#00e5ff").put("width", 7).put("ttl_ms", 6_000))
        arrows.put(JSONObject().put("from_x", 500).put("from_y", 420).put("to_x", 720)
            .put("to_y", 240).put("color", "#34c759").put("width", 7).put("ttl_ms", 6_000))
        arrows.put(JSONObject().put("from_x", 500).put("from_y", 760).put("to_x", 500)
            .put("to_y", 890).put("color", "#ffd600").put("width", 6).put("ttl_ms", 6_000))
        return arrows.toString()
    }
}
