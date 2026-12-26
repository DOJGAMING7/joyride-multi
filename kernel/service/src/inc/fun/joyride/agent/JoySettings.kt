package inc.`fun`.joyride.agent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local, private persistence for the self-learning engine and UI preferences.
 * Plain SharedPreferences + JSON: no Room, no Compose, no new Gradle dependency.
 */
internal class JoySettings(private val context: Context) {
    private val store = context.getSharedPreferences("joyride_ext", Context.MODE_PRIVATE)
    private val mem = context.getSharedPreferences("joyride_memory", Context.MODE_PRIVATE)

    var hotSyncUrl: String
        get() = store.getString("hot_sync_url", HotModules.DEFAULT_URL) ?: HotModules.DEFAULT_URL
        set(value) = store.edit().putString("hot_sync_url", value.trim().take(1000)).apply()

    var globalRules: String
        get() = store.getString("global_rules", "").orEmpty()
        set(value) = store.edit().putString("global_rules", value.take(6000)).apply()

    var personality: String
        get() = store.getString("personality", PERSONALITIES.keys.first()) ?: PERSONALITIES.keys.first()
        set(value) = store.edit().putString("personality", value).apply()

    var touchShield: Boolean
        get() = store.getBoolean("touch_shield", false)
        set(value) = store.edit().putBoolean("touch_shield", value).apply()

    var overlayEnabled: Boolean
        get() = store.getBoolean("overlay_enabled", true)
        set(value) = store.edit().putBoolean("overlay_enabled", value).apply()

    var animationsEnabled: Boolean
        get() = store.getBoolean("animations_enabled", true)
        set(value) = store.edit().putBoolean("animations_enabled", value).apply()

    var pipEnabled: Boolean
        get() = store.getBoolean("pip_enabled", true)
        set(value) = store.edit().putBoolean("pip_enabled", value).apply()

    /** Voice is strictly optional; typed tasks are the default. */
    var voiceEnabled: Boolean
        get() = store.getBoolean("voice_enabled", false)
        set(value) = store.edit().putBoolean("voice_enabled", value).apply()

    /** Opt-in Learn Mode (Draw Guide / Touch Memory recording). */
    var learnEnabled: Boolean
        get() = store.getBoolean("learn_enabled", false)
        set(value) = store.edit().putBoolean("learn_enabled", value).apply()

    /** "vision", "text" or "auto" for a saved provider/model pair. */
    fun capability(provider: String, model: String): String =
        store.getString("cap.$provider/$model", "auto") ?: "auto"

    fun setCapability(provider: String, model: String, value: String) {
        store.edit().putString("cap.$provider/$model", value).apply()
    }

    @Synchronized fun playbookJson(pkg: String): JSONObject {
        val raw = mem.getString("pb.$pkg", null)
        return runCatching { JSONObject(raw ?: "{}") }.getOrDefault(JSONObject())
    }

    @Synchronized fun getPlaybook(pkg: String): String = playbookJson(pkg).toString()

    @Synchronized fun savePlaybook(pkg: String, json: String): Boolean {
        if (pkg.isBlank()) return false
        val parsed = runCatching { JSONObject(json) }.getOrNull() ?: return false
        parsed.put("package", pkg).put("updated", System.currentTimeMillis())
        mem.edit().putString("pb.$pkg", parsed.toString()).apply()
        return true
    }

    /** Failure-Reflection: one short root-cause lesson when an action or loop fails. */
    @Synchronized fun saveLesson(pkg: String, lesson: String) {
        if (pkg.isBlank() || lesson.isBlank()) return
        val short = lesson.trim().replace('\n', ' ').take(180)
        val pb = playbookJson(pkg)
        val lessons = pb.optJSONArray("lessons") ?: JSONArray()
        if (lessons.length() > 0 && lessons.optString(lessons.length() - 1) == short) return
        lessons.put(short)
        while (lessons.length() > 40) lessons.remove(0)
        pb.put("lessons", lessons)
        mem.edit().putString("pb.$pkg", pb.toString()).apply()
    }

    /** Auto-Skill Crystallization: store a reusable macro for a successful step sequence. */
    @Synchronized fun saveMacro(pkg: String, name: String, steps: JSONArray) {
        if (pkg.isBlank() || name.isBlank()) return
        val pb = playbookJson(pkg)
        val macros = pb.optJSONArray("macros") ?: JSONArray()
        val entry = JSONObject().put("name", name.take(80)).put("steps", steps)
        macros.put(entry)
        while (macros.length() > 25) macros.remove(0)
        pb.put("macros", macros)
        mem.edit().putString("pb.$pkg", pb.toString()).apply()
    }

    /** Pre-Task Recall for the app about to be controlled. */
    @Synchronized fun recall(pkg: String): String {
        if (pkg.isBlank()) return ""
        val pb = playbookJson(pkg)
        if (pb.length() <= 2) return ""
        return buildString {
            append("Playbook for ").append(pb.optString("package", pkg)).append(":\n")
            val rules = pb.optJSONArray("rules")
            if (rules != null && rules.length() > 0) append("Rules: ").append(join(rules)).append('\n')
            val anchors = pb.optJSONArray("anchors")
            if (anchors != null && anchors.length() > 0) append("Control anchors: ").append(join(anchors)).append('\n')
            val lessons = pb.optJSONArray("lessons")
            if (lessons != null && lessons.length() > 0) {
                val from = maxOf(0, lessons.length() - 8)
                append("Lessons from past attempts: ")
                val recent = JSONArray()
                for (i in from until lessons.length()) recent.put(lessons.optString(i))
                append(join(recent)).append('\n')
            }
            val macros = pb.optJSONArray("macros")
            if (macros != null && macros.length() > 0) {
                val names = JSONArray()
                for (i in 0 until macros.length()) names.put(macros.optJSONObject(i)?.optString("name").orEmpty())
                append("Known macros: ").append(join(names)).append('\n')
            }
        }.trim()
    }

    /** Global instructions + personality + playbook recall, prepended to the system prompt. */
    fun contextFor(pkg: String): String {
        val rules = globalRules.trim()
        val voice = PERSONALITIES[personality].orEmpty()
        val playbook = recall(pkg)
        return buildString {
            if (rules.isNotEmpty()) append("User's standing instructions (follow these):\n").append(rules).append("\n\n")
            if (voice.isNotEmpty()) append("Personality: ").append(voice).append("\n\n")
            if (playbook.isNotEmpty()) append(playbook).append('\n')
        }.trim()
    }

    @Synchronized fun getFact(key: String): String = mem.getString("fact.$key", "").orEmpty()

    @Synchronized fun saveFact(key: String, value: String) {
        if (key.isBlank()) return
        mem.edit().putString("fact.$key", value.take(16000)).apply()
    }

    @Synchronized fun listPlaybooks(): List<String> =
        mem.all.keys.filter { it.startsWith("pb.") }.map { it.removePrefix("pb.") }.sorted()

    @Synchronized fun listFacts(): List<String> =
        mem.all.keys.filter { it.startsWith("fact.") }.map { it.removePrefix("fact.") }.sorted()

    @Synchronized fun clearWorkspace() {
        mem.edit().clear().apply()
    }

    private fun join(array: JSONArray): String = (0 until array.length()).joinToString("; ") {
        array.optString(it).take(140)
    }

    companion object {
        val PERSONALITIES = linkedMapOf(
            "Precise" to "Be exact, brief and careful. Prefer verified element numbers over guesses.",
            "Fast" to "Minimize steps and waits. Batch independent taps when safe, then verify once.",
            "Friendly" to "Warm and encouraging, but still concise in captions and thoughts.",
            "Game Expert" to "Track game rules and control anchors. Use geometry and parallel reasoning for aim.",
            "Strict" to "Never take risky actions without asking. Verify every state change before continuing."
        )
    }
}

