package inc.`fun`.joyride.skydive

import android.accessibilityservice.AccessibilityService
import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.os.*
import android.util.Log
import android.widget.Toast
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import inc.`fun`.joyride.Compat
import inc.`fun`.joyride.MainActivity
import inc.`fun`.joyride.R
import inc.`fun`.joyride.StartWidget
import inc.`fun`.joyride.agent.AgentPeer
import inc.`fun`.joyride.agent.HotEngine
import inc.`fun`.joyride.agent.HotModules
import inc.`fun`.joyride.agent.JoySettings
import inc.`fun`.joyride.agent.LlmPlan
import inc.`fun`.joyride.agent.LlmSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

class SkydiveForeground : android.app.Service() {
    companion object {
        private val current = MutableStateFlow<SkydiveForeground?>(null)
        val session = current.asStateFlow()
        val active get() = current.value
    }
    private val main = Handler(Looper.getMainLooper())
    private val timing by lazy { JSONObject(assets.open("skydive/timing.json").bufferedReader()
        .use { it.readText() }) }
    private val transport get() = timing.getJSONObject("transport")
    val handshake get() = transport.getInt("skydiveHandshakeMs")
    private val deadline = Runnable { end("Connection timed out") }
    private val start = SystemClock.elapsedRealtime()
    private lateinit var ax: SkydiveWindows
    private lateinit var screen: Rect
    private var controls: SkydiveOverlays? = null
    private var gesture: SkydiveGesture? = null
    private var peer: SessionPeer? = null
    private var microphone: SessionMicrophone? = null
    // Kept only until it is used. Android accepts a screen sharing grant once.
    private var grant: Pair<Intent, String>? = null
    internal val muted get() = microphone?.muted
    private var target: SkydiveWindows.Target? = null
    private var serial = 0L
    private var touches = 0
    private var w = 0
    private var h = 0
    private var count = 0
    // Use the encoder clock. Main-thread delivery can batch several callbacks.
    private var secondStart = 0L
    private var inSecond = 0
    private var peak = 0
    @Volatile var generation = -1L
        private set
    private var receiverRegistered = false
    private val locked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = end("Screen locked")
    }
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") { end(); stopSelf(); return START_NOT_STICKY }
        if (active != null) return START_NOT_STICKY
        val projection = intent?.let { IntentCompat.getParcelableExtra(it, "projection", Intent::class.java) }
        val task = intent?.getStringExtra("task")
        val access = SkydiveWindows.instance
        if (access == null || task == null || projection == null) { stopSelf(); return START_NOT_STICKY }
        val plan = LlmSettings(this).plan()
        ax = access
        ax.dismissEndAlert()
        ax.closeIdlePip()
        val manager = getSystemService(NotificationManager::class.java)!!
        manager.createNotificationChannel(NotificationChannel("session", getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, javaClass).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, "session").setSmallIcon(R.drawable.notification_cursor)
            .setContentTitle(getString(R.string.session_active)).setContentText("Tap to stop sharing and control")
            .setContentIntent(stop).setOngoing(true).build()
        val audio = if (task.isEmpty()) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        // Drops the service types that this Android version does not know.
        ServiceCompat.startForeground(this, 1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or audio)
        microphone = if (task.isEmpty()) SessionMicrophone(
            record = { enabled, applied -> peer?.setRecording(enabled, applied) },
            status = { if (active === this) MainActivity.update(getString(it)) }
        ) else null
        current.value = this
        // Only the system can send this broadcast, so older releases need no flag.
        val off = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(locked, off, RECEIVER_NOT_EXPORTED)
        else registerReceiver(locked, off)
        receiverRegistered = true
        try {
            screen = Compat.screenBounds(ax)
            controls = SkydiveOverlays(ax, timing.getJSONObject("overlay").getLong("announcementMs"))
            controls?.applySettings()
            Thread { HotEngine.restart(this) }.start()
            gesture = SkydiveGesture(ax, screen, controls!!, timing.getJSONObject("input").getLong("skydiveHoldMs"))
            MainActivity.update(getString(R.string.connecting))
            StartWidget.refresh(this)
            check(ax.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME))
            if (plan == null) grant = projection to task
            peer = (if (plan == null) SkydivePeer(this, task, projection, captureSize())
                else AgentPeer(this, ax, task, projection, captureSize(), plan)).also { it.start() }
            main.postDelayed(deadline, handshake.toLong())
            main.postDelayed({ end(getString(R.string.pill_timeout), timedOut = true) },
                transport.getLong(if (plan == null) "skydiveCallMs" else "agentCallMs"))
        } catch (_: Exception) { end("Could not start screen sharing. Check app control and try again.") }
        return START_NOT_STICKY
    }

    fun connected(voice: Boolean) {
        if (active !== this) return
        main.removeCallbacks(deadline)
        controls?.connected(voice)
        controls?.applySettings()
        if (voice) microphone?.connect() else MainActivity.update(getString(R.string.working))
        observe()
        Log.i("Joyride", "Connected in ${SystemClock.elapsedRealtime()-start} ms")
    }

    /** Hand the session to the user's next AI. Only possible before Skydive starts sharing the screen. */
    internal fun skydiveLimited(message: String, sharing: Boolean) {
        if (active !== this) return
        val unused = grant.takeIf { !sharing }
        grant = null
        val plan: LlmPlan? = if (unused == null) null else LlmSettings(this).afterSkydive()
        if (unused == null || plan == null) return end(message)
        peer?.close()
        main.removeCallbacks(deadline)
        main.postDelayed(deadline, handshake.toLong())
        try {
            peer = AgentPeer(this, ax, unused.second, unused.first, captureSize(), plan).also { it.start() }
            caption(getString(R.string.skydive_switched, plan.main.provider.shortLabel))
        } catch (_: Exception) { end(message) }
    }

    internal fun setMicrophoneMuted(value: Boolean) {
        if (active === this) microphone?.mute(value)
    }

    /** Mid-task instruction from the floating PiP bar, SteerActivity or a hot module.
     *  Local MiniBot commands execute in <10ms; everything else goes to the AI pool. */
    fun steer(text: String): String {
        if (active !== this || text.isBlank()) return "No active AI session."
        val local = runCatching { localCommand(text) }.getOrNull()
        val reply = if (local != null) {
            caption("MiniBot: " + local.take(100))
            "MiniBot: ${local.take(240)}"
        } else {
            peer?.steer(text.take(2000))
            caption("Steer: " + text.take(100))
            "Sent to AI: ${text.take(180)}"
        }
        main.post { Toast.makeText(this, reply.take(140), Toast.LENGTH_SHORT).show() }
        return reply
    }

    /** Native fast-path commands plus QuickJS JoyMiniBot router. Null means cloud fallback. */
    private fun localCommand(text: String): String? {
        val low = text.trim().lowercase()
        if (low == "stop" || low.startsWith("stop ai") || low.startsWith("stop session")) {
            end()
            return "AI session stopped."
        }
        if (low.contains("engine status") || low.contains("engine probe")) return engineProbe()
        if (low.contains("list tools") || low.contains("show tools")) return toolsSummary()
        if (low.contains("draw test") || low.contains("test draw")) return NativeDiagnostics.testDrawLines()
        if (low.contains("10-finger") || low.contains("test touch") || low.contains("multi-touch test")) {
            NativeDiagnostics.testTenFinger { result ->
                main.post { Toast.makeText(this, result.take(140), Toast.LENGTH_SHORT).show() }
            }
            return "F1-F10 touch test started — watch the screen."
        }
        // Native skip list: offline engine / FIXER / trust commands must NEVER fall
        // through to peer.steer() (LLM) when QuickJS fails or stalls.
        val localOnly = low.startsWith("chess") || low.contains("chess demo") || low == "demo chess" ||
            low.startsWith("fixer ") || low == "fixer" || low.startsWith("trust ") ||
            low.contains("engine status") || low.contains("engine probe")
        val quoted = JSONObject.quote(text)
        val code = "JSON.stringify({reply: (typeof JoyMiniBot !== 'undefined' " +
            "? JoyMiniBot.handle($quoted) : null)})"
        val raw = runCatching { HotEngine.evaluate(code, "steer.js") }.getOrNull()
        if (raw == null || raw.startsWith("JS error:") || raw == "Engine not started") {
            val reason = "localCommand eval failed: ${(raw ?: "null").take(300)}"
            JoySettings(this).saveFact("last_steer_error", reason)
            return if (localOnly) "Engine error — $reason" else null
        }
        val reply = runCatching { JSONObject(raw).optString("reply") }.getOrNull()
            ?.takeIf { it.isNotBlank() && it != "null" }
        if (reply == null && localOnly) {
            val reason = "No MiniBot reply for local-only command: ${text.take(120)}"
            JoySettings(this).saveFact("last_steer_error", reason)
            return "Engine error — $reason"
        }
        return reply
    }

    fun toolsSummary(): String {
        val tools = JoySettings(this).getFact("installed_tools")
        return if (tools.isNotBlank()) tools.take(4000) else "No installed_tools fact yet — Restart Engine."
    }

    fun engineProbe(): String {
        val manifest = HotModules.manifest(this)
        val version = manifest?.optString("version", "?") ?: "none"
        val settings = JoySettings(this)
        val axInfo = if (::ax.isInitialized) " · gestures=${ax.canPerformGestures()}" else ""
        val probe = "Engine RUNNING · Hot v$version · ${HotEngine.status} · " +
            "${controls?.diagnostics() ?: "overlay stopped"}$axInfo · ${settings.hotSyncUrl}"
        settings.saveFact("last_probe_result", probe)
        return probe
    }

    /** Foreground package for per-app Workspace / board_layout.json identity. */
    fun currentPackage(): String = runCatching { ax.target()?.app }.getOrNull().orEmpty()

    /** Truthful overlay diagnostics (attached, enabled, capture size, shapes). */
    fun overlayStatus(): String = controls?.diagnostics() ?: "No overlay window attached"

    private fun recordOverlayError(reason: String) {
        JoySettings(this).saveFact("last_overlay_draw_error", reason.take(400))
    }

    fun setTouchLock(on: Boolean) {
        if (active !== this) return
        val settings = JoySettings(this)
        settings.touchShield = on
        settings.saveFact("touch_shield_state", if (on) "ON" else "OFF")
        controls?.setTouchLock(on)
    }

    fun restartEngine(): String {
        val result = HotEngine.restart(this)
        JoySettings(this).saveFact("last_probe_result", result)
        caption("Engine: $result")
        return result
    }

    suspend fun askVision(prompt: String): String =
        if (active === this) peer?.askVision(prompt) ?: "No active AI session." else "No active session."

    suspend fun askTextParallel(prompts: List<String>): String =
        if (active === this) peer?.askTextParallel(prompts) ?: "[]" else "[]"

    private fun captureSize() = SkydiveVideo.captureSize(screen.width(), screen.height())

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::screen.isInitialized) observe()
    }

    fun observe() {
        if (active !== this) return
        val bounds = Compat.screenBounds(ax)
        val resized = bounds != screen
        val next = runCatching { ax.target() }.getOrNull()
        if (!resized && target == next) return
        if (resized) {
            // The gesture mapper shares this Rect. Invalidate old coordinates even
            // when the same app and focused view survive rotation.
            screen.set(bounds)
            w = 0
            h = 0
            peer?.resize(captureSize())
            controls?.resized()
        }
        controls?.targetChanged(next != null)
        target = next
        interruptInput()
    }

    /** One observation. A slow model may still act on it after harmless changes in the same window. */
    internal data class Scene(val generation: Long, val window: Int, val app: String, val keyboard: Int?, val touches: Int)

    internal fun scene(): Scene? {
        observe()
        val seen = target ?: return null
        return Scene(generation, seen.id, seen.app, seen.keyboard, touches)
    }

    internal val bounds get() = Rect(screen)

    internal fun caption(text: String) { controls?.announce(text) }

    internal fun hideCaption(hidden: Boolean) { controls?.hideCaption(hidden) }

    fun touched() {
        touches++
        interruptInput()
    }

    fun interruptInput() {
        generation = if (target == null) -1L else ++serial
        gesture?.cancel()
        peer?.interrupt()
    }

    fun frame(epoch: Long, stamp: Long, width: Int, height: Int): Boolean {
        if (active !== this || epoch != generation || epoch < 0) return false
        // The encoder can still have a picture from the previous orientation queued.
        if ((width > height) != (screen.width() > screen.height())) return false
        if (w != 0 && (w != width || h != height)) {
            end("Video resolution changed")
            return false
        }
        w = width
        h = height
        if (stamp - secondStart >= 1000) {
            secondStart = stamp
            inSecond = 0
        }
        peak = maxOf(peak, ++inSecond)
        if (++count == 1) Log.i("Joyride", "First picture ${w}x$h in ${SystemClock.elapsedRealtime()-start} ms")
        return true
    }

    fun dispatch(method: String, p: JSONObject, done: (Boolean) -> Unit) {
        if (active !== this) return done(false)
        if (method == "drag" && p.optString("phase") == "cancel") {
            gesture?.cancel(p.optLong("gesture_id", -1))
            return done(true)
        }
        val passive = method.startsWith("overlay_") || method == "touch_lock" || method == "multi_touch" ||
            method == "steer" || method == "task_launch" || method == "hot_reload" || method == "js_call"
        if (passive) {
            when (method) {
                "overlay_line", "overlay_circle", "overlay_ripple", "overlay_finger", "overlay_thinking" -> {
                    val cw = if (w != 0) w else screen.width()
                    val ch = if (h != 0) h else screen.height()
                    val canvas = controls?.canvasLayer()
                    val ok = canvas?.from(p, cw, ch) == true && canvas.isAttachedToWindow
                    if (!ok) recordOverlayError("$method: overlay detached or draw disabled")
                    done(ok)
                }
                "overlay_arrows" -> {
                    val cw = if (w != 0) w else screen.width()
                    val ch = if (h != 0) h else screen.height()
                    val canvas = controls?.canvasLayer()
                    val ok = canvas?.fromArrows(p.optJSONArray("arrows"), cw, ch) == true &&
                        canvas.isAttachedToWindow
                    if (!ok) recordOverlayError("overlay_arrows: overlay detached or draw disabled")
                    done(ok)
                }
                "overlay_clear" -> done(controls?.canvasLayer()?.let { it.clear(); it.isAttachedToWindow } == true)
                "touch_lock" -> { setTouchLock(p.optBoolean("enabled", true)); done(true) }
                "multi_touch" -> {
                    // Do not block on target == null: dispatchGesture can still reach the
                    // foreground app, and SkydiveGesture now records any cancellation reason.
                    observe()
                    controls?.yieldTouch(60)
                    gesture?.multiTouch(p) { ok -> done(ok); controls?.yieldTouch(50) }
                        ?: done(false)
                }
                "steer" -> {
                    // Already inside QuickJS: forward to the AI pool without re-entering MiniBot.
                    val text = p.optString("text").take(2000)
                    peer?.steer(text)
                    caption("Steer: " + text.take(100))
                    done(true)
                }
                "task_launch" -> { MainActivity.launchTask(p.optString("text")); done(true) }
                "hot_reload" -> { Thread { HotEngine.restart(this) }.start(); done(true) }
                "js_call" -> {
                    val code = p.optString("code")
                    Thread {
                        val result = HotEngine.evaluate(code, "bridge.js")
                        main.post { caption(result.take(140)); done(true) }
                    }.start()
                }
                else -> done(false)
            }
            return
        }
        observe()
        val window = target ?: return done(false)
        if (p.optLong("input_window", -1) != generation || w == 0) return done(false)
        // Shortcuts and typing can start an action without moving the pointer.
        if (method == "press_key" || method == "type_text") controls?.dismissGreeting()
        try {
            when (method) {
                "skydive_label" -> done(controls?.announce(p.getString("text")) == true)
                "skydive_ink" -> done(controls?.draw(p, w, h) == true)
                "type_text" -> done(SkydiveEditor.apply(ax, window, p, p.getString("text")))
                "press_key" -> done(when (p.getString("key").lowercase()) {
                    "back","esc","escape","browser_back","browserback","alt+left" ->
                        ax.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    "spotlight" -> {
                        val home = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                        val pkg = home?.activityInfo?.packageName ?: return done(false)
                        ax.startActivity(Intent(Intent.ACTION_ALL_APPS).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        true
                    }
                    else -> SkydiveEditor.apply(ax, window, p, null)
                })
                else -> {
                    controls?.yieldTouch(60)
                    gesture!!.apply(method, p, w, h) { ok -> done(ok); controls?.yieldTouch(50) }
                }
            }
        } catch (_: Exception) { done(false) }
    }

    fun end(reason: String? = null, timedOut: Boolean = false, accessDenied: Boolean = false) {
        if (active !== this) return
        current.value = null
        ax.clearBinding()
        grant = null
        generation = -1
        main.removeCallbacksAndMessages(null)
        gesture?.cancel()
        if (receiverRegistered) {
            receiverRegistered = false
            runCatching { unregisterReceiver(locked) }
        }
        peer?.close()
        val pillShown = try {
            timedOut && reason != null && controls?.showEndPill(reason) == true
        } catch (e: RuntimeException) {
            Log.w("Joyride", "Could not show timeout message", e)
            false
        }
        // Detach active PipBar, TouchShield and overlays, then show the idle PiP channel.
        controls?.close()
        ax.refreshIdlePip()
        StartWidget.refresh(this)
        if (reason == null && count > 0) StartWidget.sessionCompleted(this)
        if (accessDenied) {
            MainActivity.skydiveDenied()
            // We sent the user home for startup. Don't interrupt another app
            // if they moved on while waiting for the server.
            runCatching {
                val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                val launcher = packageManager.resolveActivity(home, 0)?.activityInfo?.packageName
                if (launcher != null && ax.target()?.app == launcher) {
                    ax.startActivity(Intent(ax, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }.onFailure { Log.w("Joyride", "Could not return to Joyride") }
        } else MainActivity.update(reason.orEmpty())
        val message = reason ?: "Session ended"
        if (reason != null && !pillShown && !accessDenied) Toast.makeText(this, reason, Toast.LENGTH_SHORT).show()
        Log.i("Joyride", "$message · $count usable frames · peak $peak in one second")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onDestroy() { end(); super.onDestroy() }
}
