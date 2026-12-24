package inc.`fun`.joyride.agent

import inc.`fun`.joyride.Compat
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

internal enum class Role { USER, ASSISTANT }

/** An image is a base64 JPEG. Only the newest screen carries one. */
internal class Message(val role: Role, val text: String, val image: String? = null)

internal class LlmException(message: String, val status: Int = 0, val failure: Failure = Failure.OTHER,
                            /** When a limited model can be used again, in epoch milliseconds. */
                            val until: Long? = null) : IOException(message)

internal class HttpCall(val method: String, val url: String, val headers: Map<String, String>, val body: String?)
internal class HttpReply(val status: Int, val body: String, val retryAfter: String? = null)

internal interface Http {
    fun send(call: HttpCall): HttpReply
    /** Unblock a request in flight, from any thread. */
    fun cancel()
}

internal class UrlHttp(private val connectMs: Int = 15_000, private val readMs: Int = 120_000) : Http {
    @Volatile private var pending: HttpURLConnection? = null
    @Volatile private var cancelled = false

    override fun send(call: HttpCall): HttpReply {
        if (cancelled) throw IOException("Cancelled")
        val request = URL(call.url).openConnection() as HttpURLConnection
        pending = request
        try {
            // A redirect must never carry the key to another address.
            request.instanceFollowRedirects = false
            request.useCaches = false
            request.connectTimeout = connectMs
            request.readTimeout = readMs
            request.requestMethod = call.method
            request.setRequestProperty("Accept", "application/json")
            call.headers.forEach { (name, value) -> request.setRequestProperty(name, value) }
            if (call.body != null) {
                val bytes = call.body.toByteArray()
                request.doOutput = true
                request.setFixedLengthStreamingMode(bytes.size)
                request.setRequestProperty("Content-Type", "application/json")
                request.outputStream.use { it.write(bytes) }
            }
            val status = request.responseCode
            val stream = if (status in 200..299) request.inputStream else request.errorStream
            val body = stream?.use { String(Compat.readUpTo(it, MAX_REPLY)) }.orEmpty()
            return HttpReply(status, body, request.getHeaderField("Retry-After"))
        } finally {
            pending = null
            request.disconnect()
        }
    }

    override fun cancel() {
        cancelled = true
        pending?.disconnect()
    }

    // OpenRouter's model list alone is about 1 MB.
    private companion object { const val MAX_REPLY = 8 * 1024 * 1024 }
}

/** One provider, three request formats. Call from a background thread. */
internal class LlmClient(
    private val config: LlmConfig, private val http: Http = UrlHttp(),
    private val pause: (Long) -> Unit = { Thread.sleep(it) },
    /** How often to repeat a limited or failed request before reporting it. */
    private val retries: Int = 3,
    /** False when another model is waiting, so a limit is reported at once instead of sat out. */
    private val patient: Boolean = true, private val now: () -> Long = System::currentTimeMillis,
) : Runner {
    /** Price is dollars per output token, where the service publishes it. */
    class Model(val id: String, val vision: Boolean?, val price: Double? = null)

    private val provider = config.provider
    /** Turned off for the rest of the session once a model refuses pictures. */
    @Volatile override var vision = config.vision
        private set
    private var tokenField = if (provider == LlmProvider.OPENAI) "max_completion_tokens" else "max_tokens"

    override fun cancel() = http.cancel()

    override fun complete(system: String, messages: List<Message>): String {
        var swapped = false
        while (true) {
            try {
                return parse(send(request(system, messages)))
            } catch (e: LlmException) {
                val detail = e.message.orEmpty().lowercase()
                if (vision && messages.any { it.image != null } && refusesImages(e.status, detail)) vision = false
                else if (!swapped && e.status == 400 && provider.wire == Wire.OPENAI && tokenField in detail) {
                    // Services disagree about the name of this one field.
                    swapped = true
                    tokenField = if (tokenField == "max_tokens") "max_completion_tokens" else "max_tokens"
                } else throw e
            }
        }
    }

    fun models(): List<Model> {
        val url = config.baseUrl + when (provider.wire) {
            Wire.GEMINI -> "/models?pageSize=1000"
            Wire.ANTHROPIC -> "/models?limit=1000"
            else -> "/models"
        }
        val body = send(HttpCall("GET", url, headers(), null))
        val list = body.optJSONArray("data") ?: body.optJSONArray("models") ?: throw LlmException("No model list was returned.")
        return (0 until list.length()).mapNotNull { list.optJSONObject(it)?.let(::model) }
            .distinctBy { it.id }.sortedWith(compareBy({ it.vision == false }, { it.id }))
    }

    private fun model(item: JSONObject): Model? {
        val name = (item.text("id") ?: item.text("name") ?: item.text("model"))?.removePrefix("models/") ?: return null
        val methods = item.optJSONArray("supportedGenerationMethods")
        if (methods != null && "generateContent" !in methods.strings()) return null
        val inputs = item.optJSONObject("architecture")?.optJSONArray("input_modalities")
        val sees = inputs?.strings()?.contains("image") ?: item.optJSONObject("capabilities")?.opt("vision") as? Boolean
        return Model(name, sees, item.optJSONObject("pricing")?.text("completion")?.toDoubleOrNull()?.takeIf { it >= 0 })
    }

    private fun headers(): Map<String, String> = when (provider.wire) {
        Wire.ANTHROPIC -> mapOf("x-api-key" to config.key, "anthropic-version" to "2023-06-01")
        Wire.GEMINI -> mapOf("x-goog-api-key" to config.key)
        else -> buildMap {
            if (config.key.isNotEmpty()) put("Authorization", "Bearer " + config.key)
            if (provider == LlmProvider.OPENROUTER) put("X-OpenRouter-Title", "Joyride")
        }
    }

    internal fun request(system: String, messages: List<Message>): HttpCall = when (provider.wire) {
        Wire.ANTHROPIC -> HttpCall("POST", config.baseUrl + "/messages", headers(), JSONObject()
            .put("model", config.model).put("max_tokens", provider.maxOutput).put("system", system)
            .put("messages", array(messages) { message ->
                val content = JSONArray()
                image(message)?.let { content.put(JSONObject().put("type", "image").put("source", JSONObject()
                    .put("type", "base64").put("media_type", "image/jpeg").put("data", it))) }
                content.put(JSONObject().put("type", "text").put("text", message.text))
                JSONObject().put("role", if (message.role == Role.USER) "user" else "assistant").put("content", content)
            }).toString())
        Wire.GEMINI -> HttpCall("POST", config.baseUrl + "/models/" + config.model.removePrefix("models/") +
            ":generateContent", headers(), JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", array(messages) { message ->
                val parts = JSONArray()
                image(message)?.let { parts.put(JSONObject().put("inlineData", JSONObject()
                    .put("mimeType", "image/jpeg").put("data", it))) }
                parts.put(JSONObject().put("text", message.text))
                JSONObject().put("role", if (message.role == Role.USER) "user" else "model").put("parts", parts)
            })
            .put("generationConfig", JSONObject().put("maxOutputTokens", provider.maxOutput)).toString())
        else -> {
            val list = JSONArray().put(JSONObject().put("role", "system").put("content", system))
            for (message in messages) {
                val picture = image(message)
                // Several text-only services accept nothing but a plain string here.
                val content: Any = if (picture == null) message.text else JSONArray()
                    .put(JSONObject().put("type", "text").put("text", message.text))
                    .put(JSONObject().put("type", "image_url").put("image_url",
                        JSONObject().put("url", "data:image/jpeg;base64,$picture")))
                list.put(JSONObject().put("role", if (message.role == Role.USER) "user" else "assistant").put("content", content))
            }
            HttpCall("POST", config.baseUrl + "/chat/completions", headers(), JSONObject()
                .put("model", config.model).put("messages", list).put(tokenField, provider.maxOutput).toString())
        }
    }

    private fun image(message: Message) = message.image?.takeIf { vision && message.role == Role.USER }

    private fun send(call: HttpCall): JSONObject {
        var attempt = 0
        while (true) {
            val failure = try {
                val reply = http.send(call)
                if (reply.status in 200..299) {
                    return try { JSONObject(reply.body) }
                    catch (_: JSONException) { throw LlmException("The server's reply wasn't valid JSON. Check the address.") }
                }
                val error = failed(reply)
                val again = error.failure == Failure.SERVER || (error.failure == Failure.LIMIT && patient)
                val wait = reply.retryAfter?.trim()?.toLongOrNull()?.times(1000)
                // Never sit through a quota that resets in minutes or hours.
                if (!again || attempt >= retries || (wait != null && wait > MAX_WAIT_MS)) throw error
                wait ?: (1000L shl attempt)
            } catch (e: LlmException) { throw e }
            catch (_: UnknownHostException) { throw LlmException("Couldn't reach ${provider.label}. Check your connection.", failure = Failure.NETWORK) }
            catch (_: SocketTimeoutException) { throw LlmException("${provider.label} took too long to answer.", failure = Failure.NETWORK) }
            catch (e: IOException) {
                if (attempt >= minOf(1, retries)) throw LlmException("Lost the connection to ${provider.label}.", failure = Failure.NETWORK)
                500L
            }
            attempt++
            pause(failure)
        }
    }

    private fun failed(reply: HttpReply): LlmException {
        val failure = Failure.of(reply.status, reply.body)
        val until = if (failure == Failure.LIMIT) Limits.until(provider, reply.body, reply.retryAfter, now()) else null
        return LlmException(explain(reply), reply.status, failure, until)
    }

    private fun explain(reply: HttpReply): String {
        val detail = detail(reply.body)
        val name = provider.label
        val lead = when (reply.status) {
            401 -> "$name rejected the API key."
            402 -> "$name says there isn't enough credit."
            403 -> "$name refused access."
            404 -> "$name couldn't find the model \"${config.model}\" or the address."
            413 -> "The screen was too large for $name."
            429 -> "$name's rate or usage limit was reached."
            in 300..399 -> "The address redirects elsewhere. Enter the final address."
            in 500..599 -> "$name is having trouble (HTTP ${reply.status})."
            else -> "$name returned HTTP ${reply.status}."
        }
        return if (detail.isEmpty()) lead else "$lead $detail"
    }

    // Services nest the reason differently: {"error":{"message"}}, [{"error":...}], {"error":"..."}, {"message"}.
    private fun detail(body: String): String {
        val text = body.trim()
        val root = runCatching {
            if (text.startsWith("[")) JSONArray(text).optJSONObject(0) else JSONObject(text)
        }.getOrNull() ?: return ""
        val error = root.optJSONObject("error")
        val raw = error?.optJSONObject("metadata")?.text("raw")
        val message = error?.text("message") ?: root.text("error") ?: root.text("message") ?: root.text("detail")
        return listOfNotNull(message, raw).joinToString(" ").replace(Regex("\\s+"), " ").take(240)
    }

    private fun parse(body: JSONObject): String {
        // OpenRouter can report an upstream failure inside a successful reply.
        body.optJSONObject("error")?.let {
            throw failed(HttpReply(it.optInt("code"), body.toString()))
        }
        var stop = ""
        val text = when (provider.wire) {
            Wire.ANTHROPIC -> {
                stop = body.text("stop_reason").orEmpty()
                body.optJSONArray("content").objects().filter { it.text("type") == "text" }
                    .joinToString("") { it.text("text").orEmpty() }
            }
            Wire.GEMINI -> {
                val candidate = body.optJSONArray("candidates")?.optJSONObject(0)
                stop = candidate?.text("finishReason") ?: body.optJSONObject("promptFeedback")?.text("blockReason") ?: ""
                candidate?.optJSONObject("content")?.optJSONArray("parts").objects()
                    .filterNot { it.optBoolean("thought") }.joinToString("") { it.text("text").orEmpty() }
            }
            else -> {
                val choice = body.optJSONArray("choices")?.optJSONObject(0) ?: throw LlmException("The server returned no answer.")
                choice.optJSONObject("error")?.let {
                    throw failed(HttpReply(it.optInt("code"), choice.toString()))
                }
                stop = choice.text("finish_reason").orEmpty()
                val message = choice.optJSONObject("message")
                message?.optJSONArray("content")?.objects()?.joinToString("") { it.text("text").orEmpty() }
                    ?: message?.text("content") ?: message?.text("refusal").orEmpty()
            }
        }
        if (text.isNotBlank()) return text
        throw when (stop.lowercase()) {
            "length", "max_tokens" -> LlmException("The model used its whole answer on thinking. Try a faster model.")
            "refusal", "safety", "content_filter", "prohibited_content", "blocklist" ->
                LlmException("The model declined this request.", failure = Failure.DECLINED)
            else -> LlmException("The model returned an empty answer.")
        }
    }

    companion object {
        private const val MAX_WAIT_MS = 20_000L

        internal fun refusesImages(status: Int, detail: String) = status in listOf(400, 404, 415, 422, 500) &&
            listOf("image", "vision", "multimodal", "modalit").any { it in detail }

        private fun <T> array(items: List<T>, make: (T) -> JSONObject) =
            JSONArray().also { list -> items.forEach { list.put(make(it)) } }
        // Android's optString turns a JSON null into the word "null".
        private fun JSONObject.text(name: String): String? = opt(name) as? String
        private fun JSONArray?.objects() = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
        private fun JSONArray.strings() = (0 until length()).mapNotNull { opt(it) as? String }
    }
}
