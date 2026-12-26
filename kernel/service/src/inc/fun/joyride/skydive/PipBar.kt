package inc.`fun`.joyride.skydive

import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.*
import android.widget.FrameLayout
import android.widget.TextView
import inc.`fun`.joyride.Compat
import inc.`fun`.joyride.agent.JoySettings
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Compact 48dp draggable edge pill for an active or idle session. Tap opens the small
 * 320dp floating PipExpandedActivity (TYPE_ACCESSIBILITY_OVERLAY cannot host an IME),
 * so the target app stays visible and the AI session survives successive instructions.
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
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private val slop = ViewConfiguration.get(ax).scaledTouchSlop
    private val longPress = Runnable { onStop() }
    private val ui = Handler(Looper.getMainLooper())

    private fun dp(v: Int) = (v * ax.resources.displayMetrics.density).roundToInt()

    private val pill = TextView(ax).apply {
        text = if (JoySettings(ax).learnEnabled) "Joy ●" else "Joy"
        gravity = Gravity.CENTER
        textSize = 12f
        setTextColor(Color.WHITE)
        includeFontPadding = false
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xe61e1e1e.toInt())
            setStroke(2, 0xff2196f3.toInt())
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val root = FrameLayout(ax).apply {
        clipChildren = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(pill, dp(48), dp(48))
    }

    private fun clampToScreen(p: WindowManager.LayoutParams) {
        val bounds = Compat.screenBounds(ax)
        p.x = p.x.coerceIn(0, (bounds.width() - p.width).coerceAtLeast(0))
        p.y = p.y.coerceIn(0, (bounds.height() - p.height).coerceAtLeast(0))
    }

    private fun openMessenger() {
        val intent = Intent(ax, PipExpandedActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        )
        runCatching { ax.startActivity(intent) }
    }

    init {
        // Tap-vs-drag slop separation: a tap (< slop) always opens the typing window.
        root.setOnTouchListener { v, event ->
            val p = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragX = event.rawX
                    dragY = event.rawY
                    downX = event.rawX
                    downY = event.rawY
                    moved = false
                    ui.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop) {
                        ui.removeCallbacks(longPress)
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
                    ui.removeCallbacks(longPress)
                    if (!moved) openMessenger()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(longPress)
                    true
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
        pill.text = label()
        runCatching { wm.addView(root, p) }
    }

    private fun label() = when {
        JoySettings(ax).learnEnabled -> if (locked) "Joy ●🔒" else "Joy ●"
        locked -> "Joy 🔒"
        else -> "Joy"
    }

    fun expand() = openMessenger()

    fun collapseToPill() {
        pill.text = label()
    }

    fun setLocked(value: Boolean) {
        locked = value
        pill.text = label()
    }

    fun hint(text: String) {
        pill.text = text.take(16).ifBlank { label() }
    }

    fun refresh() {
        pill.text = label()
    }

    override fun close() {
        ui.removeCallbacks(longPress)
        if (root.parent != null) runCatching { wm.removeViewImmediate(root) }
        params = null
    }
}
