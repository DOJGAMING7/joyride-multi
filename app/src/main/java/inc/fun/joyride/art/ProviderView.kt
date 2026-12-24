package inc.`fun`.joyride.art

import android.app.AlertDialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Switch
import android.widget.TextView
import inc.`fun`.joyride.R
import inc.`fun`.joyride.agent.Credentials
import inc.`fun`.joyride.agent.Endpoint
import inc.`fun`.joyride.agent.LlmClient
import inc.`fun`.joyride.agent.LlmConfig
import inc.`fun`.joyride.agent.LlmProvider
import inc.`fun`.joyride.agent.LlmSettings

/** Choose which AI drives the phone. Nothing is stored until Save. */
internal class ProviderView(context: Context, private val settings: LlmSettings, private val actions: Actions) :
    LinearLayout(context) {
    interface Actions {
        fun back()
        fun open(url: String)
        fun useChatGpt()
        /** Ask the model for one word. Null means it answered. */
        fun test(config: LlmConfig, done: (String?) -> Unit)
        fun models(config: LlmConfig, done: (List<LlmClient.Model>?, String?) -> Unit)
        fun save(config: LlmConfig)
    }

    private var provider = settings.provider
    private var busy = false
    private var dialog: AlertDialog? = null

    private val choice = context.pill("", false) { chooseProvider() }
    private val about = context.label("").apply { accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE }
    private val url = field(R.string.server_address, InputType.TYPE_TEXT_VARIATION_URI)
    private val key = field(R.string.api_key, InputType.TYPE_TEXT_VARIATION_PASSWORD)
    private val getKey = link(R.string.get_api_key) { provider.keyUrl?.let(actions::open) }
    private val model = field(R.string.model_name, InputType.TYPE_TEXT_VARIATION_URI)
    private val browse = link(R.string.browse_models) { loadModels() }
    private val pictures = toggle(R.string.send_screenshots)
    private val aloud = toggle(R.string.speak_replies).apply { isChecked = settings.speak }
    private val form = LinearLayout(context).apply { orientation = VERTICAL }
    private val status = context.label("").apply { accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE }
    private val primary = context.pill("") { submit() }
    private val anyway = context.pill(context.getString(R.string.save_anyway), false) { config()?.let(actions::save) }

    init {
        orientation = VERTICAL
        setPagePadding(top = context.dp(4))
        addView(ImageButton(context).apply {
            setImageResource(R.drawable.back)
            contentDescription = "Back"
            background = null
            setOnClickListener { actions.back() }
        }, LayoutParams(context.dp(48), context.dp(48)).apply { marginStart = -context.dp(18) })
        addView(context.title(context.getString(R.string.choose_ai)), MATCH_PARENT, WRAP_CONTENT)
        addView(choice, row(20))
        addView(about, row(14))
        form.addView(url, row(14))
        form.addView(key, row(14))
        form.addView(getKey, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        form.addView(model, row(6))
        form.addView(browse, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        form.addView(pictures, row(6))
        form.addView(aloud, row(6))
        addView(form, MATCH_PARENT, WRAP_CONTENT)
        addView(View(context), LayoutParams(MATCH_PARENT, 0, 1f))
        addView(status, row(16))
        addView(primary, row(16))
        addView(anyway, row(12))
        select(if (provider == LlmProvider.CHATGPT) LlmProvider.ANTHROPIC else provider)
    }

    private fun row(top: Int) = LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(top) }

    private fun field(hintText: Int, variation: Int) = EditText(context).apply {
        setHint(hintText)
        inputType = InputType.TYPE_CLASS_TEXT or variation or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        // Keep keys out of password managers and keyboards' learned words.
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
        imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        isSingleLine = true
        textSize = 16f
        setTextColor(ink)
        setHintTextColor(muted)
        minimumHeight = context.dp(52)
        setPadding(context.dp(16), context.dp(12), context.dp(16), context.dp(12))
        background = GradientDrawable().apply {
            cornerRadius = context.dp(14).toFloat()
            setColor(0xff1c1c1e.toInt())
        }
    }

    private fun link(words: Int, tap: () -> Unit) =
        context.label(context.getString(words), color = 0xff67b3ff.toInt(), weight = 600).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(44)
            setPadding(context.dp(4), 0, context.dp(16), 0)
            setOnClickListener { tap() }
        }

    private fun toggle(words: Int) = Switch(context).apply {
        setText(words)
        textSize = 15f
        setTextColor(ink)
        minimumHeight = context.dp(48)
    }

    private fun select(next: LlmProvider) {
        provider = next
        val api = next != LlmProvider.CHATGPT
        choice.text = context.getString(R.string.provider_choice, next.label)
        about.text = if (api) context.getString(R.string.provider_notice,
            if (next == LlmProvider.CUSTOM) context.getString(R.string.your_server) else next.label)
            else context.getString(R.string.sharing_notice)
        form.visibility = if (api) VISIBLE else GONE
        url.visibility = if (next == LlmProvider.CUSTOM) VISIBLE else GONE
        url.setText(settings.baseUrl(next))
        key.setText("")
        key.setHint(when {
            settings.hasKey(next) -> R.string.api_key_saved
            next == LlmProvider.CUSTOM -> R.string.api_key_optional
            else -> R.string.api_key
        })
        getKey.visibility = if (next.keyUrl != null) VISIBLE else GONE
        model.setText(settings.model(next))
        pictures.isChecked = settings.vision(next)
        show("")
    }

    private fun show(message: String, canKeep: Boolean = false) {
        status.text = message
        status.visibility = if (message.isEmpty()) GONE else VISIBLE
        anyway.visibility = if (canKeep && !busy) VISIBLE else GONE
        primary.text = context.getString(when {
            busy -> R.string.testing
            provider == LlmProvider.CHATGPT -> R.string.use_chatgpt
            else -> R.string.save_and_test
        })
        primary.isEnabled = !busy
        primary.alpha = if (busy) .6f else 1f
        choice.isEnabled = !busy
        browse.isEnabled = !busy
    }

    private fun chooseProvider() {
        val list = LlmProvider.entries
        dialog = AlertDialog.Builder(context).setTitle(R.string.choose_ai)
            .setSingleChoiceItems(list.map { it.label }.toTypedArray(), list.indexOf(provider)) { shown, index ->
                shown.dismiss()
                select(list[index])
            }.show()
    }

    /** The form as entered, or null after explaining what is wrong. */
    private fun config(needsModel: Boolean = true): LlmConfig? {
        fun wrong(message: Int): LlmConfig? {
            show(context.getString(message))
            return null
        }
        val address = if (provider == LlmProvider.CUSTOM) Endpoint.clean(url.text.toString()) ?: return wrong(R.string.bad_address)
            else provider.baseUrl
        val typed = key.text.toString().trim()
        if (!Credentials.validKey(typed)) return wrong(R.string.bad_key)
        val secret = typed.ifEmpty { settings.key(provider) }
        if (secret.isEmpty() && provider != LlmProvider.CUSTOM) return wrong(R.string.missing_key)
        val name = model.text.toString().trim()
        if (needsModel && !Credentials.validModel(name)) return wrong(R.string.bad_model)
        return LlmConfig(provider, address, name, secret, pictures.isChecked, aloud.isChecked)
    }

    private fun submit() {
        if (busy) return
        if (provider == LlmProvider.CHATGPT) return actions.useChatGpt()
        val config = config() ?: return
        busy = true
        show("")
        actions.test(config) { problem ->
            busy = false
            if (isAttachedToWindow) {
                if (problem == null) actions.save(config) else show(problem, canKeep = true)
            }
        }
    }

    private fun loadModels() {
        val config = config(needsModel = false) ?: return
        if (busy) return
        busy = true
        show(context.getString(R.string.loading_models))
        actions.models(config) { list, problem ->
            busy = false
            if (isAttachedToWindow) {
                show(problem.orEmpty())
                if (list != null) chooseModel(list)
            }
        }
    }

    private fun chooseModel(all: List<LlmClient.Model>) {
        val filter = field(R.string.search_models, InputType.TYPE_TEXT_VARIATION_FILTER)
        val list = ListView(context)
        var shown = all
        fun refill() {
            val words = filter.text.toString().trim().lowercase().split(' ').filter { it.isNotEmpty() }
            shown = all.filter { model -> words.all { it in model.id.lowercase() } }
            list.adapter = ArrayAdapter(context, android.R.layout.simple_list_item_1, shown.map {
                if (it.vision == false) context.getString(R.string.text_only_model, it.id) else it.id
            })
        }
        refill()
        filter.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = refill()
        })
        val body = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(context.dp(16), context.dp(8), context.dp(16), 0)
            addView(filter, MATCH_PARENT, WRAP_CONTENT)
            addView(list, MATCH_PARENT, context.dp(360))
        }
        val picker = AlertDialog.Builder(context).setTitle(R.string.browse_models).setView(body)
            .setNegativeButton(android.R.string.cancel, null).show()
        dialog = picker
        list.setOnItemClickListener { _, _, position, _ ->
            shown.getOrNull(position)?.let {
                model.setText(it.id)
                if (it.vision == false) pictures.isChecked = false
            }
            picker.dismiss()
        }
    }

    override fun onDetachedFromWindow() {
        dialog?.dismiss()
        super.onDetachedFromWindow()
    }
}
