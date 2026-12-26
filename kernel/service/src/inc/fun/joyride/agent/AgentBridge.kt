package inc.`fun`.joyride.agent

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.AsyncFunctionBinding
import com.dokar.quickjs.binding.FunctionBinding
import com.dokar.quickjs.binding.define
import inc.`fun`.joyride.skydive.NativeDiagnostics
import inc.`fun`.joyride.skydive.SkydiveForeground
import inc.`fun`.joyride.skydive.SkydiveWindows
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
            function("currentPackage", FunctionBinding { args ->
                SkydiveForeground.active?.currentPackage() ?: SkydiveWindows.instance?.target()?.app.orEmpty()
            })
            function("touchTest", FunctionBinding { args ->
                // Never run a main-post + wait loop on the main thread (ANR guard).
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    main.post { NativeDiagnostics.testTenFinger { } }
                    "Touch test started on main thread — watch the screen."
                } else {
                    val done = CompletableDeferred<String>()
                    main.post {
                        NativeDiagnostics.testTenFinger { result -> done.complete(result) }
                    }
                    runBlocking { withTimeoutOrNull(5_000) { done.await() } ?: "Touch test timed out" }
                }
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
                NativeDiagnostics.testDrawLines()
            })
            /** Batch arrow paint in ONE main-thread post; returns false if no overlay attached. */
            function("drawArrows", FunctionBinding { args ->
                val raw = str(args, 0)
                val array = runCatching { JSONArray(raw) }.getOrNull()
                if (array == null || array.length() == 0) false
                else dispatch("overlay_arrows", JSONObject().put("arrows", array))
            })
            /** Non-blocking caption + Toast; safe from any thread including main. */
            function("notify", FunctionBinding { args ->
                val text = str(args, 0).take(240)
                if (text.isEmpty()) return@FunctionBinding false
                main.post {
                    val session = SkydiveForeground.active
                    if (session != null) session.caption(text)
                    else Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                }
                true
            })
            function("status", FunctionBinding { args ->
                SkydiveForeground.active?.overlayStatus()
                    ?: NativeDiagnostics.overlayStatus()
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
        val call = {
            try { session.dispatch(method, params) { done.complete(it) } }
            catch (_: Exception) { done.complete(false) }
        }
        // If QuickJS was invoked from main, posting to main and awaiting would deadlock
        // for 4s per call. Execute inline for synchronous handlers instead.
        val onMain = Looper.myLooper() == Looper.getMainLooper()
        if (onMain) {
            call()
            val inline = if (done.isCompleted) runCatching { done.getCompleted() }.getOrDefault(false) else false
            if (!inline && method.startsWith("overlay_"))
                HotEngine.saveEvalError("AgentBridge.dispatch($method) no attached overlay on main thread")
            return inline
        }
        main.post { call() }
        val ok = runBlocking { withTimeoutOrNull(4_000) { done.await() } ?: false }
        if (!ok) HotEngine.saveEvalError("AgentBridge.dispatch($method) timed out (4s, main queue blocked)")
        return ok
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
