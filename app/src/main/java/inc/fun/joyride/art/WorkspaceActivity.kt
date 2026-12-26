package inc.`fun`.joyride.art

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import inc.`fun`.joyride.agent.HotEngine
import inc.`fun`.joyride.agent.HotModules
import inc.`fun`.joyride.agent.JoySettings
import inc.`fun`.joyride.agent.MiniBotBridge
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Screen 5 — Personal Workspace browser: facts, playbooks, hot files, notes + 1-tap Preview run. */
class WorkspaceActivity : Activity() {
    private lateinit var settings: JoySettings
    private lateinit var list: LinearLayout
    private lateinit var detail: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        settings = JoySettings(this)
        val noteInput = screenInput("Save a workspace note…")
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        detail = screenText("Select an item to inspect it.", 13f, D.MUTED, mono = true).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(D.ELEVATED)
                setStroke(1, D.DIVIDER)
            }
        }
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        setContentView(screenRoot("Workspace", ::finish) {
            addView(tabs, MATCH_PARENT, WRAP_CONTENT)
            addView(screenCard {
                addView(list, MATCH_PARENT, WRAP_CONTENT)
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(screenCard {
                addView(screenText("Detail", 14f, D.MUTED), MATCH_PARENT, WRAP_CONTENT)
                addView(detail, MATCH_PARENT, WRAP_CONTENT)
                addView(screenButton("Preview chess_prediction (0 touches)", true) {
                    detail.text = "Running Preview gate…"
                    MiniBotBridge.evaluateAsync(
                        "JSON.stringify(JoyScriptRunner.run('chess_prediction', {}, {mode:'preview'}))",
                        "workspace_preview.js"
                    ) { result -> detail.text = result.take(6000) }
                }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
                    .apply { topMargin = dp(10) })
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(screenCard {
                addView(noteInput, MATCH_PARENT, WRAP_CONTENT)
                addView(screenButton("Save Note", false) {
                    val note = noteInput.text.toString().trim()
                    if (note.isEmpty()) return@screenButton
                    noteInput.setText("")
                    val notes = runCatching { JSONArray(settings.getFact("workspace._global.notes.json")) }
                        .getOrDefault(JSONArray())
                    notes.put(JSONObject().put("at", System.currentTimeMillis()).put("note", note.take(400)))
                    while (notes.length() > 40) notes.remove(0)
                    settings.saveFact("workspace._global.notes.json", notes.toString())
                    detail.text = "Saved ${notes.length()} notes in DOJ-Workspace."
                }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
                    .apply { topMargin = dp(8) })
            }, MATCH_PARENT, WRAP_CONTENT)
        })
        mapOf("Facts" to ::showFacts, "Playbooks" to ::showPlaybooks,
            "Hot Files" to ::showHotFiles, "Notes" to ::showNotes).forEach { (label, action) ->
            tabs.addView(screenChip(label) { action() },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
        }
        showFacts()
    }

    private fun row(title: String, tap: () -> Unit) = screenText("▸ $title", 14f, D.TEXT).apply {
        setPadding(dp(8), dp(10), dp(8), dp(10))
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        setOnClickListener { tap() }
    }

    private fun showFacts() {
        list.removeAllViews()
        val facts = settings.listFacts()
        detail.text = "${facts.size} facts stored in DOJ-Workspace."
        facts.take(40).forEach { key ->
            list.addView(row(key) { detail.text = "$key:\n${settings.getFact(key).take(6000)}" },
                MATCH_PARENT, WRAP_CONTENT)
        }
    }

    private fun showPlaybooks() {
        list.removeAllViews()
        val keys = settings.listPlaybooks()
        detail.text = "${keys.size} per-app playbooks."
        keys.forEach { pkg ->
            list.addView(row(pkg) { detail.text = settings.recall(pkg).ifBlank { "(empty playbook)" } },
                MATCH_PARENT, WRAP_CONTENT)
        }
    }

    private fun showHotFiles() {
        list.removeAllViews()
        val files = HotModules.installedFiles(this)
        detail.text = "${files.size} installed hot module files (v${HotModules.manifest(this)?.optString("version", "?") ?: "none"})."
        files.forEach { rel ->
            list.addView(row(rel) {
                detail.text = runCatching { File(filesDir, "hot_modules/active/$rel").readText().take(6000) }
                    .getOrDefault("File unavailable")
            }, MATCH_PARENT, WRAP_CONTENT)
        }
    }

    private fun showNotes() {
        list.removeAllViews()
        val notes = runCatching { JSONArray(settings.getFact("workspace._global.notes.json")) }
            .getOrDefault(JSONArray())
        for (i in 0 until notes.length()) {
            val entry = notes.optJSONObject(i) ?: continue
            val text = entry.optString("note")
            list.addView(row(text.take(90)) { detail.text = text }, MATCH_PARENT, WRAP_CONTENT)
        }
        if (notes.length() == 0) detail.text = "No notes yet."
    }
}
