package inc.`fun`.joyride.agent

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import inc.`fun`.joyride.MainActivity
import inc.`fun`.joyride.R
import inc.`fun`.joyride.skydive.SessionPeer
import inc.`fun`.joyride.skydive.SkydiveForeground
import inc.`fun`.joyride.skydive.SkydiveWindows
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/** Drives a session with a model reached by API key. Touches go through the same guarded gestures as Skydive. */
internal class AgentPeer(
    private val owner: SkydiveForeground, private val ax: SkydiveWindows, private val task: String,
    private val permission: Intent, @Volatile private var size: Pair<Int, Int>, private val plan: LlmPlan,
) : SessionPeer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val settings = JoySettings(owner.applicationContext)
    @Volatile private var lastLook: Look? = null
    private val router = LlmRouter(plan, LlmSettings(owner.applicationContext), open = { config ->
        openRunner(owner.applicationContext, config, patient = !plan.autoSwitch)
    }, models = { LlmClient(it, retries = 0).models() }, switched = { from, to, why ->
        if (why != null) scope.launch { phone.caption(switchCaption(from, to, why)) }
    })
    private val voice = task.isEmpty()
    private val speech = AgentVoice(owner.applicationContext, plan.main.speak)
    private val recording = MutableStateFlow(false)
    private val phone = Phone()
    private val loop = AgentLoop(phone, onFailure = { reason ->
        val pkg = lastLook?.app.orEmpty()
        settings.saveLesson(pkg, reason)
    }) { messages ->
        // The call blocks. close() cancels it, so ending a session never waits for a reply.
        withContext(Dispatchers.IO) {
            val extra = settings.contextFor(lastLook?.app.orEmpty())
            val answer = router.complete({ AgentLoop.system(AgentLoop.usesGrid(it.model), extra) }, messages)
            Reply(answer.text, AgentLoop.usesGrid(answer.config.model))
        }
    }
    @Volatile private var grabber: ScreenGrabber? = null
    @Volatile private var closed = false

    private suspend fun <T> main(body: suspend () -> T): T = withContext(Dispatchers.Main) { body() }

    private suspend fun finish(reason: String?, pill: Boolean = false) = main {
        if (!closed) owner.end(reason?.take(200), timedOut = pill)
    }

    override fun start() {
        scope.launch {
            try {
                grabber = ScreenGrabber(owner, permission, size) {
                    scope.launch { finish(null) }
                }
                if (closed) { grabber?.close(); return@launch }
                grabber?.resize(size) // The phone may have rotated during startup.
                main { if (!closed) owner.connected(voice) }
                if (voice) converse() else once()
            } catch (e: CancellationException) { throw e }
            catch (e: LlmException) { finish(e.message) }
            catch (e: AgentVoice.Unavailable) { finish(e.message) }
            catch (e: Exception) {
                // The class name is enough to debug with. A message could hold screen text.
                Log.w("Joyride", "Agent failed: " + e.javaClass.simpleName)
                finish("Something went wrong. Try again.")
            }
        }
    }

    private suspend fun once() {
        val outcome = loop.run(task)
        val text = if (outcome is Outcome.Question) owner.getString(R.string.typed_question, outcome.text) else outcome.text
        phone.caption(text)
        main { speech.say(text) }
        finish(text, pill = true)
    }

    private suspend fun converse() {
        var silent = 0
        while (true) {
            recording.first { it }
            if (silent == 0) phone.caption(owner.getString(R.string.listening_caption))
            val said = main { if (recording.value) speech.listen() else null }
            if (said == null) {
                // Being muted is a choice, not silence.
                if (recording.value && ++silent >= MAX_SILENCE) return finish(owner.getString(R.string.silence_ended))
                continue
            }
            silent = 0
            if (said.lowercase().trim('.', '!', ' ') in stopWords) return finish(null)
            phone.caption("“$said”")
            main { if (!closed) MainActivity.update(owner.getString(R.string.working)) }
            val outcome = loop.run(said)
            phone.caption(outcome.text)
            main {
                speech.say(outcome.text)
                if (!closed) MainActivity.update(owner.getString(
                    if (recording.value) R.string.listening else R.string.microphone_muted))
            }
        }
    }

    // Every action already rechecks the window. There is no queued input to discard.
    override fun interrupt() {}

    override fun steer(text: String) = loop.steer(text)

    override suspend fun askVision(prompt: String): String = withContext(Dispatchers.IO) {
        val messages = listOf(Message(Role.USER, prompt.take(8000), lastLook?.image))
        val extra = settings.contextFor(lastLook?.app.orEmpty())
        router.complete({ AgentLoop.system(AgentLoop.usesGrid(it.model), extra) }, messages).text
    }

    /** Runs parallel text-only sub-agents against fast non-vision models in the saved pool. */
    override suspend fun askTextParallel(prompts: List<String>): String = withContext(Dispatchers.IO) {
        if (prompts.isEmpty()) return@withContext "[]"
        val textConfigs = plan.configs.filter {
            !it.vision || settings.capability(it.provider.id, it.model) == "text"
        }
        val pool = textConfigs.ifEmpty { listOf(plan.main) }
        val answers = coroutineScope {
            prompts.take(8).mapIndexed { index, prompt ->
                async {
                    val cfg = pool[index % pool.size]
                    val runner = openRunner(owner.applicationContext, cfg, patient = false)
                    try {
                        runner.complete("Answer briefly and directly, with no JSON or preamble.",
                            listOf(Message(Role.USER, prompt.take(8000))))
                    } catch (e: Exception) {
                        "Error: ${e.message ?: e.javaClass.simpleName}"
                    } finally {
                        runner.cancel()
                    }
                }
            }.awaitAll()
        }
        JSONArray(answers).toString()
    }

    override fun setRecording(enabled: Boolean, applied: () -> Unit) {
        recording.value = enabled
        if (!enabled) speech.stopListening()
        applied()
    }

    override fun resize(next: Pair<Int, Int>) {
        size = next
        scope.launch { runCatching { grabber?.resize(next) } }
    }

    override fun close() {
        closed = true
        scope.cancel()
        speech.close()
        Thread({
            router.close()
            grabber?.close()
        }, "Joyride-agent-close").start()
    }

    private fun switchCaption(from: LlmConfig, to: LlmConfig, why: Failure): String {
        val reason = owner.getString(when (why) {
            Failure.LIMIT -> R.string.switched_limit
            Failure.CREDIT -> R.string.switched_credit
            Failure.AUTH -> R.string.switched_key
            else -> R.string.switched_other
        }, from.model)
        val next = if (from.provider == to.provider) to.model else "${to.provider.shortLabel}, ${to.model}"
        return owner.getString(R.string.switched_to, reason, next)
    }

    private class Seen(val scene: SkydiveForeground.Scene, val nodes: Map<Int, AccessibilityNodeInfo>)

    private inner class Phone : AgentPhone {
        override suspend fun look(): Look? {
            val started = SystemClock.uptimeMillis()
            val until = started + 6_000
            while (true) {
                val before = main { if (closed) null else owner.scene() }
                if (before == null) {
                    // No window has focus for a moment while one app replaces another.
                    if (closed || SystemClock.uptimeMillis() - started > 2_500) return null
                    delay(250)
                    continue
                }
                val picture = size
                val sees = router.vision
                val shot = if (sees) capture() else null
                val screen = main { owner.bounds }
                val text = withContext(Dispatchers.IO) {
                    val window = ax.windows.firstOrNull { it.id == before.window }
                    ScreenText.read(window?.root, screen, picture.first, picture.second)
                }
                val seen = main {
                    val after = if (closed) null else owner.scene()
                    val same = after != null && after.window == before.window && after.app == before.app && picture == size &&
                        (shot == null || (shot.width == picture.first && shot.height == picture.second))
                    // Registers the picture size that dispatch() measures coordinates against.
                    if (same && owner.frame(after.generation, SystemClock.elapsedRealtime(), picture.first, picture.second))
                        Seen(after, text.nodes) else null
                }
                val late = SystemClock.uptimeMillis() > until
                if (seen != null && (shot != null || !sees || late)) {
                    val look = Look(seen.scene.app, picture.first, picture.second, text.nodes.keys, text.listing, shot?.jpeg, seen)
                    lastLook = look
                    return look
                }
                if (late) return null
                delay(300)
            }
        }

        private suspend fun capture(): ScreenGrabber.Shot? {
            main { owner.hideCaption(true) }
            try {
                delay(90) // Let one clean frame through.
                return withContext(Dispatchers.IO) { grabber?.shot() }
            } finally {
                withContext(NonCancellable + Dispatchers.Main) { owner.hideCaption(false) }
            }
        }

        override suspend fun caption(text: String) = main { if (!closed && text.isNotBlank()) owner.caption(text) }

        override suspend fun act(action: AgentAction, look: Look): String? {
            val seen = look.handle as Seen
            val problem = when (action) {
                is AgentAction.Tap -> tap(action.at, action.long, look, seen)
                is AgentAction.Type -> type(action, look, seen)
                is AgentAction.Key -> if (send("press_key", JSONObject().put("key", action.key), seen, keyboard = false)) null
                    else "No text field accepted that key. Tap the button on the screen or keyboard instead."
                is AgentAction.Scroll -> scroll(action, look, seen)
                is AgentAction.Swipe -> if (drag(action.x, action.y, action.toX, action.toY, seen)) null else MOVED
                is AgentAction.Global -> global(action.name)
                is AgentAction.OpenApp -> open(action.name)
                is AgentAction.MultiTouch -> if (send("multi_touch", JSONObject(action.strokesJson), seen,
                    keyboard = false)) null else "The multi-cursor request was rejected."
                else -> null
            }
            delay(if (action is AgentAction.OpenApp) 1600L else 800L)
            return problem
        }

        /** Same window, app and layout as in the picture. Unrelated focus changes are harmless. */
        private fun current(seen: Seen, keyboard: Boolean): Long? {
            val now = owner.scene() ?: return null
            val then = seen.scene
            if (now.window != then.window || now.app != then.app) return null
            if (keyboard && (now.keyboard != then.keyboard || now.touches != then.touches)) return null
            return now.generation
        }

        private suspend fun send(method: String, params: JSONObject, seen: Seen, keyboard: Boolean): Boolean = main {
            val done = CompletableDeferred<Boolean>()
            val generation = if (closed) null else current(seen, keyboard)
            if (generation == null) false else {
                owner.dispatch(method, params.put("input_window", generation)) { done.complete(it) }
                withTimeoutOrNull(5_000) { done.await() } ?: false
            }
        }

        /** Where the element is now. A list can move while the model thinks. */
        private suspend fun locate(id: Int, look: Look, seen: Seen): Rect? = withContext(Dispatchers.IO) {
            val node = seen.nodes[id] ?: return@withContext null
            if (!node.refresh() || !node.isVisibleToUser) return@withContext null
            val screen = main { owner.bounds }
            val box = Rect().also(node::getBoundsInScreen)
            if (!box.intersect(screen)) return@withContext null
            val sx = look.width.toFloat() / screen.width()
            val sy = look.height.toFloat() / screen.height()
            Rect((box.left * sx).toInt(), (box.top * sy).toInt(), (box.right * sx).toInt(), (box.bottom * sy).toInt())
        }

        private suspend fun tap(at: Spot, long: Boolean, look: Look, seen: Seen): String? {
            val box = at.element?.let { locate(it, look, seen) ?: return MOVED }
            val x = (box?.centerX() ?: at.x).coerceIn(0, look.width - 1)
            val y = (box?.centerY() ?: at.y).coerceIn(0, look.height - 1)
            val params = JSONObject().put("x", x).put("y", y).put("mouse_button", if (long) "right" else "left")
            // A live element is already verified. A bare point is only as good as the picture.
            return if (send("click", params, seen, keyboard = box == null)) null else MOVED
        }

        private suspend fun type(action: AgentAction.Type, look: Look, seen: Seen): String? {
            if (action.at != null) {
                tap(action.at, false, look, seen)?.let { return it }
                withTimeoutOrNull(2_000) { while (!editing()) delay(100) }
            }
            if (!editing()) return "No editable text field is focused. Tap the text field first. Password fields are off limits."
            // Search boxes often open a second window of the same app. Type there.
            val now = main { owner.scene() }?.takeIf { it.app == seen.scene.app } ?: return MOVED
            val field = Seen(now, emptyMap())
            val typed = send("type_text", JSONObject().put("text", action.text).put("replace", action.clear), field, keyboard = false)
            if (!typed) return "The field didn't accept the text."
            if (!action.submit) return null
            delay(300)
            return if (send("press_key", JSONObject().put("key", "enter"), field, keyboard = false)) null
                else "The text was typed, but Enter isn't available here. Tap the search, send or keyboard action button."
        }

        private suspend fun editing() = withContext(Dispatchers.IO) {
            val field = ax.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            field != null && field.isEditable && !field.isPassword
        } || main { owner.scene() != null && ax.hasTextInput }

        private suspend fun scroll(action: AgentAction.Scroll, look: Look, seen: Seen): String? {
            val whole = Rect(0, look.height / 6, look.width, look.height * 5 / 6)
            val area = if (action.element == null) whole else locate(action.element, look, seen) ?: return MOVED
            val dx = area.width() * 3 / 10
            val dy = area.height() * 3 / 10
            val x = area.centerX().coerceIn(1, look.width - 2)
            val y = area.centerY().coerceIn(1, look.height - 2)
            // The finger moves against the direction the content is read in.
            val ok = when (action.direction) {
                "down" -> drag(x, y + dy, x, y - dy, seen)
                "up" -> drag(x, y - dy, x, y + dy, seen)
                "right" -> drag(x + dx, y, x - dx, y, seen)
                else -> drag(x - dx, y, x + dx, y, seen)
            }
            return if (ok) null else MOVED
        }

        private suspend fun drag(x: Int, y: Int, toX: Int, toY: Int, seen: Seen) = send("drag",
            JSONObject().put("from_x", x).put("from_y", y).put("to_x", toX).put("to_y", toY), seen, keyboard = false)

        private suspend fun global(name: String): String? = main {
            val id = when (name) {
                "back" -> AccessibilityService.GLOBAL_ACTION_BACK
                "home" -> AccessibilityService.GLOBAL_ACTION_HOME
                "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
                "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                else -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            }
            if (!closed && ax.performGlobalAction(id)) null else "Android refused that button."
        }

        private suspend fun open(name: String): String? = withContext(Dispatchers.IO) {
            val packages = owner.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = packages.queryIntentActivities(launcher, 0)
                .map { it.loadLabel(packages).toString() to it.activityInfo.packageName }
                .filter { it.second != owner.packageName }.distinctBy { it.second }
            val match = AppNames.pick(name, apps)
                ?: return@withContext "No app is called \"$name\". Installed apps: " +
                    apps.map { it.first }.sorted().take(80).joinToString()
            val start = packages.getLaunchIntentForPackage(match) ?: return@withContext "That app can't be opened."
            main {
                if (closed) return@main null
                try {
                    ax.startActivity(start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    null
                } catch (_: RuntimeException) { "That app can't be opened." }
            }
        }
    }

    private companion object {
        const val MAX_SILENCE = 12
        const val MOVED = "The screen changed before the touch. Look at the new screen."
        val stopWords = setOf("stop", "stop joyride", "end session", "goodbye", "good bye", "bye", "exit")
    }
}

internal fun openRunner(context: Context, config: LlmConfig, patient: Boolean): Runner =
    if (config.provider == LlmProvider.ON_PHONE) OnPhoneEngine(context, config)
    else LlmClient(config, retries = if (patient) 3 else 1, patient = patient)

internal object AppNames {
    /** Exact name, then prefix, then any part. Shorter names win, so "Chrome" beats "Chrome Beta". */
    fun pick(wanted: String, apps: List<Pair<String, String>>): String? {
        val name = simple(wanted)
        if (name.isEmpty()) return null
        apps.firstOrNull { it.second.equals(wanted.trim(), true) }?.let { return it.second }
        val order = apps.sortedBy { it.first.length }
        for (test in listOf<(String) -> Boolean>({ it == name }, { it.startsWith(name) }, { name in it },
            { it.length >= 4 && it in name })) order.firstOrNull { test(simple(it.first)) }?.let { return it.second }
        return null
    }

    private fun simple(value: String) = value.lowercase().removeSuffix(" app").filter { it.isLetterOrDigit() }
}
