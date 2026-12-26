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
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import inc.`fun`.joyride.agent.JoySettings
import inc.`fun`.joyride.agent.MiniBotBridge
import kotlin.math.roundToInt

/**
 * Compact, focusable PiP typing window (320dp, bottom-center, zero dim).
 * Android forbids TYPE_ACCESSIBILITY_OVERLAY windows from hosting an IME, so this
 * floating Activity replaces the old full-screen SteerActivity. The AI session and
 * PiP channel stay alive across successive instructions until explicit Stop.
 */
class PipExpandedActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val session get() = SkydiveForeground.active

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setFinishOnTouchOutside(true)
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).roundToInt()

        window.setDimAmount(0f)
        window.attributes = window.attributes.apply {
            width = dp(320)
            height = WRAP_CONTENT
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(72)
            flags = (flags or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
        }

        val settings = JoySettings(this)
        val input = EditText(this).apply {
            hint = "MSG / Instruction…"
            setText(intent?.getStringExtra("prefill").orEmpty())
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(0xff808080.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(4).toFloat()
                setColor(0xff2a2a2a.toInt())
                setStroke(1, 0xff2196f3.toInt())
            }
            imeOptions = EditorInfo.IME_ACTION_SEND
        }
        val status = TextView(this).apply {
            textSize = 12f
            setTextColor(0xffb0b0b0.toInt())
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setText(if (session != null) "Engine live · local MiniBot + AI ready" else "Idle · local MiniBot ready")
        }
        val send = Button(this).apply {
            text = "Send"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(4).toFloat()
                setColor(0xff2196f3.toInt())
            }
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val guide = Button(this).apply {
            text = if (settings.learnEnabled) "✏️ Learn ON" else "✏️ Draw Guide"
            isAllCaps = false
            textSize = 12f
            setTextColor(if (settings.learnEnabled) 0xff34c759.toInt() else 0xffb0b0b0.toInt())
            background = null
            setOnClickListener {
                startActivity(Intent(this@PipExpandedActivity,
                    inc.`fun`.joyride.art.DrawGuideActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                finish()
            }
        }
        val close = Button(this).apply {
            text = "✕"
            isAllCaps = false
            textSize = 16f
            setTextColor(0xffb0b0b0.toInt())
            background = null
            setPadding(dp(8), 0, dp(4), 0)
            setOnClickListener { finish() }
        }
        fun pill(label: String) = TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(0xff2a2a2a.toInt())
                setStroke(1, 0xff2e2e2e.toInt())
            }
            setOnClickListener { submit(label, input, status) }
        }
        val quick = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(4), dp(12), dp(8))
            listOf("show lines", "hide lines", "engine status", "list tools",
                "draw test", "test 10-finger", "chess demo", "fixer test", "trust list").forEach { cmd ->
                addView(pill(cmd), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
                    .apply { marginEnd = dp(6) })
            }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0xee1e1e1e.toInt())
                setStroke(1, 0xff2e2e2e.toInt())
            }
            addView(LinearLayout(this@PipExpandedActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@PipExpandedActivity).apply {
                    text = if (settings.learnEnabled) "● MSG · Joy (Learn)" else "MSG · Joy"
                    textSize = 14f
                    setTextColor(Color.WHITE)
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(guide, WRAP_CONTENT, WRAP_CONTENT)
                addView(close, WRAP_CONTENT, WRAP_CONTENT)
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(status, MATCH_PARENT, WRAP_CONTENT)
            addView(input, MATCH_PARENT, WRAP_CONTENT)
            addView(LinearLayout(this@PipExpandedActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                addView(send, WRAP_CONTENT, WRAP_CONTENT)
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(HorizontalScrollView(this@PipExpandedActivity).apply { addView(quick) },
                MATCH_PARENT, WRAP_CONTENT)
        }
        setContentView(FrameLayout(this).apply { addView(card, MATCH_PARENT, WRAP_CONTENT) })

        fun submitText() {
            val text = input.text.toString().trim()
            if (text.isEmpty()) return
            submit(text, input, status)
        }
        send.setOnClickListener { submitText() }
        input.setOnEditorActionListener { _, _, _ -> submitText(); true }
        input.post {
            input.requestFocus()
            runCatching {
                getSystemService(InputMethodManager::class.java)
                    ?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun show(status: TextView, text: String) {
        status.text = text.take(240)
        status.setTextColor(if (text.startsWith("Engine error")) 0xffff5252.toInt() else 0xffb0b0b0.toInt())
    }

    /** Keeps the keyboard and session active after every message (no auto-finish). */
    private fun submit(text: String, input: EditText, status: TextView) {
        input.setText("")
        input.requestFocus()
        val low = text.lowercase()
        if (low == "stop" || low.startsWith("stop ai") || low.startsWith("stop session")) {
            session?.end()
            show(status, "AI session stopped. Local commands still work.")
            return
        }
        show(status, "Working…")
        MiniBotBridge.localReplyAsync(text) { reply ->
            if (reply != null) {
                show(status, "MiniBot: $reply")
            } else {
                val active = session
                if (active == null) {
                    show(status, "No AI session. Start Share to run cloud tasks.")
                } else {
                    Thread({
                        val aiReply = runCatching { active.steer(text.take(2000)) }
                            .getOrDefault("Engine error — steer failed")
                        main.post { show(status, aiReply) }
                    }, "Joyride-pip-steer").start()
                }
            }
        }
    }
}
