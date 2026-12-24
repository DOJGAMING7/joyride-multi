package inc.`fun`.joyride.agent

import org.json.JSONArray
import org.json.JSONObject

/** Where to touch: an item from the screen list, or a point in the picture. */
internal class Spot(val element: Int?, val x: Int = -1, val y: Int = -1)

internal sealed class AgentAction {
    class Tap(val at: Spot, val long: Boolean) : AgentAction()
    class Type(val text: String, val at: Spot?, val clear: Boolean, val submit: Boolean) : AgentAction()
    class Key(val key: String) : AgentAction()
    class Scroll(val direction: String, val element: Int?) : AgentAction()
    class Swipe(val x: Int, val y: Int, val toX: Int, val toY: Int) : AgentAction()
    class Global(val name: String) : AgentAction()
    class OpenApp(val name: String) : AgentAction()
    class Wait(val seconds: Int) : AgentAction()
    class Say(val text: String) : AgentAction()
    class Ask(val text: String) : AgentAction()
    class Done(val text: String, val success: Boolean) : AgentAction()
    class MultiTouch(val strokesJson: String) : AgentAction()
}

/** A decoded reply. The note is the model's own one-line reason, shown as a caption. */
internal class Step(val action: AgentAction, val note: String)

internal class InvalidAction(message: String) : Exception(message)

internal object ActionParser {
    private val globals = setOf("back", "home", "recents", "notifications", "quick_settings")
    private val keys = setOf("enter", "backspace", "delete", "tab", "left", "right", "up", "down")

    /** The size of the picture, and whether this model counts from 0 to 1000 instead of pixels. */
    class Frame(val width: Int, val height: Int, val elements: Set<Int>, val normalized: Boolean)

    fun parse(reply: String, frame: Frame): Step {
        val json = find(reply) ?: throw InvalidAction("Reply with one JSON object and nothing else.")
        // Some models nest the parameters: {"action":{"type":"tap",...}} or {"action":"tap","params":{...}}.
        val nested = json.optJSONObject("action") ?: json.optJSONObject("params") ?: json.optJSONObject("arguments")
        val body = nested ?: json
        val name = ((json.opt("action") as? String) ?: (body.opt("type") as? String) ?: (body.opt("name") as? String)
            ?: (body.opt("action") as? String))?.trim()?.lowercase()?.replace('-', '_')?.replace(' ', '_')
            ?: throw InvalidAction("The \"action\" field is missing.")
        val note = (json.opt("thought") as? String).orEmpty().trim()
        return Step(action(name, body, frame), note)
    }

    private fun action(name: String, p: JSONObject, frame: Frame): AgentAction = when (name) {
        "tap", "click" -> AgentAction.Tap(spot(p, frame) ?: missing(name), false)
        "long_press", "long_click" -> AgentAction.Tap(spot(p, frame) ?: missing(name), true)
        "type", "type_text", "input_text" -> AgentAction.Type(text(p, name, 4000), spot(p, frame), p.optBoolean("clear"), p.optBoolean("submit"))
        "key", "press_key" -> {
            val key = text(p, name, 40, "key").lowercase()
            if (key in globals) AgentAction.Global(key)
            else if (key in keys) AgentAction.Key(key)
            else throw InvalidAction("Unknown key \"$key\". Use one of ${keys.joinToString()}.")
        }
        "scroll" -> {
            val direction = text(p, name, 10, "direction").lowercase()
            if (direction !in listOf("up", "down", "left", "right")) throw InvalidAction("Scroll up, down, left or right.")
            AgentAction.Scroll(direction, element(p, frame))
        }
        "swipe", "drag" -> {
            val from = point(p, "x", "y", frame) ?: missing(name)
            val to = point(p, "to_x", "to_y", frame) ?: missing(name)
            AgentAction.Swipe(from.first, from.second, to.first, to.second)
        }
        in globals -> AgentAction.Global(name)
        "open_app", "launch_app" -> AgentAction.OpenApp(text(p, name, 100, "app", "app_name", "name", "text"))
        "wait" -> AgentAction.Wait((number(p, "seconds") ?: 2).coerceIn(1, 10))
        "multi_touch", "multi_tap" -> {
            val strokes = p.optJSONArray("strokes")
                ?: throw InvalidAction("\"multi_touch\" needs a \"strokes\" array of up to 10 fingers.")
            AgentAction.MultiTouch(JSONObject().put("strokes", strokes).toString())
        }
        "say" -> AgentAction.Say(text(p, name, 1000))
        "ask" -> AgentAction.Ask(text(p, name, 1000, "text", "question"))
        "done", "finish" -> AgentAction.Done((p.opt("text") as? String ?: p.opt("message") as? String).orEmpty()
            .trim().ifEmpty { "Done." }.take(1000), p.optBoolean("success", true))
        else -> throw InvalidAction("Unknown action \"${name.take(40)}\".")
    }

    private fun missing(name: String): Nothing =
        throw InvalidAction("\"$name\" needs an \"element\" number from the list, or \"x\" and \"y\" inside the picture.")

    private fun text(p: JSONObject, action: String, limit: Int, vararg names: String): String {
        val value = names.ifEmpty { arrayOf("text") }.firstNotNullOfOrNull { p.opt(it) as? String }
        if (value.isNullOrEmpty()) throw InvalidAction("\"$action\" needs \"${names.firstOrNull() ?: "text"}\".")
        if (value.length > limit) throw InvalidAction("\"$action\" allows at most $limit characters.")
        return value
    }

    private fun number(p: JSONObject, name: String): Int? = when (val value = p.opt(name)) {
        is Number -> value.toDouble().takeIf { it.isFinite() && it in -100_000.0..100_000.0 }?.toInt()
        is String -> value.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it in -100_000.0..100_000.0 }?.toInt()
        else -> null
    }

    private fun element(p: JSONObject, frame: Frame): Int? {
        val id = number(p, "element") ?: number(p, "element_id") ?: number(p, "index") ?: return null
        if (id !in frame.elements) throw InvalidAction("Element $id is not on the current screen.")
        return id
    }

    private fun spot(p: JSONObject, frame: Frame): Spot? {
        element(p, frame)?.let { return Spot(it) }
        return point(p, "x", "y", frame)?.let { Spot(null, it.first, it.second) }
    }

    private fun point(p: JSONObject, xName: String, yName: String, frame: Frame): Pair<Int, Int>? {
        val pair = if (xName == "x") p.opt("coordinate") as? JSONArray ?: p.opt("coordinates") as? JSONArray else null
        var x = number(p, xName) ?: (pair?.opt(0) as? Number)?.toInt() ?: return null
        var y = number(p, yName) ?: (pair?.opt(1) as? Number)?.toInt() ?: return null
        val width = if (frame.normalized) 1000 else frame.width
        val height = if (frame.normalized) 1000 else frame.height
        // The far edge counts as inside; anything beyond it is a mistake to report back.
        if (x !in 0..width || y !in 0..height) throw InvalidAction("The point $x,$y is outside the $width by $height picture.")
        if (frame.normalized) {
            x = x * frame.width / 1000
            y = y * frame.height / 1000
        }
        return x.coerceAtMost(frame.width - 1) to y.coerceAtMost(frame.height - 1)
    }

    /** The first action in the reply, past any thinking, prose or code fence. Later ones were guessed blind. */
    internal fun find(reply: String): JSONObject? {
        val text = reply.substringAfterLast("</think>").substringAfterLast("</thinking>")
        var at = 0
        while (at < text.length) {
            if (text[at] != '{') { at++; continue }
            val end = close(text, at)
            val value = if (end < 0) null else runCatching { JSONObject(text.substring(at, end + 1)) }.getOrNull()
            if (value != null && (value.has("action") || value.has("type"))) return value
            at = if (value != null) end + 1 else at + 1
        }
        return null
    }

    private fun close(text: String, start: Int): Int {
        var depth = 0
        var quoted = false
        var i = start
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '\\') i++ else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '{' -> depth++
                '}' -> if (--depth == 0) return i
            }
            i++
        }
        return -1
    }
}
