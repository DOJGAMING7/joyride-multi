package inc.`fun`.joyride.agent

import android.content.Context
import android.util.Base64
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.Message as LocalMessage

/** Runs a model inside the app with Google's LiteRT-LM. The only file that touches that library. */
internal class OnPhoneEngine(private val context: Context, private val config: LlmConfig) : Runner {
    private val models = OnPhoneModels(context)
    private val store = context.getSharedPreferences("on_phone", Context.MODE_PRIVATE)
    private val lock = Any()
    private val mark = "gpu.${config.model}"
    private var engine: Engine? = null
    private var onGpu = false
    @Volatile private var talking: Conversation? = null
    @Volatile private var closed = false
    @Volatile override var vision = config.vision
        private set

    override fun complete(system: String, messages: List<Message>): String = synchronized(lock) {
        if (closed) throw LlmException("Stopped.")
        if (!models.supported) throw LlmException("On-phone models need Android 12 or later and a 64-bit ARM phone.", failure = Failure.MISSING)
        if (!models.ready(config.model)) throw LlmException("Download the on-phone model first.", failure = Failure.MISSING)
        try {
            val short = OnPhonePrompt.fit(messages)
            try { answer(engine ?: load(), system, short) }
            catch (e: LlmException) { throw e }
            catch (e: Throwable) {
                // Some drivers load a model and then fail to run it.
                if (!onGpu || closed) throw e
                release()
                store.edit().putInt(mark, GIVE_UP).commit()
                answer(load(), system, short)
            }.also { if (onGpu) store.edit().remove(mark).apply() }
        } catch (e: LlmException) { throw e }
        // Native libraries report trouble as errors as well as exceptions.
        catch (e: Throwable) {
            if (closed) throw LlmException("Stopped.")
            Log.w("Joyride", "On-phone model failed: " + e.javaClass.simpleName)
            throw LlmException("The on-phone model couldn't run. Close other apps or choose a smaller model.", failure = Failure.MISSING)
        }
    }

    private fun answer(active: Engine, system: String, messages: List<Message>): String {
        if (closed) throw LlmException("Stopped.")
        val last = messages.last()
        val setup = ConversationConfig(
            systemInstruction = Contents.of(system),
            initialMessages = messages.dropLast(1).map {
                if (it.role == Role.USER) LocalMessage.user(it.text) else LocalMessage.model(it.text)
            },
            // Low temperature keeps a small model on the required format.
            samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.2),
            maxOutputToken = LlmProvider.ON_PHONE.maxOutput,
        )
        return active.createConversation(setup).use { conversation ->
            talking = conversation
            try {
                val parts = mutableListOf<Content>()
                if (vision) last.image?.let { parts += Content.ImageBytes(Base64.decode(it, Base64.NO_WRAP)) }
                parts += Content.Text(last.text)
                conversation.sendMessage(Contents.of(parts)).toString()
            } finally { talking = null }
        }.ifBlank { throw LlmException("The on-phone model returned an empty answer.") }
    }

    /** The graphics chip is many times faster, but some drivers crash. After two starts that never finish, stay on the processor. */
    private fun load(): Engine {
        // Only a finished answer or a normal stop clears the count. A crash leaves it behind.
        val unfinished = store.getInt(mark, 0)
        if (unfinished < GIVE_UP) {
            store.edit().putInt(mark, unfinished + 1).commit()
            runCatching { start(Backend.GPU(), vision) }.getOrNull()?.let {
                onGpu = true
                engine = it
                return it
            }
        }
        onGpu = false
        val slow = runCatching { start(Backend.CPU(), vision) }.getOrNull()
            // A model file without vision parts still works from the screen's text.
            ?: start(Backend.CPU(), false).also { vision = false }
        engine = slow
        return slow
    }

    private fun release() {
        runCatching { engine?.close() }
        engine = null
    }

    private fun start(backend: Backend, sees: Boolean): Engine {
        val made = Engine(EngineConfig(
            modelPath = models.file(config.model).path,
            backend = backend,
            visionBackend = if (sees) backend else null,
            maxNumTokens = OnPhonePrompt.TOKENS,
            cacheDir = context.cacheDir.path,
        ))
        try { made.initialize() } catch (e: Throwable) {
            runCatching { made.close() }
            throw e
        }
        return made
    }

    private companion object { const val GIVE_UP = 2 }

    override fun cancel() {
        closed = true
        runCatching { talking?.cancelProcess() }
        // Waits for the cancelled answer to end before the memory is released.
        synchronized(lock) {
            if (onGpu && engine != null) store.edit().remove(mark).apply()
            release()
        }
    }
}
