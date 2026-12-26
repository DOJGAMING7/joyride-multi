package inc.`fun`.joyride.agent

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.AsyncFunctionBinding
import com.dokar.quickjs.binding.FunctionBinding
import com.dokar.quickjs.binding.define
import inc.`fun`.joyride.skydive.SkydiveForeground
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Native bridge exposed to QuickJS hot modules as `agent`, `overlay`, `memory`, `llm`, `net`.
 * All bridge calls are synchronous from JS; Android UI work is posted to the main thread.
 */
internal class AgentBridge(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val settings = JoySettings(context)

    fun install(engine: QuickJs) {
        engine.define("agent") {
            function("multiTouch", FunctionBinding { args -> multiTouch(args) })
            function("launch", FunctionBinding { args -> dispatch("task_launch", jsonArg(args, 0)) })
            function("steer", FunctionBinding { args -> dispatch("steer", JSONObject().put("text", str(args, 0))) })
            function("hotRestart", FunctionBinding { args ->
                Thread { HotEngine.restart(context) }.start()
                true
            })
            function("stopSession", FunctionBinding { args ->
                main.post { SkydiveForeground.active?.end() }
                true
            })
            function("engineProbe", FunctionBinding { args ->
                SkydiveForeground.active?.engineProbe()
                    ?: "Engine ready · Hot v${HotModules.manifest(context)?.optString("version", "?") ?: "none"} · ${HotEngine.status}"
            })
            function("touchTest", FunctionBinding { args ->
                val done = CompletableDeferred<String>()
                main.post {
                    inc.`fun`.joyride.skydive.NativeDiagnostics.testTenFinger { result ->
                        done.complete(result)
                    }
                }
                runBlocking { withTimeoutOrNull(5_000) { done.await() } ?: "Touch test timed out" }
            })
        }
        engine.define("overlay") {
            function("drawLine", FunctionBinding { args ->
                dispatch("overlay_line", JSONObject()
                    .put("x1", num(args, 0)).put("y1", num(args, 1))
                    .put("x2", num(args, 2)).put("y2", num(args, 3))
                    .put("color", str(args, 4, "#00c8ff")).put("width", num(args, 5, 3.0)))
            })
            function("drawCircle", FunctionBinding { args ->
                dispatch("overlay_circle", JSONObject()
                    .put("x", num(args, 0)).put("y", num(args, 1)).put("r", num(args, 2, 20.0))
                    .put("color", str(args, 3, "#00c8ff")).put("fill", bool(args, 4, false)))
            })
            function("animateRipple", FunctionBinding { args ->
                dispatch("overlay_ripple", JSONObject()
                    .put("x", num(args, 0)).put("y", num(args, 1))
                    .put("color", str(args, 2, "#00c8ff")).put("ripple", true))
            })
            function("finger", FunctionBinding { args ->
                dispatch("overlay_finger", JSONObject()
                    .put("id", num(args, 0, 1.0).toInt()).put("x", num(args, 1)).put("y", num(args, 2)))
            })
            function("setThinking", FunctionBinding { args ->
                dispatch("overlay_thinking", JSONObject().put("enabled", bool(args, 0, true)))
            })
            function("clear", FunctionBinding { args -> dispatch("overlay_clear", JSONObject()) })
            function("setTouchLock", FunctionBinding { args ->
                settings.touchShield = bool(args, 0, true)
                dispatch("touch_lock", JSONObject().put("enabled", settings.touchShield))
            })
            function("drawTest", FunctionBinding { args ->
                inc.`fun`.joyride.skydive.NativeDiagnostics.testDrawLines()
            })
        }
        engine.define("memory") {
            function("getPlaybook", FunctionBinding { args -> settings.getPlaybook(str(args, 0)) })
            function("savePlaybook", FunctionBinding { args -> settings.savePlaybook(str(args, 0), str(args, 1)) })
            function("getFact", FunctionBinding { args -> settings.getFact(str(args, 0)) })
            function("saveFact", FunctionBinding { args ->
                settings.saveFact(str(args, 0), str(args, 1)); true
            })
            function("recall", FunctionBinding { args -> settings.recall(str(args, 0)) })
        }
        engine.define("llm") {
            asyncFunction("callVision", AsyncFunctionBinding { args ->
                val prompt = str(args, 0)
                val session = SkydiveForeground.active ?: return@AsyncFunctionBinding "No active agent session."
                withContext(Dispatchers.IO) { runCatching { session.askVision(prompt) }.getOrElse { it.message.orEmpty() } }
            })
            asyncFunction("callTextParallel", AsyncFunctionBinding { args ->
                val prompts = stringList(args, 0)
                val session = SkydiveForeground.active ?: return@AsyncFunctionBinding "[]"
                withContext(Dispatchers.IO) {
                    runCatching { session.askTextParallel(prompts) }.getOrElse { "[]" }
                }
            })
        }
        engine.define("net") {
            asyncFunction("webSearch", AsyncFunctionBinding { args ->
                val query = str(args, 0)
                withContext(Dispatchers.IO) { WebSearch.search(query) }
            })
        }
    }

    private fun multiTouch(args: Array<Any?>): Boolean {
        val strokes = jsonArg(args, 0)
        if (!strokes.has("strokes")) {
            val array = JSONArray()
            array.put(strokes)
            strokes.put("strokes", array)
        }
        val list = strokes.optJSONArray("strokes") ?: return false
        if (list.length() > 10) {
            settings.saveFact("last_touch_error", "multiTouch rejected: ${list.length()} strokes (max 10)")
            return false
        }
        val ok = dispatch("multi_touch", strokes)
        if (!ok) {
            val reason = settings.getFact("last_touch_error")
            settings.saveFact("last_touch_error",
                if (reason.isNotBlank()) reason.take(400)
                else "multiTouch bridge failed: no active accessibility gesture session")
        }
        return ok
    }

    private fun dispatch(method: String, params: JSONObject): Boolean {
        val session = SkydiveForeground.active ?: return false
        val done = CompletableDeferred<Boolean>()
        main.post {
            try { session.dispatch(method, params) { done.complete(it) } }
            catch (_: Exception) { done.complete(false) }
        }
        return runBlocking { withTimeoutOrNull(4_000) { done.await() } ?: false }
    }

    private fun str(args: Array<Any?>, i: Int, def: String = "") = args.getOrNull(i)?.toString() ?: def
    private fun num(args: Array<Any?>, i: Int, def: Double = 0.0) = (args.getOrNull(i) as? Number)?.toDouble() ?: def
    private fun bool(args: Array<Any?>, i: Int, def: Boolean = false) = args.getOrNull(i) as? Boolean ?: def

    private fun jsonArg(args: Array<Any?>, i: Int): JSONObject {
        val raw = str(args, i)
        return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    private fun stringList(args: Array<Any?>, i: Int): List<String> = when (val v = args.getOrNull(i)) {
        is String -> runCatching { JSONArray(v) }.getOrDefault(JSONArray()).let { a ->
            (0 until a.length()).map { a.optString(it) }
        }
        is Array<*> -> v.map { it.toString() }
        is List<*> -> v.map { it.toString() }
        else -> emptyList()
    }
}
