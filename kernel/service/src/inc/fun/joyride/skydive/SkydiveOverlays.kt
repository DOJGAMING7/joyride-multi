package inc.`fun`.joyride.skydive

import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.*
import android.view.WindowManager.LayoutParams.*
import android.widget.*
import inc.`fun`.joyride.Compat
import inc.`fun`.joyride.R
import inc.`fun`.joyride.agent.JoySettings
import org.json.JSONObject
import kotlin.math.roundToInt

/** The cursor, ink and messages never intercept user touches. */
internal class SkydiveOverlays(private val ax: SkydiveWindows, announcementMs: Long) : AutoCloseable {
    private val wm = ax.getSystemService(WindowManager::class.java)!!
    private fun dp(v: Int) = (v * ax.resources.displayMetrics.density).roundToInt()
    private fun layout(w: Int, h: Int, flags: Int) = WindowManager.LayoutParams(w, h, TYPE_ACCESSIBILITY_OVERLAY,
        FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN or flags, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 30) {
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            // Before Android 11 only this flag lets an overlay reach under the system bars.
            this.flags = this.flags or FLAG_LAYOUT_NO_LIMITS
            if (Build.VERSION.SDK_INT >= 28)
                layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
    // Without limits, older releases need the exact screen size to keep picture and touch aligned.
    private fun fullScreen(): WindowManager.LayoutParams {
        val flags = FLAG_NOT_TOUCHABLE or FLAG_KEEP_SCREEN_ON
        if (Build.VERSION.SDK_INT >= 30) return layout(MATCH_PARENT, MATCH_PARENT, flags)
        val bounds = Compat.screenBounds(ax)
        return layout(bounds.width(), bounds.height(), flags)
    }
    private val topInset = Compat.topInset(ax)
    private val banner = SkydiveAnnouncement(ax, announcementMs)
    private val ink = SkydiveInk(ax)
    private val canvas = JoyOverlayCanvas(ax)
    private var shield: TouchShield? = null
    private var pip: PipBar? = null
    private val pointer = SkydivePointer(ax)
    private val layer = FrameLayout(ax).apply {
        clipChildren = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(canvas, MATCH_PARENT, MATCH_PARENT)
        addView(ink, MATCH_PARENT, MATCH_PARENT)
        addView(pointer, MATCH_PARENT, MATCH_PARENT)
        addView(banner, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { setMargins(dp(16), topInset + dp(8), dp(16), dp(48)) })
    }
    init {
        pointer.connecting()
        wm.addView(layer, fullScreen())
    }

    fun connected(voice: Boolean) {
        if (voice) pointer.greet() else pointer.finishConnecting()
    }

    fun resized() {
        if (Build.VERSION.SDK_INT < 30 && layer.parent != null) wm.updateViewLayout(layer, fullScreen())
    }

    // Keep our own caption out of the picture an AI provider receives.
    fun hideCaption(hidden: Boolean) {
        banner.translationX = if (hidden) 2f * maxOf(layer.width, layer.height) else 0f
    }

    fun dismissGreeting() = pointer.dismissGreeting()

    fun announce(value: String) = banner.show(value).also { if (it) pointer.dismissGreeting() }

    fun draw(params: JSONObject, width: Int, height: Int): Boolean {
        if (!layer.isAttachedToWindow) return false
        if (params.optBoolean("clear")) {
            ink.clear()
            banner.dismiss()
            return true
        }
        return ink.add(params, width, height).also { if (it) pointer.dismissGreeting() }
    }

    fun canvasLayer() = canvas

    /** One-tap visible draw proof, also saved as a fact by SkydiveForeground. */
    fun testDrawLines(): String {
        val result = canvas.selfTest()
        banner.translationX = 2f * maxOf(layer.width, layer.height)
        return result
    }

    fun diagnostics(): String = canvas.diagnostics() + " · overlayWindow=${layer.isAttachedToWindow}"

    fun applySettings() {
        val settings = JoySettings(ax)
        canvas.setDrawEnabled(settings.overlayEnabled)
        canvas.setAnimations(settings.animationsEnabled)
        // TouchShield stays strictly FLAG_NOT_TOUCHABLE (detached/unlocked) by default.
        // Only an explicit manual tap on the PiP lock icon may enable it.
        val running = SkydiveForeground.active != null
        if (!running) {
            pip?.close()
            pip = null
            shield?.close()
            shield = null
            ax.refreshIdlePip()
            return
        }
        ax.closeIdlePip()
        setTouchLock(false)
        if (settings.pipEnabled && pip == null)
            startPip({ SkydiveForeground.active?.steer(it) }, { setTouchLock(it) }) { SkydiveForeground.active?.end() }
        else if (!settings.pipEnabled) pip?.close().also { pip = null }
    }

    fun setTouchLock(on: Boolean) {
        val s = shield ?: TouchShield(ax).also { shield = it }
        s.setEnabled(on)
        JoySettings(ax).saveFact("touch_shield_state", if (on) "ON" else "OFF")
        pip?.setLocked(on)
    }

    fun yieldTouch(ms: Long = 50) = shield?.yield(ms)

    fun startPip(onSteer: (String) -> Unit, onLock: (Boolean) -> Unit, onStop: () -> Unit) {
        pip?.close()
        pip = PipBar(ax, onSteer, onLock, onStop).apply {
            setLocked(JoySettings(ax).touchShield)
            show()
        }
    }

    fun point(x: Float, y: Float, press: Boolean, travelMs: Long = 100) {
        pointer.point(x, y, press, travelMs)
    }

    fun targetChanged(available: Boolean) {
        ink.clear()
        pointer.targetChanged(available)
        banner.dismiss()
    }

    fun showEndPill(message: String): Boolean {
        if (SkydiveWindows.instance !== ax || layer.parent == null ||
            ax.getSystemService(android.app.KeyguardManager::class.java)!!.isKeyguardLocked ||
            !ax.getSystemService(android.os.PowerManager::class.java)!!.isInteractive) return false
        close()
        val icon = ax.getDrawable(R.drawable.cursor)!!.apply { setBounds(0, 0, dp(18), dp(18)) }
        val notice = TextView(ax).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            background = GradientDrawable().apply {
                setColor(0xff101014.toInt())
                cornerRadius = dp(32).toFloat()
                setStroke(maxOf(1, dp(1) - 1), 0x55ffffff)
            }
            text = message
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            includeFontPadding = false
            gravity = Gravity.CENTER
            setCompoundDrawables(icon, null, null, null)
            compoundDrawablePadding = dp(7)
            setPadding(dp(17), dp(8), dp(17), dp(8))
            minimumHeight = dp(36)
        }
        wm.addView(notice, layout(WRAP_CONTENT, WRAP_CONTENT, FLAG_NOT_TOUCHABLE).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = topInset + dp(6)
            title = "Joyride session end"
        })
        ax.keepEndPill(notice, 5_000L)
        return true
    }

    override fun close() {
        pip?.close()
        pip = null
        shield?.close()
        shield = null
        targetChanged(false)
        if (layer.parent != null) wm.removeViewImmediate(layer)
    }
}
