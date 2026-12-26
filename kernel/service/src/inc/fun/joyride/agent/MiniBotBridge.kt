package inc.`fun`.joyride.agent

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject

/**
 * Session-INACTIVE-safe local command router. QuickJS evaluation is guarded against
 * Android's main thread by HotEngine, returns null only when JoyMiniBot has no answer,
 * and records bounded error facts so a failed local command can never silently become
 * a cloud AI task.
 */
internal object MiniBotBridge {
    private val main = Handler(Looper.getMainLooper())

    fun localReply(text: String): String? {
        if (text.isBlank()) return null
        val quoted = JSONObject.quote(text.trim())
        val code = "JSON.stringify({reply: (typeof JoyMiniBot !== 'undefined' " +
            "? JoyMiniBot.handle($quoted) : null)})"
        val raw = HotEngine.evaluate(code, "minibot_bridge.js")
        if (raw.startsWith("JS error:") || raw == "Engine not started") {
            HotEngine.saveEvalError("minibot_bridge.js: ${raw.take(420)}")
            return null
        }
        return runCatching { JSONObject(raw).optString("reply") }.getOrNull()
            ?.takeIf { it.isNotBlank() && it != "null" }
    }

    /** Non-blocking UI entry point: always evaluates off main, replies on main. */
    fun localReplyAsync(text: String, onResult: (String?) -> Unit) {
        Thread({
            val reply = runCatching { localReply(text) }.getOrNull()
            main.post { onResult(reply) }
        }, "Joyride-minibot-async").start()
    }

    /** Non-blocking script evaluation for Workspace / Preview / Draw Guide screens. */
    fun evaluateAsync(code: String, filename: String, onResult: (String) -> Unit) {
        Thread({
            val raw = runCatching { HotEngine.evaluate(code, filename) }
                .getOrDefault("JS error: evaluation failed")
            main.post { onResult(raw) }
        }, "Joyride-script-async").start()
    }

    /**
     * Paints v1.4.0 planned demo arrows in ONE native batch post (background thread),
     * so ChessCoPilot.demo() keeps its frozen honest JSON while arrows truly show.
     */
    fun paintChessDemoArrows(context: Context): Boolean {
        val raw = JoySettings(context).getFact("chess_last_result")
        val planned = runCatching { JSONObject(raw).optJSONArray("planned_arrows") }.getOrNull()
            ?: return false
        val batch = JSONArray()
        for (i in 0 until minOf(planned.length(), 10)) {
            val a = planned.optJSONObject(i) ?: continue
            batch.put(JSONObject()
                .put("from_x", a.optDouble("ax", 0.0)).put("from_y", a.optDouble("ay", 0.0))
                .put("to_x", a.optDouble("bx", 0.0)).put("to_y", a.optDouble("by", 0.0))
                .put("color", a.optString("color", "#00e5ff"))
                .put("width", 7.0).put("ttl_ms", 10_000L))
        }
        if (batch.length() == 0) return false
        val code = "JSON.stringify({drawn: overlay.drawArrows(" +
            JSONObject.quote(batch.toString()) + ")})"
        val result = runCatching { HotEngine.evaluate(code, "arrow_batch.js") }.getOrDefault("{}")
        return runCatching { JSONObject(result).optBoolean("drawn") }.getOrDefault(false)
    }
}
