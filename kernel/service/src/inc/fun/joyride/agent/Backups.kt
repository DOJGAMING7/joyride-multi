package inc.`fun`.joyride.agent

/** Chooses which of a provider's other models may stand in for the chosen one, and in what order. */
internal object Backups {
    private const val MOST = 15
    private val notChat = listOf("embed", "tts", "audio", "live", "realtime", "transcribe", "whisper", "speech", "voice",
        "image", "imagen", "imagine", "video", "veo", "lyria", "music", "banana", "robotics", "computer-use", "translate", "ocr",
        "moderation", "guard", "shield", "rerank", "search", "codex", "instruct-beta", "cyber", "deep-research", "antigravity",
        "omni", "learnlm", "aqa", "davinci", "babbage", "compound", "customtools", "router", "batch")

    fun order(provider: LlmProvider, chosen: String, all: List<LlmClient.Model>, vision: Boolean): List<String> {
        val price = all.firstOrNull { it.id == chosen }?.price
        val fits = all.filter { model ->
            val id = model.id.lowercase()
            model.id != chosen && Credentials.validModel(model.id) && notChat.none { it in id } &&
                !(vision && model.vision == false) && allowed(provider, id, chosen, model, price)
        }
        return fits.sortedWith(compareBy<LlmClient.Model>(
            // Free or same-class models first, so a switch stays close to what the user picked.
            { distance(provider, it.id, chosen) },
            { if (stable(it.id)) 0 else 1 },
        ).thenByDescending { version(it.id) }.thenBy { it.id }).map { it.id }.let { sorted ->
            // Leave room for free models, which still answer once the account's credit is gone.
            val (free, paid) = sorted.partition { it.endsWith(":free") }
            val first = paid.take(if (free.isEmpty()) MOST else 10)
            first + free.take(MOST - first.size)
        }
    }

    private fun allowed(provider: LlmProvider, id: String, chosen: String, model: LlmClient.Model, price: Double?) = when (provider) {
        // Every Gemini model has its own quota. Names that only point to another model share its quota.
        LlmProvider.GEMINI -> (id.startsWith("gemini-") || id.startsWith("gemma-")) && !id.endsWith("-latest") && !Regex("-\\d{3}$").containsMatchIn(id)
        LlmProvider.ANTHROPIC -> id.startsWith("claude-") && tier(id) <= tier(chosen)
        LlmProvider.OPENAI -> Regex("^gpt-\\d").containsMatchIn(id) && !Regex("\\d{4}-\\d{2}-\\d{2}$").containsMatchIn(id) &&
            "chat-latest" !in id && tier(id) <= tier(chosen)
        // Prices are public here. Never move to a model that costs more than the chosen one.
        LlmProvider.OPENROUTER -> !id.startsWith("~") && ':' !in id.removeSuffix(":free") && !id.startsWith("openrouter/") &&
            model.price != null && (id.endsWith(":free") || (price != null && model.price <= price))
        LlmProvider.XAI -> id.startsWith("grok-") && tier(id) <= tier(chosen)
        LlmProvider.MISTRAL -> id.endsWith("-latest") && tier(id) <= tier(chosen)
        LlmProvider.DEEPSEEK -> tier(id) <= tier(chosen)
        else -> true
    }

    private fun distance(provider: LlmProvider, id: String, chosen: String): Int {
        val steps = kotlin.math.abs(tier(id) - tier(chosen))
        // Gemma is weaker than Gemini, but it has a separate quota on the same key.
        if (provider == LlmProvider.GEMINI && id.startsWith("gemma-")) return 10
        if (provider != LlmProvider.OPENROUTER) return steps
        val vendor = id.substringBefore('/') == chosen.substringBefore('/')
        return (if (id.endsWith(":free")) 20 else 0) + (if (vendor) 0 else 10) + steps
    }

    /** A rough class from the name: 0 smallest, 3 most expensive. Unknown names count as expensive. */
    internal fun tier(name: String): Int {
        val id = name.lowercase()
        fun has(vararg words: String) = words.any { Regex("(^|[^a-z])$it([^a-z]|$)").containsMatchIn(id) }
        return when {
            has("nano", "micro", "tiny", "lite", "mini", "haiku", "luna", "small", "ministral") -> 0
            has("flash", "sonnet", "terra", "medium", "fast") -> 1
            has("sol", "opus", "large", "pro") -> 2
            else -> 3
        }
    }

    private fun stable(id: String) = listOf("preview", "exp", "beta", "alpha").none { it in id.lowercase() }

    private fun version(id: String): Double =
        Regex("(?:^|[^0-9])(\\d{1,2})(?:[.-](\\d{1,2}))?(?![0-9b])").find(id)?.let {
            it.groupValues[1].toDouble() * 100 + (it.groupValues[2].toDoubleOrNull() ?: 0.0)
        } ?: 0.0
}
