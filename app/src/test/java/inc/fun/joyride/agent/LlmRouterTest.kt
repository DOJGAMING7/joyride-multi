package inc.`fun`.joyride.agent

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class LlmRouterTest {
    private val noon = Instant.parse("2026-12-24T12:00:00Z").toEpochMilli()
    private var clock = noon
    private val book = object : RestBook {
        val rests = mutableMapOf<String, Long>()
        override fun until(name: String) = rests[name] ?: 0
        override fun rest(name: String, until: Long) { rests[name] = until }
    }
    private val asked = mutableListOf<String>()
    private val listed = mutableListOf<LlmProvider>()
    private val switches = mutableListOf<String>()
    private val waits = mutableListOf<Long>()
    private fun config(provider: LlmProvider, model: String = provider.defaultModel, url: String = provider.baseUrl) =
        LlmConfig(provider, url, model, "key")
    private fun limit(ms: Long = 3_600_000) = LlmException("limit", 429, Failure.LIMIT, clock + ms)
    private fun fail(why: Failure) = LlmException(why.name, 0, why)

    /** Answers with the model's name, unless a failure is listed for it. */
    private fun router(plan: LlmPlan, models: Map<LlmProvider, List<LlmClient.Model>> = emptyMap(),
                       fails: Map<String, () -> LlmException> = emptyMap()) = LlmRouter(plan, book, { config ->
        object : Runner {
            override val vision = true
            override fun cancel() {}
            override fun complete(system: String, messages: List<Message>): String {
                asked += config.model
                fails[config.model]?.let { throw it() }
                return system
            }
        }
    }, { listed += it.provider; models[it.provider].orEmpty() }, { clock }, { waits += it; clock += it },
        { from, to, why -> switches += "${from.model}>${to.model}:$why" })
    private fun LlmRouter.ask() = complete({ "from " + it.model }, listOf(Message(Role.USER, "x"))).text
    private fun models(vararg ids: String) = ids.map { LlmClient.Model(it, null) }
    private fun refused(body: () -> Unit): LlmException =
        try { body(); throw AssertionError("Expected a failure") } catch (e: LlmException) { e }

    private val gemini = models("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-4-argon", "gemma-4-31b-it",
        "gemini-3.8-flash-tts", "gemini-3.8-live", "gemini-flash-latest", "gemini-embedding-2", "gemini-3.6-flash-001",
        "gemini-3.1-pro-preview", "gemini-nano-banana-2.1", "gemini-robotics-er-2-preview")

    @Test fun everyGeminiModelIsTriedBeforeTheNextProvider() {
        val order = listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-3.1-pro-preview", "gemini-4-argon", "gemma-4-31b-it")
        val router = router(LlmPlan(listOf(config(LlmProvider.GEMINI), config(LlmProvider.GROQ)), true),
            mapOf(LlmProvider.GEMINI to gemini), order.associateWith { { limit() } })
        assertEquals("from qwen/qwen3.8-27b", router.ask())
        assertEquals(order + "qwen/qwen3.8-27b", asked)
        assertEquals("One message for the whole chain", listOf("gemini-3.8-flash>qwen/qwen3.8-27b:LIMIT"), switches)
        assertEquals(LlmProvider.GROQ, router.current.provider)
        // The next step goes straight to the model that works.
        asked.clear()
        router.ask()
        assertEquals(listOf("qwen/qwen3.8-27b"), asked)
    }

    @Test fun nothingChangesWhileTheChosenModelWorks() {
        val router = router(LlmPlan(listOf(config(LlmProvider.GEMINI), config(LlmProvider.GROQ)), true), mapOf(LlmProvider.GEMINI to gemini))
        assertEquals("from gemini-3.8-flash", router.ask())
        assertTrue("No model list is fetched without need", listed.isEmpty())
        assertTrue(switches.isEmpty())
    }

    @Test fun theChosenModelReturnsOnceItHasRested() {
        var limited = true
        val router = router(LlmPlan(listOf(config(LlmProvider.GEMINI)), true), mapOf(LlmProvider.GEMINI to gemini),
            mapOf("gemini-3.8-flash" to { if (limited) limit(60_000) else throw AssertionError() }))
        assertEquals("from gemini-3.6-flash", router.ask())
        clock += 30_000
        assertEquals("from gemini-3.6-flash", router.ask())
        clock += 31_000
        limited = false
        val fresh = router(LlmPlan(listOf(config(LlmProvider.GEMINI)), true), mapOf(LlmProvider.GEMINI to gemini))
        assertEquals("from gemini-3.8-flash", fresh.ask())
    }

    @Test fun aRestedModelIsRememberedByTheNextSession() {
        val plan = LlmPlan(listOf(config(LlmProvider.GEMINI)), true)
        router(plan, mapOf(LlmProvider.GEMINI to gemini), mapOf("gemini-3.8-flash" to { limit() })).ask()
        asked.clear()
        router(plan, mapOf(LlmProvider.GEMINI to gemini)).ask()
        assertEquals(listOf("gemini-3.6-flash"), asked)
    }

    @Test fun switchingCanBeTurnedOff() {
        val router = router(LlmPlan(listOf(config(LlmProvider.GEMINI)), false), mapOf(LlmProvider.GEMINI to gemini),
            mapOf("gemini-3.8-flash" to { limit() }))
        assertEquals(Failure.LIMIT, refused { router.ask() }.failure)
        assertEquals(1, asked.size)
        assertTrue(listed.isEmpty())
    }

    @Test fun aRefusedRequestIsNeverTakenToAnotherModel() {
        val router = router(LlmPlan(listOf(config(LlmProvider.GEMINI), config(LlmProvider.GROQ)), true), mapOf(LlmProvider.GEMINI to gemini),
            mapOf("gemini-3.8-flash" to { fail(Failure.DECLINED) }))
        assertEquals(Failure.DECLINED, refused { router.ask() }.failure)
        assertEquals(1, asked.size)
    }

    @Test fun aWrongKeySkipsTheWholeProviderAndAnUnusableBackupOnlyItself() {
        val wrong = router(LlmPlan(listOf(config(LlmProvider.GEMINI), config(LlmProvider.GROQ)), true), mapOf(LlmProvider.GEMINI to gemini),
            mapOf("gemini-3.8-flash" to { fail(Failure.AUTH) }))
        assertEquals("from qwen/qwen3.8-27b", wrong.ask())
        assertTrue(listed.isEmpty())
        val odd = router(LlmPlan(listOf(config(LlmProvider.GEMINI)), true), mapOf(LlmProvider.GEMINI to gemini),
            mapOf("gemini-3.8-flash" to { limit() }, "gemini-3.6-flash" to { fail(Failure.OTHER) }))
        assertEquals("from gemini-3.5-flash-lite", odd.ask())
        // The user's own model gets a real explanation instead of a silent swap.
        val own = router(LlmPlan(listOf(config(LlmProvider.OPENAI)), true), fails = mapOf("gpt-6.1-terra" to { fail(Failure.OTHER) }))
        assertEquals("OTHER", refused { own.ask() }.message)
    }

    @Test fun shortLimitsAreWaitedOutAndLongOnesReported() {
        var tries = 0
        val short = router(LlmPlan(listOf(config(LlmProvider.GROQ)), true), fails = mapOf("qwen/qwen3.8-27b" to {
            if (tries++ == 0) limit(12_000) else throw AssertionError("answered") }))
        try { short.ask() } catch (e: AssertionError) { assertEquals("answered", e.message) }
        assertEquals(listOf(12_200L), waits)
        book.rests.clear()
        val long = router(LlmPlan(listOf(config(LlmProvider.GROQ)), true), fails = mapOf("qwen/qwen3.8-27b" to { limit(3 * 3_600_000L + 300_000) }))
        assertEquals("Every model has reached its limit. qwen/qwen3.8-27b is ready again in 3 h 5 min.", refused { long.ask() }.message)
        assertEquals(1, waits.size)
    }

    @Test fun withoutCreditOnlyFreeOpenRouterModelsRemain() {
        val list = listOf(LlmClient.Model("anthropic/claude-sonnet-5.6", true, 15e-6), LlmClient.Model("anthropic/claude-haiku-5.5", true, 5e-6),
            LlmClient.Model("anthropic/claude-opus-5.6", true, 25e-6), LlmClient.Model("google/gemini-x:free", true, 0.0),
            LlmClient.Model("some/text:free", false, 0.0), LlmClient.Model("google/gemini-y:batch", true, 1e-6), LlmClient.Model("~a/b-latest", true, 1e-6))
        assertEquals(listOf("anthropic/claude-haiku-5.5", "google/gemini-x:free"),
            Backups.order(LlmProvider.OPENROUTER, "anthropic/claude-sonnet-5.6", list, vision = true))
        val router = router(LlmPlan(listOf(config(LlmProvider.OPENROUTER), config(LlmProvider.GROQ)), true), mapOf(LlmProvider.OPENROUTER to list),
            mapOf("anthropic/claude-sonnet-5.6" to { fail(Failure.CREDIT) }))
        assertEquals("from google/gemini-x:free", router.ask())
        assertEquals(listOf("anthropic/claude-sonnet-5.6", "google/gemini-x:free"), asked)
    }

    @Test fun paidProvidersNeverStepUpToADearerClass() {
        val claude = models("claude-fable-5-2", "claude-opus-5-6", "claude-sonnet-5-6", "claude-sonnet-4-6", "claude-haiku-5-5")
        assertEquals(listOf("claude-sonnet-4-6", "claude-haiku-5-5"), Backups.order(LlmProvider.ANTHROPIC, "claude-sonnet-5-6", claude, true))
        assertEquals("claude-fable-5-2", (claude.map { it.id } - Backups.order(LlmProvider.ANTHROPIC, "claude-opus-5-6", claude, true).toSet() - "claude-opus-5-6").single())
        val gpt = models("gpt-6.1-terra", "gpt-6-luna", "gpt-6.3-astra", "gpt-6.2-sol", "gpt-6-luna-2026-05-18", "gpt-realtime-2", "gpt-6.2-cyber", "gpt-4o-mini-tts", "whisper-1")
        assertEquals(listOf("gpt-6-luna"), Backups.order(LlmProvider.OPENAI, "gpt-6.1-terra", gpt, true))
        assertEquals(1, Backups.tier("gemini-3.8-flash"))
        assertEquals(0, Backups.tier("gemini-3.5-flash-lite"))
        assertEquals(3, Backups.tier("something-new"))
        assertEquals(LlmClient.Model("llava", null).id, Backups.order(LlmProvider.CUSTOM, "gemma4", models("gemma4", "llava", "nomic-embed-text"), true).single())
    }

    @Test fun realLimitMessagesGiveTheRightReturnTime() {
        fun until(provider: LlmProvider, body: String, header: String? = null) = Limits.until(provider, body, header, noon) - noon
        // The day's quota is gone, whatever short delay Google adds. Midnight in California is 08:00 UTC in winter.
        val day = """{"error":{"message":"Please retry in 27.966937085s.","details":[{"violations":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"}]},{"retryDelay":"27s"}]}}"""
        assertEquals(20 * 3_600_000L, until(LlmProvider.GEMINI, day))
        assertEquals(31_018L, until(LlmProvider.GEMINI, """{"error":{"message":"Please retry in 31.01891896s.","details":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier"}]}}"""))
        assertEquals(1_000L, until(LlmProvider.GEMINI, """{"details":[{"retryDelay":"1s"}]}"""))
        assertEquals(432_500L, until(LlmProvider.GROQ, "Rate limit reached on tokens per day (TPD): Please try again in 7m12.5s."))
        assertEquals(8_000L, until(LlmProvider.ANTHROPIC, "{}", "8"))
        assertEquals(12 * 3_600_000L, until(LlmProvider.OPENROUTER, "Rate limit exceeded: free-models-per-day"))
        assertEquals(5_000_000L, until(LlmProvider.OPENROUTER, """{"error":{"metadata":{"headers":{"X-RateLimit-Reset":"${noon + 5_000_000}"}}}}"""))
        assertEquals("No hint means a minute", 60_000L, until(LlmProvider.MISTRAL, "Too many requests"))
        assertEquals(26 * 3_600_000L, until(LlmProvider.OPENAI, "{}", "99999999"))
        assertEquals(listOf("5 s", "2 min", "1 h", "3 h 5 min"), listOf(4_100L, 95_000L, 3_600_000L, 11_100_000L).map(Limits::spoken))
    }

    @Test fun failuresAreSortedByWhatToDoNext() {
        assertEquals(Failure.LIMIT, Failure.of(429, "RESOURCE_EXHAUSTED: You exceeded your current quota, please check your plan and billing details"))
        assertEquals(Failure.CREDIT, Failure.of(429, """{"error":{"code":"insufficient_quota"}}"""))
        assertEquals(Failure.CREDIT, Failure.of(400, "Your credit balance is too low to access the Anthropic API"))
        assertEquals(Failure.CREDIT, Failure.of(402, "Insufficient Balance"))
        assertEquals(Failure.AUTH, Failure.of(400, "API key not valid. Please pass a valid API key."))
        assertEquals(Failure.AUTH, Failure.of(401, ""))
        assertEquals(Failure.MISSING, Failure.of(404, "model not found"))
        assertEquals(Failure.DECLINED, Failure.of(403, "Your chosen model requires moderation and your input was flagged"))
        assertEquals(Failure.SERVER, Failure.of(529, "Overloaded"))
        assertEquals(Failure.OTHER, Failure.of(400, "image too large"))
    }

    @Test fun localModelsAreRecognisedSoTheyNeverFallBackToTheInternet() {
        assertTrue(config(LlmProvider.ON_PHONE).isLocal)
        assertTrue(config(LlmProvider.CUSTOM, "m", "http://192.168.1.5:11434/v1").isLocal)
        assertFalse(config(LlmProvider.CUSTOM, "m", "https://api.example.com/v1").isLocal)
        assertFalse(config(LlmProvider.GEMINI).isLocal)
    }

    @Test fun smallModelsGetAShortConversationThatStartsWithTheUser() {
        val long = (1..20).flatMap { listOf(Message(Role.USER, "u$it"), Message(Role.ASSISTANT, "a$it")) } +
            Message(Role.USER, (1..400).joinToString("\n") { "[$it] button \"Item $it\" at 10,10" }, "IMG")
        val fit = OnPhonePrompt.fit(long)
        assertEquals(Role.USER, fit.first().role)
        assertEquals(7, fit.size)
        assertEquals("IMG", fit.last().image)
        assertTrue(fit.last().text.length < 7100)
        assertTrue(fit.last().text.lines().dropLast(1).all { it.endsWith("at 10,10") })
        assertEquals("short", OnPhonePrompt.fit(listOf(Message(Role.USER, "short"))).single().text)
        assertTrue(OnPhoneModels.isModel("LITERTLM".toByteArray()))
        assertFalse(OnPhoneModels.isModel("PK\u0003\u0004abcd".toByteArray()))
    }

    @Test fun theSearchFindsOnlyRealModelServersOnThisNetwork() {
        assertEquals(253, LocalServers.neighbours("192.168.1.7").size)
        assertFalse("192.168.1.7" in LocalServers.neighbours("192.168.1.7"))
        assertTrue(LocalServers.neighbours("8.8.8.8").isEmpty())
        fun serve(reply: String) = java.net.ServerSocket(0).also { server ->
            kotlin.concurrent.thread(isDaemon = true) {
                while (!server.isClosed) runCatching {
                    server.accept().use { socket ->
                        val input = socket.getInputStream()
                        val head = StringBuilder()
                        while (!head.endsWith("\r\n\r\n")) { val c = input.read(); if (c < 0) return@use; head.append(c.toChar()) }
                        socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${reply.length}\r\nConnection: close\r\n\r\n$reply".toByteArray())
                    }
                }
            }
        }
        serve("""{"data":[{"id":"gemma4:e4b"},{"id":"llava"}]}""").use { ollama -> serve("<html>router</html>").use { other ->
            val found = LocalServers.find(listOf("127.0.0.1"), mapOf(ollama.localPort to "Ollama", other.localPort to "Other")).single()
            assertEquals("http://127.0.0.1:${ollama.localPort}/v1", found.url)
            assertEquals("Ollama", found.name)
            assertEquals(listOf("gemma4:e4b", "llava"), found.models)
        } }
    }
}
