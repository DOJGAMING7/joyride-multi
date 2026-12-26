package inc.`fun`.joyride.skydive

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import inc.`fun`.joyride.agent.HotEngine

/**
 * Focusable message box for the floating PiP bar. Android forbids TYPE_ACCESSIBILITY_OVERLAY
 * windows from holding IME focus, so a real Activity is used for typing. Own-package events are
 * excluded by SkydiveWindows, so opening this never pauses the running agent.
 */
class SteerActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val session get() = SkydiveForeground.active

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setFinishOnTouchOutside(true)
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun pill(text: String, tap: () -> Unit) = TextView(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0xff24242c.toInt())
                setStroke(1, 0x44ffffff)
            }
            setOnClickListener { tap() }
        }

        val input = EditText(this).apply {
            hint = "Ask Joy or type a command…"
            setText(intent?.getStringExtra("prefill").orEmpty())
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            textSize = 16f
            setTextColor(Color.WHITE)
            setHintTextColor(0xff9a9aa2.toInt())
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0xff1c1c22.toInt())
                setStroke(1, 0xff00c8ff.toInt())
            }
            imeOptions = EditorInfo.IME_ACTION_SEND
        }
        val status = TextView(this).apply {
            text = if (session != null) "Engine running · local MiniBot + AI ready" else "No active AI session · local engine commands still work"
            textSize = 13f
            setTextColor(0xff9fe8ff.toInt())
            setPadding(dp(14), dp(8), dp(14), dp(4))
        }
        val send = Button(this).apply {
            text = "Send"
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0xff007aff.toInt())
            }
            setPadding(dp(18), dp(10), dp(18), dp(10))
        }
        val stop = Button(this).apply {
            text = "Stop AI"
            isAllCaps = false
            textSize = 14f
            setTextColor(0xffff6b6b.toInt())
            background = null
        }
        val close = Button(this).apply {
            text = "✕"
            isAllCaps = false
            textSize = 18f
            setTextColor(Color.WHITE)
            background = null
        }

        val quick = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(14), dp(6), dp(14), dp(6))
            listOf("show lines", "hide lines", "play easy", "play normal", "play pro",
                "list tools", "engine status", "draw test", "test 10-finger").forEach { cmd ->
                addView(pill(cmd) { submit(cmd, input, status) },
                    LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            }
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(0xe6101014.toInt())
                setStroke(1, 0x55ffffff)
            }
            val header = LinearLayout(this@SteerActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@SteerActivity).apply {
                    text = "Message Joy"
                    textSize = 17f
                    setTextColor(Color.WHITE)
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(stop, WRAP_CONTENT, WRAP_CONTENT)
                addView(close, WRAP_CONTENT, WRAP_CONTENT)
            }
            addView(header, MATCH_PARENT, WRAP_CONTENT)
            addView(status, MATCH_PARENT, WRAP_CONTENT)
            addView(input, MATCH_PARENT, WRAP_CONTENT)
            addView(LinearLayout(this@SteerActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                addView(send, WRAP_CONTENT, WRAP_CONTENT)
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(HorizontalScrollView(this@SteerActivity).apply { addView(quick) },
                MATCH_PARENT, WRAP_CONTENT)
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(0x66000000.toInt())
            addView(card, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                topMargin = dp(56)
                marginStart = dp(12)
                marginEnd = dp(12)
            })
        }
        setContentView(root)
        window.setDimAmount(0.25f)

        fun submitText() {
            val text = input.text.toString().trim()
            if (text.isEmpty()) return
            submit(text, input, status)
        }
        send.setOnClickListener { submitText() }
        input.setOnEditorActionListener { _, _, _ -> submitText(); true }
        close.setOnClickListener { finish() }
        stop.setOnClickListener {
            session?.end()
            status.text = "AI session stopped."
            Toast.makeText(this, "AI stopped", Toast.LENGTH_SHORT).show()
            main.postDelayed({ finish() }, 400)
        }
        input.post {
            input.requestFocus()
            runCatching {
                getSystemService(InputMethodManager::class.java)
                    ?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun localMiniBotReply(text: String): String? {
        val quoted = org.json.JSONObject.quote(text)
        val code = "JSON.stringify({reply: (typeof JoyMiniBot !== 'undefined' " +
            "? JoyMiniBot.handle($quoted) : null)})"
        val raw = runCatching { HotEngine.evaluate(code, "steer.js") }.getOrNull() ?: return null
        return runCatching { org.json.JSONObject(raw) }.getOrNull()?.optString("reply")
            ?.takeIf { it.isNotBlank() && it != "null" }
    }

    private fun submit(text: String, input: EditText, status: TextView) {
        input.setText("")
        fun done(reply: String) {
            status.text = reply.take(240)
            Toast.makeText(this, reply.take(120), Toast.LENGTH_SHORT).show()
            val closeDelay = if (text.contains("draw test") || text.contains("10-finger") ||
                text.equals("stop", true)) 250L else 900L
            main.postDelayed({ finish() }, closeDelay)
        }
        val active = session
        if (active != null) {
            done(active.steer(text))
        } else {
            status.text = "Working…"
            Thread {
                val reply = localMiniBotReply(text) ?: "No active AI session."
                main.post { done(reply) }
            }.start()
        }
    }
}
