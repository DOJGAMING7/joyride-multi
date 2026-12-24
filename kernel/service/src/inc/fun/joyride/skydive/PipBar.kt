package inc.`fun`.joyride.skydive

import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.*
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import inc.`fun`.joyride.Compat

/**
 * Text-first floating PiP bar over any app: mid-task steer/instructions field,
 * Touch-Shield lock toggle, and hard Stop button. Voice is never required.
 * Added after TouchShield so it stays clickable above the shield.
 */
internal class PipBar(
    private val ax: SkydiveWindows,
    private val onSteer: (String) -> Unit,
    private val onLock: (Boolean) -> Unit,
    private val onStop: () -> Unit,
) : AutoCloseable {
    private val wm = ax.getSystemService(WindowManager::class.java)!!
    private var locked = false
    private var params: WindowManager.LayoutParams? = null
    private var dragX = 0f
    private var dragY = 0f

    private val input = EditText(ax).apply {
        hint = "Steer Joy…"
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        textSize = 14f
        setTextColor(Color.WHITE)
        setHintTextColor(0xff9a9aa2.toInt())
        background = null
        setPadding(0, 0, 0, 0)
        minWidth = ax.resources.displayMetrics.let { (110 * it.density).toInt() }
        imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
    }
    private fun smallButton(label: String, tap: () -> Unit) = Button(ax).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        setTextColor(Color.WHITE)
        background = null
        minimumWidth = (34 * ax.resources.displayMetrics.density).toInt()
        setPadding((6 * ax.resources.displayMetrics.density).toInt(), 0,
            (6 * ax.resources.displayMetrics.density).toInt(), 0)
        setOnClickListener { tap() }
    }
    private val send = smallButton("Send") {
        val text = input.text.toString().trim()
        if (text.isNotEmpty()) {
            onSteer(text)
            input.setText("")
            input.clearFocus()
        }
    }
    private val lock: Button = smallButton("🔓") {
        locked = !locked
        lock.text = if (locked) "🔒" else "🔓"
        onLock(locked)
    }
    private val stop = smallButton("Stop") { onStop() }

    private val bar = LinearLayout(ax).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), dp(4), dp(6), dp(4))
        background = GradientDrawable().apply {
            setColor(0xe6101014.toInt())
            cornerRadius = dp(20).toFloat()
            setStroke(1, 0x55ffffff)
        }
        addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(send, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(lock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(stop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun dp(v: Int) = (v * ax.resources.displayMetrics.density).toInt()

    init {
        input.setOnEditorActionListener { _, _, _ -> send.performClick(); true }
        bar.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragX = event.rawX
                    dragY = event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val p = params ?: return@setOnTouchListener false
                    if (kotlin.math.abs(event.rawX - dragX) > dp(8) || kotlin.math.abs(event.rawY - dragY) > dp(8)) {
                        p.x += (event.rawX - dragX).toInt()
                        p.y += (event.rawY - dragY).toInt()
                        dragX = event.rawX
                        dragY = event.rawY
                        runCatching { wm.updateViewLayout(v, p) }
                        true
                    } else false
                }
                else -> false
            }
        }
    }

    fun show() {
        if (bar.parent != null) return
        val bounds = Compat.screenBounds(ax)
        val width = minOf(bounds.width() - dp(24), dp(340))
        val p = WindowManager.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT,
            TYPE_ACCESSIBILITY_OVERLAY,
            FLAG_NOT_TOUCH_MODAL or FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (bounds.width() - width) / 2
            y = Compat.topInset(ax) + dp(8)
            title = "Joyride Control Bar"
            if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
        }
        params = p
        runCatching { wm.addView(bar, p) }
    }

    fun setLocked(value: Boolean) {
        locked = value
        lock.text = if (value) "🔒" else "🔓"
    }

    fun hint(text: String) {
        input.hint = text.take(60)
    }

    override fun close() {
        if (bar.parent != null) runCatching { wm.removeViewImmediate(bar) }
    }
}
