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
import inc.`fun`.joyride.skydive.SkydiveForeground

/** Screen 3 — Chat / DOJ-Agent INTERPRETER. Local MiniBot first, AI pool fallback only when matched null. */
class ChatActivity : Activity() {
    private lateinit var log: TextView
    private lateinit var settings: JoySettings
    private val history = StringBuilder()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        settings = JoySettings(this)
        val input = screenInput("Ask Joy or type a command…")
        val send = screenButton("Send", true) { submit(input) }
        log = screenText("Joy: Ready. Type a local command or start a share session for AI tasks.", 14f, D.MUTED).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(D.ELEVATED)
                setStroke(1, D.DIVIDER)
            }
        }
        val quick = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            listOf("engine status", "list tools", "chess demo", "fixer test", "trust list")
                .forEach { cmd -> addView(screenChip(cmd) { input.setText(cmd); submit(input) },
                    LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(6) }) }
        }
        setContentView(screenRoot("Chat", ::finish) {
            addView(screenCard {
                addView(log, MATCH_PARENT, WRAP_CONTENT)
                addView(input, MATCH_PARENT, WRAP_CONTENT)
                addView(send, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
                    .apply { topMargin = dp(10); gravity = android.view.Gravity.END })
                addView(android.widget.HorizontalScrollView(context).apply { addView(quick) },
                    MATCH_PARENT, WRAP_CONTENT)
            }, MATCH_PARENT, WRAP_CONTENT)
        })
        settings.getFact("chat_history").take(6000).let { saved ->
            if (saved.isNotBlank()) { history.append(saved); log.text = history }
        }
    }

    private fun append(who: String, text: String) {
        history.append('\n').append(who).append(": ").append(text.take(600)).append('\n')
        if (history.length > 8000) history.delete(0, history.length - 8000)
        log.text = history.toString().trim()
        settings.saveFact("chat_history", history.toString().take(8000))
    }

    private fun submit(input: android.widget.EditText) {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        input.setText("")
        append("You", text)
        if (text.equals("stop", true) || text.startsWith("stop ai") || text.startsWith("stop session")) {
            SkydiveForeground.active?.end()
            append("Joy", "AI session stopped. Local commands still work.")
            return
        }
        append("Joy", "Working…")
        MiniBotBridge.localReplyAsync(text) { reply ->
            if (reply != null) {
                append("Joy", reply)
            } else {
                val active = SkydiveForeground.active
                if (active == null) append("Joy", "No AI session. Start Share to run cloud tasks.")
                else Thread({
                    val result = runCatching { active.steer(text.take(2000)) }
                        .getOrDefault("Engine error — steer failed")
                    runOnUiThread { append("Joy", result) }
                }, "Joyride-chat-steer").start()
            }
        }
    }
}
