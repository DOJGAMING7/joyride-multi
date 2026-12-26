package inc.`fun`.joyride.art

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import inc.`fun`.joyride.agent.JoySettings

/** Screen 4 — History: update history, FIXER decision log and engine diagnostics facts. */
class HistoryActivity : Activity() {
    private lateinit var body: TextView
    private lateinit var settings: JoySettings

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        settings = JoySettings(this)
        body = screenText("Reading history…", 13f, D.MUTED, mono = true).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(D.ELEVATED)
                setStroke(1, D.DIVIDER)
            }
        }
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        setContentView(screenRoot("History", ::finish) {
            addView(tabs, MATCH_PARENT, WRAP_CONTENT)
            addView(screenCard { addView(body, MATCH_PARENT, WRAP_CONTENT) }, MATCH_PARENT, WRAP_CONTENT)
        })
        listOf("Updates", "Fixer Log", "Diagnostics", "Tools").forEach { tab ->
            tabs.addView(screenChip(tab) { render(tab) },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
        }
        render("Updates")
    }

    private fun render(tab: String) {
        val text = when (tab) {
            "Updates" -> settings.getFact("hot_update_history").ifBlank { "No hot_update_history fact yet — Restart Engine." }
            "Fixer Log" -> listOf(
                "fixer_decision_log" to null,
                "workspace._global.fixer_log.json" to null,
                "fixer_escalation_queue" to null,
                "fixer_breaker_notice" to null
            ).joinToString("\n\n") { (key, _) ->
                "$key:\n${settings.getFact(key).ifBlank { "(empty)" }}"
            }
            "Diagnostics" -> listOf(
                "last_probe_result", "last_js_eval_error", "last_overlay_draw_error",
                "last_steer_error", "last_touch_error", "last_draw_test", "touch_shield_state"
            ).joinToString("\n") { "$it: ${settings.getFact(it).ifBlank { "(none)" }}" }
            else -> settings.getFact("installed_tools").ifBlank { "No installed_tools fact yet — Restart Engine." }
        }
        body.text = text.take(9000)
    }
}
