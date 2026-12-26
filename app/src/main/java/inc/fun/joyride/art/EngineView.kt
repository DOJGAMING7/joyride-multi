package inc.`fun`.joyride.art

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import inc.`fun`.joyride.R
import inc.`fun`.joyride.agent.HotEngine
import inc.`fun`.joyride.agent.HotModules
import inc.`fun`.joyride.agent.JoySettings
import inc.`fun`.joyride.skydive.NativeDiagnostics
import inc.`fun`.joyride.skydive.SkydiveForeground
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Engine diagnostics + one-tap live draw / 10-finger touch proof. Plain Views + XML. */
internal class EngineView(context: Context, private val onBack: () -> Unit) : FrameLayout(context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val status: TextView
    private var busy = false

    init {
        LayoutInflater.from(context).inflate(R.layout.engine_view, this, true)
        findViewById<TextView>(R.id.engine_title).setOnClickListener { onBack() }
        status = findViewById(R.id.engine_status)
        findViewById<Button>(R.id.engine_restart).setOnClickListener {
            if (busy) return@setOnClickListener
            busy = true
            status.text = "Restarting QuickJS engine…"
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    SkydiveForeground.active?.restartEngine() ?: HotEngine.restart(context)
                }
                status.text = "$result\n${probeText()}"
                Toast.makeText(context, result.take(140), Toast.LENGTH_SHORT).show()
                busy = false
            }
        }
        findViewById<Button>(R.id.engine_probe).setOnClickListener {
            val result = probeText()
            status.text = result
            Toast.makeText(context, "Engine probe updated", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.engine_draw_test).setOnClickListener {
            val result = NativeDiagnostics.testDrawLines()
            status.text = "$result\n${probeText()}"
            Toast.makeText(context, result.take(140), Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.engine_touch_test).setOnClickListener {
            status.text = "Dispatching F1–F10 staggered touch test…"
            NativeDiagnostics.testTenFinger { result ->
                status.text = "$result\n${probeText()}"
                Toast.makeText(context, result.take(140), Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<Button>(R.id.engine_stop).setOnClickListener {
            val session = SkydiveForeground.active
            if (session != null) {
                session.end()
                status.text = "AI session stopped.\n${probeText()}"
                Toast.makeText(context, "AI session stopped", Toast.LENGTH_SHORT).show()
            } else {
                status.text = "No active AI session.\n${probeText()}"
            }
        }
        refresh()
    }

    fun refresh() {
        status.text = probeText()
    }

    private fun probeText(): String {
        val settings = JoySettings(context)
        val manifest = HotModules.manifest(context)
        val version = manifest?.optString("version", "?") ?: "none"
        val running = SkydiveForeground.active != null
        val last = settings.getFact("last_probe_result").take(160)
        val touchError = settings.getFact("last_touch_error").take(140)
        return buildString {
            append("QuickJS engine: ").append(if (HotEngine.status != "Not started") "RUNNING" else "STOPPED")
            append(" · AI session: ").append(if (running) "RUNNING" else "STOPPED")
            append('\n').append("Hot-module version: v").append(version)
            append('\n').append(HotEngine.status)
            append('\n').append("Manifest URL: ").append(settings.hotSyncUrl)
            if (last.isNotBlank()) append('\n').append("Last probe: ").append(last)
            if (touchError.isNotBlank()) append('\n').append("Last touch error: ").append(touchError)
            append('\n').append(NativeDiagnostics.overlayStatus())
        }
    }

    override fun onDetachedFromWindow() {
        scope.cancel()
        super.onDetachedFromWindow()
    }
}
