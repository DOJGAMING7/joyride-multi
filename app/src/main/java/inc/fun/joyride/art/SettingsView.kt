package inc.`fun`.joyride.art

import android.app.AlertDialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import inc.`fun`.joyride.R
import inc.`fun`.joyride.agent.HotModules
import inc.`fun`.joyride.agent.JoySettings
import inc.`fun`.joyride.agent.LlmProvider
import inc.`fun`.joyride.agent.LlmSettings

/** Settings (⚙️) after setup: hot-sync, instructions, personality, provider tags, toggles, workspace. */
internal class SettingsView(context: Context, private val llm: LlmSettings, private val actions: Actions) :
    ScrollView(context) {
    interface Actions {
        fun back()
        fun chooseProvider()
        fun changed()
        fun openEngine()
        fun openTools()
        fun openDrawGuide()
        fun openPreview()
        fun openChat()
        fun openHistory()
        fun openWorkspace()
    }

    private val joy = JoySettings(context)
    private var loaded = false
    private val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPagePadding(top = context.dp(4))
    }
    private val providers = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val hotSync = HotSyncBar(context)
    private val rules = EditText(context).apply {
        setText(joy.globalRules)
        hint = "Standing instructions prepended to every task…"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        minLines = 3
        maxLines = 8
        textSize = 15f
        setTextColor(ink)
        setHintTextColor(muted)
        setPadding(context.dp(14), context.dp(10), context.dp(14), context.dp(10))
        background = GradientDrawable().apply {
            cornerRadius = context.dp(14).toFloat()
            setColor(0xff1c1c1e.toInt())
        }
    }
    private val personality = Spinner(context).apply {
        val names = JoySettings.PERSONALITIES.keys.toList()
        adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, names)
        setSelection(names.indexOf(joy.personality).coerceAtLeast(0))
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, pos: Int, id: Long) {
                if (!loaded) return
                joy.personality = names[pos]
                actions.changed()
            }
        }
    }

    init {
        loaded = true
        addView(body, MATCH_PARENT, WRAP_CONTENT)
        body.addView(ImageButton(context).apply {
            setImageResource(R.drawable.back)
            contentDescription = "Back"
            background = null
            setOnClickListener { actions.back() }
        }, LayoutParams(context.dp(48), context.dp(48)).apply { marginStart = -context.dp(18) })
        body.addView(context.title("Settings"), MATCH_PARENT, WRAP_CONTENT)

        section("GitHub Hot-Sync") {
            addView(hotSync, MATCH_PARENT, WRAP_CONTENT)
        }
        section("Engine") {
            addView(context.label(HotModules.status(context), 13), MATCH_PARENT, WRAP_CONTENT)
            addView(context.pill("Open Engine · Status & Tests", true) { actions.openEngine() },
                LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(10) })
        }
        section("Tools") {
            val count = joy.getFact("installed_tools_count").ifBlank { "?" }
            addView(context.label("Installed tools: $count · ${
                joy.getFact("installed_tools").lineSequence().count { it.startsWith("[") }
            } ACTIVE", 13), MATCH_PARENT, WRAP_CONTENT)
            addView(context.pill("Open Tools · Registry & Quick Tests", false) { actions.openTools() },
                LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(10) })
        }
        section("DOJ-Tools · Screens") {
            val screens = listOf(
                "✏️ Draw Guide" to { actions.openDrawGuide() },
                "👁 Preview (0 touches)" to { actions.openPreview() },
                "💬 Chat" to { actions.openChat() },
                "🕘 History" to { actions.openHistory() },
                "📁 Workspace" to { actions.openWorkspace() }
            )
            for ((label, open) in screens) {
                addView(context.pill(label, false) { open() },
                    LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(8) })
            }
        }
        section("Global Rules / Instructions") {
            addView(rules, MATCH_PARENT, WRAP_CONTENT)
            addView(context.pill("Save Instructions", false) {
                joy.globalRules = rules.text.toString()
                Toast.makeText(context, "Instructions saved", Toast.LENGTH_SHORT).show()
                actions.changed()
            }, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(10) })
        }
        section("Personality") {
            addView(personality, MATCH_PARENT, WRAP_CONTENT)
        }
        section("Touch & Overlay") {
            addView(toggle("Touch-Shield (block accidental taps)", joy.touchShield) {
                joy.touchShield = it; actions.changed()
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(toggle("Canvas draw-lines & annotations", joy.overlayEnabled) {
                joy.overlayEnabled = it; actions.changed()
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(toggle("Tap ripples, trails & animations", joy.animationsEnabled) {
                joy.animationsEnabled = it; actions.changed()
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(toggle("Floating PiP text bar", joy.pipEnabled) {
                joy.pipEnabled = it
                inc.`fun`.joyride.skydive.SkydiveWindows.instance?.refreshIdlePip()
                actions.changed()
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(toggle("Voice input (optional)", joy.voiceEnabled) {
                joy.voiceEnabled = it; actions.changed()
            }, MATCH_PARENT, WRAP_CONTENT)
            addView(toggle("Learn Mode (record into Touch Memory)", joy.learnEnabled) {
                joy.learnEnabled = it; actions.changed()
            }, MATCH_PARENT, WRAP_CONTENT)
        }
        section("Provider Pool · Vision / Text-Only") {
            addView(providers, MATCH_PARENT, WRAP_CONTENT)
            addView(context.pill("Choose your AI", false) { actions.chooseProvider() },
                LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(10) })
            rebuildProviders()
        }
        section("Workspace") {
            val playbooks = joy.listPlaybooks()
            val facts = joy.listFacts()
            val modules = HotModules.installedFiles(context)
            val info = context.label("Playbooks: ${playbooks.size} · Facts: ${facts.size} · Hot files: ${modules.size}", 14)
            addView(info, MATCH_PARENT, WRAP_CONTENT)
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(context.pill("Playbooks", false) { showList("Playbooks", playbooks) { joy.getPlaybook(it) } },
                LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = context.dp(8) })
            row.addView(context.pill("Facts", false) { showList("Facts", facts) { joy.getFact(it) } },
                LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = context.dp(8) })
            row.addView(context.pill("Hot Files", false) { showSimple("Hot Modules", modules) },
                WRAP_CONTENT, WRAP_CONTENT)
            addView(row, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(10) })
            addView(context.pill("Clear Local Memory", false) {
                AlertDialog.Builder(context).setTitle("Clear all playbooks and facts?")
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("Clear") { _, _ -> joy.clearWorkspace(); actions.changed() }.show()
            }, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(10) })
        }
        section("About") {
            addView(context.label("Joyride Multi v0.3.3 · Hot ${HotModules.manifest(context)?.optString("version", "?") ?: "none"}", 13),
                MATCH_PARENT, WRAP_CONTENT)
            addView(context.label("DOJ-Engine (offline) · DOJ-Agent (INTERPRETER/FINDER/LEARNER) · " +
                "DOJ-Commander · DOJ-Tools · DOJ-Workspace", 12), MATCH_PARENT, WRAP_CONTENT)
        }
    }

    private fun rebuildProviders() {
        providers.removeAllViews()
        val order = llm.order()
        if (order.isEmpty()) {
            providers.addView(context.label("No AI configured yet.", 14))
            return
        }
        for (p in order) {
            val model = if (p == LlmProvider.CHATGPT) "ChatGPT Skydive" else llm.model(p)
            val cap = joy.capability(p.id, model)
            val isVision = if (cap == "auto") llm.vision(p) else cap == "vision"
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(6), 0, context.dp(6))
            }
            val text = context.label("${p.shortLabel} · ${model.take(40)}", 14, ink, 600).apply {
                gravity = Gravity.START
            }
            row.addView(text, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = context.dp(8) })
            val tag = context.pill(if (isVision) "Vision" else "Text-Only", !isVision) {
                joy.setCapability(p.id, model, if (isVision) "text" else "vision")
                rebuildProviders()
                actions.changed()
            }
            row.addView(tag, WRAP_CONTENT, WRAP_CONTENT)
            providers.addView(row, MATCH_PARENT, WRAP_CONTENT)
        }
    }

    private fun section(name: String, build: LinearLayout.() -> Unit) {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16), context.dp(14), context.dp(16), context.dp(16))
            background = GradientDrawable().apply {
                cornerRadius = context.dp(18).toFloat()
                setColor(0xff161618.toInt())
            }
            addView(context.label(name, 16, ink, 700).apply { gravity = Gravity.START },
                LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = context.dp(10) })
            build()
        }
        body.addView(card, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = context.dp(14) })
    }

    private fun toggle(name: String, checked: Boolean, on: (Boolean) -> Unit) =
        Switch(context).apply {
            text = name
            isChecked = checked
            textSize = 14f
            setTextColor(ink)
            minimumHeight = context.dp(44)
            setOnCheckedChangeListener { _, onChecked -> on(onChecked) }
        }

    private fun showSimple(title: String, items: List<String>) {
        val list = items.ifEmpty { listOf("(empty)") }.toTypedArray()
        AlertDialog.Builder(context).setTitle(title).setItems(list, null)
            .setPositiveButton(android.R.string.ok, null).show()
    }

    private fun showList(title: String, keys: List<String>, read: (String) -> String) {
        if (keys.isEmpty()) return showSimple(title, emptyList())
        AlertDialog.Builder(context).setTitle(title).setItems(keys.toTypedArray()) { _, which ->
            val key = keys[which]
            val scroll = ScrollView(context).apply {
                addView(context.label(read(key), 13, ink).apply {
                    gravity = Gravity.START
                    setPadding(context.dp(16), context.dp(12), context.dp(16), context.dp(12))
                })
            }
            AlertDialog.Builder(context).setTitle(key).setView(scroll)
                .setPositiveButton(android.R.string.ok, null).show()
        }.setPositiveButton(android.R.string.ok, null).show()
    }
}
