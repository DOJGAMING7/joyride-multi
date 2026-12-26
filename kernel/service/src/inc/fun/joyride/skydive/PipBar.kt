package inc.`fun`.joyride.skydive

import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.*
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import inc.`fun`.joyride.Compat

/**
 * Floating control for an active task only. Starts as a compact 48dp draggable edge
 * pill below the status banner; a tap expands it into Steer / Lock / Stop, and it
 * detaches completely as soon as the task ends. Voice is never required.
 */
internal class PipBar(
    private val ax: SkydiveWindows,
    private val onSteer: (String) -> Unit,
    private val onLock: (Boolean) -> Unit,
    private val onStop: () -> Unit,
) : AutoCloseable {
    private val wm = ax.getSystemService(WindowManager::class.java)!!
    private var locked = false
    private var expanded = false
    private var params: WindowManager.LayoutParams? = null
    private var dragX = 0f
    private var dragY = 0f
    private var moved = false

    private fun dp(v: Int) = (v * ax.resources.displayMetrics.density).toInt()

    private val input = EditText(ax).apply {
        hint = "Steer Joy…"
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        textSize = 14f
        setTextColor(Color.WHITE)
        setHintTextColor(0xff9a9aa2.toInt())
        background = null
        setPadding(0, 0, 0, 0)
        minWidth = (110 * ax.resources.displayMetrics.density).toInt()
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
    private val collapse = smallButton("–") { collapseToPill() }
    private val message = smallButton("💬") { openMessenger() }

    /** TYPE_ACCESSIBILITY_OVERLAY cannot host an IME window on Android, so a real
     *  focusable Activity opens the keyboard and sends to MiniBot / AI reliably. */
    private fun openMessenger(prefill: String = "") {
        val intent = Intent(ax, SteerActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        ).putExtra("prefill", prefill)
        runCatching { ax.startActivity(intent) }
    }

    private val bar = LinearLayout(ax).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
        setPadding(dp(10), dp(6), dp(6), dp(6))
        background = GradientDrawable().apply {
            setColor(0xe6101014.toInt())
            cornerRadius = dp(20).toFloat()
            setStroke(1, 0x55ffffff)
        }
        addView(input, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(send, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(message, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(lock, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(stop, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(collapse, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
    }

    /** 48dp collapsed edge pill; tap to expand, drag to reposition. */
    private val pill = TextView(ax).apply {
        text = "Joy"
        gravity = Gravity.CENTER
        textSize = 12f
        setTextColor(Color.WHITE)
        includeFontPadding = false
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xe6101014.toInt())
            setStroke(2, 0xff00c8ff.toInt())
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val root = FrameLayout(ax).apply {
        clipChildren = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(pill, dp(48), dp(48))
        addView(bar, MATCH_PARENT, WRAP_CONTENT)
    }

    private fun clampToScreen(p: WindowManager.LayoutParams) {
        val bounds = Compat.screenBounds(ax)
        p.x = p.x.coerceIn(0, (bounds.width() - p.width).coerceAtLeast(0))
        p.y = p.y.coerceIn(0, (bounds.height() - p.height).coerceAtLeast(0))
    }

    init {
        input.setOnEditorActionListener { _, _, _ -> send.performClick(); true }
        // Tap or drag the collapsed pill; when expanded, children keep their own taps.
        root.setOnTouchListener { v, event ->
            if (expanded) return@setOnTouchListener false
            val p = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragX = event.rawX
                    dragY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(event.rawX - dragX) > dp(6) ||
                        kotlin.math.abs(event.rawY - dragY) > dp(6)) {
                        p.x += (event.rawX - dragX).toInt()
                        p.y += (event.rawY - dragY).toInt()
                        clampToScreen(p)
                        dragX = event.rawX
                        dragY = event.rawY
                        moved = true
                        runCatching { wm.updateViewLayout(v, p) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) expand()
                    true
                }
                else -> false
            }
        }
        // Allow dragging the expanded bar by its background without stealing child taps.
        bar.setOnTouchListener { v, event ->
            if (!expanded) return@setOnTouchListener false
            val p = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { dragX = event.rawX; dragY = event.rawY; false }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(event.rawX - dragX) > dp(8) ||
                        kotlin.math.abs(event.rawY - dragY) > dp(8)) {
                        p.x += (event.rawX - dragX).toInt()
                        p.y += (event.rawY - dragY).toInt()
                        clampToScreen(p)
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
        if (root.parent != null) return
        val bounds = Compat.screenBounds(ax)
        val p = WindowManager.LayoutParams(dp(48), dp(48), TYPE_ACCESSIBILITY_OVERLAY,
            FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCH_MODAL or FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            // Below the status banner (topInset + 8dp + ~36-48dp banner height).
            x = (bounds.width() - dp(48) - dp(12)).coerceAtLeast(0)
            y = Compat.topInset(ax) + dp(64)
            title = "Joyride Control Pill"
            if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
        }
        params = p
        expanded = false
        pill.visibility = View.VISIBLE
        bar.visibility = View.GONE
        runCatching { wm.addView(root, p) }
    }

    fun expand() {
        val p = params ?: return
        if (root.parent == null || expanded) return
        expanded = true
        pill.visibility = View.GONE
        bar.visibility = View.VISIBLE
        val bounds = Compat.screenBounds(ax)
        p.width = minOf(bounds.width() - dp(24), dp(360))
        p.height = WRAP_CONTENT
        // Clear FLAG_NOT_FOCUSABLE while expanded (best-effort for the inline EditText).
        p.flags = (p.flags and FLAG_NOT_FOCUSABLE.inv()) or FLAG_NOT_TOUCH_MODAL
        clampToScreen(p)
        runCatching { wm.updateViewLayout(root, p) }
        input.post { input.requestFocus() }
        // Accessibility overlays cannot host the IME on Android: the real
        // Activity gives a guaranteed keyboard and MiniBot/AI send flow.
        openMessenger()
    }

    fun collapseToPill() {
        val p = params ?: return
        if (root.parent == null) return
        input.clearFocus()
        expanded = false
        bar.visibility = View.GONE
        pill.visibility = View.VISIBLE
        p.width = dp(48)
        p.height = dp(48)
        // Never steal focus or IME from the app while collapsed.
        p.flags = p.flags or FLAG_NOT_FOCUSABLE
        clampToScreen(p)
        runCatching { wm.updateViewLayout(root, p) }
    }

    fun setLocked(value: Boolean) {
        locked = value
        lock.text = if (value) "🔒" else "🔓"
    }

    fun hint(text: String) {
        input.hint = text.take(60)
    }

    override fun close() {
        expanded = false
        if (root.parent != null) runCatching { wm.removeViewImmediate(root) }
        params = null
    }
}
