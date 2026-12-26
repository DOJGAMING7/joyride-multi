package inc.`fun`.joyride.art

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import inc.`fun`.joyride.agent.HotEngine
import inc.`fun`.joyride.agent.HotModules
import inc.`fun`.joyride.agent.JoySettings
import inc.`fun`.joyride.skydive.SkydiveForeground
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** GitHub Raw Manifest URL -> Install (QuickJS-validated) -> Restart Engine (<1s). */
internal class HotSyncBar(context: Context) : LinearLayout(context) {
    private val settings = JoySettings(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val url = EditText(context).apply {
        setText(settings.hotSyncUrl)
        hint = "https://raw.githubusercontent.com/.../hot_modules/manifest.json"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        isSingleLine = true
        textSize = 14f
        setTextColor(ink)
        setHintTextColor(muted)
        minimumHeight = context.dp(48)
        setPadding(context.dp(14), context.dp(10), context.dp(14), context.dp(10))
        background = GradientDrawable().apply {
            cornerRadius = context.dp(14).toFloat()
            setColor(0xff1c1c1e.toInt())
        }
    }
    private val install = context.pill("Install", true) { install() }
    private val restart = context.pill("Restart Engine", false) { restart() }
    private val status = context.label(HotModules.status(context), 14).apply {
        gravity = Gravity.START
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }

    init {
        orientation = VERTICAL
        addView(context.label("GitHub Raw Manifest URL", 14, ink, 600).apply {
            gravity = Gravity.START
        }, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = context.dp(6) })
        addView(url, MATCH_PARENT, WRAP_CONTENT)
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            addView(install, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = context.dp(10) })
            addView(restart, WRAP_CONTENT, WRAP_CONTENT)
        }
        addView(actions, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(10) })
        addView(status, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(10) })
    }

    fun refresh() {
        url.setText(settings.hotSyncUrl)
        status.text = HotModules.status(context)
    }

    /** Standard ~2-second Android Toast proving the exact installed hot-engine version. */
    private fun engineToast() {
        val version = HotModules.manifest(context)?.optString("version", "").orEmpty()
        val message = if (version.isNotEmpty()) "JoyEngine v$version Ready" else "JoyEngine Ready"
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    private fun install() {
        val address = url.text.toString().trim()
        if (address.isEmpty()) {
            Toast.makeText(context, "Paste a GitHub Raw manifest URL first.", Toast.LENGTH_SHORT).show()
            return
        }
        install.isEnabled = false
        status.text = "Downloading and validating JS/JSON…"
        scope.launch {
            val result = HotModules.install(context, address)
            val engine = if (!result.startsWith("Install failed"))
                withContext(Dispatchers.IO) { HotEngine.restart(context) } else ""
            status.text = listOf(result, engine).filter { it.isNotEmpty() }.joinToString("\n")
            if (!result.startsWith("Install failed")) engineToast()
            install.isEnabled = true
        }
    }

    private fun restart() {
        restart.isEnabled = false
        status.text = "Restarting QuickJS engine…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                SkydiveForeground.active?.restartEngine() ?: HotEngine.restart(context)
            }
            status.text = "$result\n${HotModules.status(context)}"
            engineToast()
            restart.isEnabled = true
        }
    }
}
