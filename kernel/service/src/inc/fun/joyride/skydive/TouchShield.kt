package inc.`fun`.joyride.skydive

import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.*
import inc.`fun`.joyride.Compat

/**
 * Transparent WindowManager layer that blocks accidental human taps during an agent
 * gesture while leaving the floating PiP bar above it clickable.
 * Yields for ~50ms around dispatchGesture so Android delivers the stroke to the target app.
 */
internal class TouchShield(private val ax: SkydiveWindows) : AutoCloseable {
    private val wm = ax.getSystemService(WindowManager::class.java)!!
    private val main = Handler(Looper.getMainLooper())
    private val view = View(ax).apply {
        setBackgroundColor(Color.TRANSPARENT)
        isClickable = true
        setOnTouchListener { _, _ -> true }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    private var params: WindowManager.LayoutParams? = null
    private var enabled = false
    private val restore = Runnable { if (enabled) applyFlags(notTouchable = false) }

    private fun layout(): WindowManager.LayoutParams {
        val bounds = Compat.screenBounds(ax)
        // Strictly FLAG_NOT_TOUCHABLE until the user manually locks; never blocks taps by default.
        val base = FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCHABLE or FLAG_LAYOUT_IN_SCREEN
        val p = if (Build.VERSION.SDK_INT >= 30)
            WindowManager.LayoutParams(MATCH_PARENT, MATCH_PARENT, TYPE_ACCESSIBILITY_OVERLAY,
                base, PixelFormat.TRANSLUCENT).apply {
                setFitInsetsTypes(0)
                layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        else WindowManager.LayoutParams(bounds.width(), bounds.height(), TYPE_ACCESSIBILITY_OVERLAY,
            base or FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.START
        p.title = "Joyride Touch Shield"
        return p
    }

    private fun applyFlags(notTouchable: Boolean) {
        val p = params ?: return
        if (view.parent == null) return
        p.flags = if (notTouchable)
            p.flags or FLAG_NOT_TOUCHABLE
        else p.flags and FLAG_NOT_TOUCHABLE.inv()
        runCatching { wm.updateViewLayout(view, p) }
    }

    fun setEnabled(on: Boolean) {
        if (on == enabled) return
        enabled = on
        main.removeCallbacks(restore)
        if (on) {
            if (view.parent == null) {
                params = layout()
                runCatching { wm.addView(view, params) }
            }
            applyFlags(false)
        } else if (view.parent != null) {
            runCatching { wm.removeViewImmediate(view) }
        }
    }

    /** Temporarily lets touches through during a gesture, then re-locks. */
    fun yield(ms: Long = 50) {
        if (!enabled) return
        applyFlags(true)
        main.removeCallbacks(restore)
        main.postDelayed(restore, ms)
    }

    override fun close() {
        enabled = false
        main.removeCallbacks(restore)
        if (view.parent != null) runCatching { wm.removeViewImmediate(view) }
    }
}
