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
import inc.`fun`.joyride.R
import inc.`fun`.joyride.agent.Credentials
import inc.`fun`.joyride.agent.Endpoint
import inc.`fun`.joyride.agent.LlmClient
import inc.`fun`.joyride.agent.LlmConfig
import inc.`fun`.joyride.agent.LlmProvider
import inc.`fun`.joyride.agent.LlmSettings
import inc.`fun`.joyride.agent.LocalServers
import inc.`fun`.joyride.agent.OnPhoneModels

/** Choose which AI drives the phone, and which ones stand by. Nothing is stored until it passes a test. */
internal class ProviderView(context: Context, private val settings: LlmSettings, private val actions: Actions) :
    LinearLayout(context) {
    interface Actions {
        /** Whether the current main AI already works, so another one can stand behind it. */
        val mainReady: Boolean
        fun back()
        fun open(url: String)
        fun useChatGpt()
        /** Ask the model for one word. Null means it answered. */
        fun test(config: LlmConfig, done: (String?) -> Unit)
        fun models(config: LlmConfig, done: (List<LlmClient.Model>?, String?) -> Unit)
        fun findServers(done: (List<LocalServers.Found>) -> Unit)
        fun pickModelFile()
        fun save(config: LlmConfig, main: Boolean)
    }

    private val phone = OnPhoneModels(context)
    private var provider = settings.provider
    private var phoneModel = settings.model(LlmProvider.ON_PHONE)
    private var busy = false
    private var importing = false
    private var dialog: AlertDialog? = null
    private val poll = Runnable { showPhone() }

    private val choice = context.pill("", false) { chooseProvider() }
    private val about = context.label("").apply { accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE }
    private val find = link(R.string.find_server) { findServer() }
    private val url = field(R.string.server_address, InputType.TYPE_TEXT_VARIATION_URI)
    private val key = field(R.string.api_key, InputType.TYPE_TEXT_VARIATION_PASSWORD)
    private val getKey = link(R.string.get_api_key) { provider.keyUrl?.let(actions::open) }
    private val model = field(R.string.model_name, InputType.TYPE_TEXT_VARIATION_URI)
    private val browse = link(R.string.browse_models) { loadModels() }
    private val phoneChoice = context.pill("", false) { choosePhoneModel() }
    private val phoneStatus = context.label("").apply { accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE }
    private val phoneDelete = link(R.string.phone_delete) {
        phone.remove(phoneModel)
        showPhone()
    }
    private val pictures = toggle(R.string.send_screenshots)
    private val aloud = toggle(R.string.speak_replies).apply { isChecked = settings.speak }
    private val auto = toggle(R.string.auto_switch).apply {
        isChecked = settings.autoSwitch
        setOnCheckedChangeListener { _, on ->
            settings.autoSwitch = on
            showOrder()
        }
    }
    private val order = context.label("", 14)
    private val status = context.label("").apply { accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE }
    private val primary = context.pill("") { submit(main = true) }
    private val backup = context.pill(context.getString(R.string.save_as_backup), false) { submit(main = false) }
    private val anyway = context.pill(context.getString(R.string.save_anyway), false) { config()?.let { actions.save(it, main = true) } }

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
        addView(find, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(url, row(14))
        addView(key, row(14))
        addView(getKey, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(model, row(6))
        addView(browse, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(phoneChoice, row(14))
        addView(phoneStatus, row(10))
        addView(phoneDelete, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(pictures, row(6))
        addView(aloud, row(6))
        addView(auto, row(6))
        addView(order, row(4))
        addView(View(context), LayoutParams(MATCH_PARENT, 0, 1f))
        addView(status, row(16))
        addView(primary, row(16))
        addView(backup, row(12))
        addView(anyway, row(12))
        select(if (provider == LlmProvider.CHATGPT) LlmProvider.GEMINI else provider)
    }

    private fun row(top: Int) = LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(top) }

    private fun View.shown(on: Boolean) { visibility = if (on) VISIBLE else GONE }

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
        val chatGpt = next == LlmProvider.CHATGPT
        val local = next == LlmProvider.ON_PHONE
        val server = next == LlmProvider.CUSTOM
        val online = !chatGpt && !local
        choice.text = context.getString(R.string.provider_choice, next.label)
        about.text = when {
            chatGpt -> context.getString(R.string.sharing_notice)
            local -> context.getString(if (phone.supported) R.string.phone_notice else R.string.phone_unsupported)
            server -> context.getString(R.string.server_notice)
            else -> context.getString(R.string.provider_notice, next.label)
        }
        find.shown(server)
        url.shown(server)
        url.setText(settings.baseUrl(next))
        key.shown(online)
        key.setText("")
        key.setHint(when {
            settings.hasKey(next) -> R.string.api_key_saved
            server -> R.string.api_key_optional
            else -> R.string.api_key
        })
        getKey.shown(next.keyUrl != null)
        model.shown(online)
        model.setText(settings.model(next))
        browse.shown(online)
        phoneChoice.shown(local && phone.supported)
        pictures.shown(!chatGpt)
        pictures.isChecked = settings.vision(next)
        aloud.shown(!chatGpt)
        show("")
        showPhone()
        showOrder()
    }

    private fun showOrder() {
        // The line as it will be once this provider is saved.
        val line = settings.order()
        val local = provider == LlmProvider.ON_PHONE || (provider == LlmProvider.CUSTOM &&
            Endpoint.clean(url.text.toString())?.let { !it.startsWith("https") } == true)
        order.shown(auto.isChecked)
        order.text = when {
            local && settings.provider == provider -> context.getString(R.string.auto_switch_local)
            line.size > 1 -> context.getString(R.string.auto_switch_order, line.joinToString(" → ") { it.shortLabel })
            else -> context.getString(R.string.auto_switch_none)
        }
    }

    private val hasMain get() = settings.provider != provider && actions.mainReady

    private fun show(message: String, canKeep: Boolean = false) {
        status.text = message
        status.shown(message.isNotEmpty())
        val local = provider == LlmProvider.ON_PHONE
        val waiting = local && !phone.ready(phoneModel)
        anyway.shown(canKeep && !busy && !local)
        backup.shown(!busy && !waiting && provider != LlmProvider.CHATGPT && hasMain && (!local || phone.supported))
        primary.text = context.getString(when {
            busy -> R.string.testing
            provider == LlmProvider.CHATGPT -> R.string.use_chatgpt
            else -> R.string.save_and_test
        })
        primary.shown(!local || phone.supported)
        primary.isEnabled = !busy
        primary.alpha = if (busy) .6f else 1f
        for (control in listOf(choice, browse, find, phoneChoice)) control.isEnabled = !busy
    }

    /** Refreshes itself while a download runs. */
    private fun showPhone() {
        removeCallbacks(poll)
        val local = provider == LlmProvider.ON_PHONE && phone.supported
        phoneStatus.shown(local)
        phoneDelete.shown(false)
        if (!local) return
        val picked = OnPhoneModels.choices.firstOrNull { it.id == phoneModel }
        phoneChoice.text = context.getString(R.string.phone_model,
            if (picked == null) context.getString(R.string.phone_model_own) else describe(picked))
        if (importing) {
            phoneStatus.setText(R.string.phone_importing)
            primary.isEnabled = false
            return
        }
        when (val state = phone.state(phoneModel)) {
            is OnPhoneModels.State.Ready -> {
                phoneStatus.setText(R.string.phone_ready)
                phoneDelete.shown(!busy)
                if (!busy) show(status.text.toString())
            }
            is OnPhoneModels.State.Loading -> {
                phoneStatus.text = context.getString(if (state.waiting) R.string.phone_waiting else R.string.phone_loading, state.percent)
                primary.setText(R.string.phone_cancel)
                postDelayed(poll, 1000)
            }
            else -> {
                phoneStatus.text = if (state is OnPhoneModels.State.Failed) state.message else context.getString(R.string.phone_missing)
                primary.setText(if (picked == null) R.string.phone_model_own else R.string.phone_download)
            }
        }
    }

    private fun describe(it: OnPhoneModels.Choice) =
        context.getString(R.string.phone_model_choice, it.id, OnPhoneModels.gb(it.bytes).toString(), it.memoryGb)

    private fun choosePhoneModel() {
        val list = OnPhoneModels.choices.map { describe(it) } + context.getString(R.string.phone_model_own)
        dialog = AlertDialog.Builder(context).setTitle(R.string.on_phone_models)
            .setItems(list.toTypedArray()) { _, index ->
                phoneModel = OnPhoneModels.choices.getOrNull(index)?.id ?: OnPhoneModels.OWN
                show("")
                showPhone()
                if (phoneModel == OnPhoneModels.OWN && !phone.ready(phoneModel)) actions.pickModelFile()
            }.show()
    }

    /** One button that downloads, cancels or picks a file, until a model is in place. */
    private fun preparePhone() {
        val picked = OnPhoneModels.choices.firstOrNull { it.id == phoneModel } ?: return actions.pickModelFile()
        if (phone.state(picked.id) is OnPhoneModels.State.Loading) {
            phone.remove(picked.id)
            return showPhone()
        }
        fun start(anyNetwork: Boolean) {
            try {
                phone.download(picked, anyNetwork)
                show("")
            } catch (e: Exception) { show(e.message.orEmpty()) }
            showPhone()
        }
        val text = context.getString(R.string.phone_download_text, OnPhoneModels.gb(picked.bytes).toString()) +
            if (phone.enoughMemory(picked)) "" else "\n\n" + context.getString(R.string.phone_low_memory, picked.memoryGb)
        dialog = AlertDialog.Builder(context).setTitle(context.getString(R.string.phone_download_title, picked.id)).setMessage(text)
            .setPositiveButton(R.string.wifi_only) { _, _ -> start(false) }
            .setNeutralButton(R.string.any_network) { _, _ -> start(true) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    fun importing(on: Boolean, problem: String? = null) {
        importing = on
        show(problem.orEmpty())
        showPhone()
    }

    private fun findServer() {
        if (busy) return
        busy = true
        show(context.getString(R.string.finding_server))
        actions.findServers { found ->
            busy = false
            if (!isAttachedToWindow) return@findServers
            show(if (found.isEmpty()) context.getString(R.string.no_server) else "")
            fun use(server: LocalServers.Found) {
                url.setText(server.url)
                chooseModel(server.models.map { LlmClient.Model(it, null) })
            }
            if (found.size == 1) use(found.single())
            else if (found.isNotEmpty()) dialog = AlertDialog.Builder(context).setTitle(R.string.find_server)
                .setItems(found.map { context.getString(R.string.server_found, it.name, it.url) }.toTypedArray()) { _, index -> use(found[index]) }
                .show()
        }
    }

    private fun chooseProvider() {
        val list = LlmProvider.entries
        dialog = AlertDialog.Builder(context).setTitle(R.string.choose_ai)
            .setSingleChoiceItems(list.map {
                if (settings.isSetUp(it)) context.getString(R.string.saved_mark, it.label) else it.label
            }.toTypedArray(), list.indexOf(provider)) { shown, index ->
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
        if (provider == LlmProvider.ON_PHONE)
            return LlmConfig(provider, "", phoneModel, "", pictures.isChecked, aloud.isChecked)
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

    private fun submit(main: Boolean) {
        if (busy || importing) return
        if (provider == LlmProvider.CHATGPT) return actions.useChatGpt()
        if (provider == LlmProvider.ON_PHONE && !phone.ready(phoneModel)) return preparePhone()
        val config = config() ?: return
        busy = true
        show("")
        actions.test(config) { problem ->
            busy = false
            if (!isAttachedToWindow) return@test
            if (problem != null) return@test show(problem, canKeep = true)
            actions.save(config, main)
            if (!main) {
                key.setText("")
                select(provider)
                show(context.getString(R.string.backup_added))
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

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        showPhone()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(poll)
        dialog?.dismiss()
        super.onDetachedFromWindow()
    }
}
