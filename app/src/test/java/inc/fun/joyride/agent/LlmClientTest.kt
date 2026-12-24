package inc.`fun`.joyride.agent

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.ServerSocket
import java.net.UnknownHostException
import kotlin.concurrent.thread

class LlmClientTest {
    private class Fake(vararg replies: Any) : Http {
        val calls = mutableListOf<HttpCall>()
        private val queue = ArrayDeque(replies.toList())
        override fun send(call: HttpCall): HttpReply {
            calls += call
            return when (val next = queue.removeFirst()) {
                is HttpReply -> next
                is IOException -> throw next
                else -> error("Unexpected")
            }
        }
        override fun cancel() {}
        fun body(index: Int = calls.lastIndex) = JSONObject(calls[index].body!!)
    }

    private val screen = listOf(
        Message(Role.USER, "first"), Message(Role.ASSISTANT, "{}"), Message(Role.USER, "now", "SlBFRw=="))
    private fun config(provider: LlmProvider, url: String = provider.baseUrl, key: String = "k-1") =
        LlmConfig(provider, url, provider.defaultModel.ifEmpty { "local" }, key)
    private fun client(provider: LlmProvider, http: Http, waits: MutableList<Long> = mutableListOf()) =
        LlmClient(config(provider), http, pause = { waits += it })
    private val openAi = HttpReply(200, """{"choices":[{"finish_reason":"stop","message":{"content":"hi"}}]}""")

    private fun fails(body: () -> Unit): LlmException =
        try { body(); throw AssertionError("Expected a failure") } catch (e: LlmException) { e }

    @Test fun claudeUsesItsOwnMessagesFormat() {
        val http = Fake(HttpReply(200, """{"stop_reason":"end_turn","content":[{"type":"thinking","thinking":"x"},{"type":"text","text":"yes"}]}"""))
        assertEquals("yes", client(LlmProvider.ANTHROPIC, http).complete("sys", screen))
        val call = http.calls.single()
        assertEquals("https://api.anthropic.com/v1/messages", call.url)
        assertEquals("k-1", call.headers["x-api-key"])
        assertEquals("2023-06-01", call.headers["anthropic-version"])
        assertFalse("Authorization" in call.headers)
        val body = http.body()
        assertEquals("sys", body.getString("system"))
        val messages = body.getJSONArray("messages")
        assertEquals(listOf("user", "assistant", "user"), (0..2).map { messages.getJSONObject(it).getString("role") })
        val image = messages.getJSONObject(2).getJSONArray("content").getJSONObject(0)
        assertEquals("image/jpeg", image.getJSONObject("source").getString("media_type"))
        assertEquals("SlBFRw==", image.getJSONObject("source").getString("data"))
    }

    @Test fun geminiKeepsTheKeyOutOfTheAddressAndSkipsThoughts() {
        val http = Fake(HttpReply(200, """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"hmm","thought":true},{"text":"ok"}]}}]}"""))
        assertEquals("ok", client(LlmProvider.GEMINI, http).complete("sys", screen))
        val call = http.calls.single()
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent", call.url)
        assertEquals("k-1", call.headers["x-goog-api-key"])
        assertFalse("k-1" in call.url)
        val contents = http.body().getJSONArray("contents")
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        assertEquals("SlBFRw==", contents.getJSONObject(2).getJSONArray("parts").getJSONObject(0)
            .getJSONObject("inlineData").getString("data"))
    }

    @Test fun compatibleServicesShareOneFormat() {
        val hosts = mapOf(LlmProvider.OPENROUTER to "openrouter.ai/api/v1", LlmProvider.OPENAI to "api.openai.com/v1",
            LlmProvider.GROQ to "api.groq.com/openai/v1", LlmProvider.XAI to "api.grok.com/v1",
            LlmProvider.MISTRAL to "api.mistral.ai/v1", LlmProvider.DEEPSEEK to "api.deepseek.com")
        for ((provider, host) in hosts) {
            val http = Fake(openAi)
            assertEquals("hi", client(provider, http).complete("sys", screen))
            assertEquals("https://$host/chat/completions", http.calls.single().url)
            assertEquals("Bearer k-1", http.calls.single().headers["Authorization"])
            val messages = http.body().getJSONArray("messages")
            assertEquals("system", messages.getJSONObject(0).getString("role"))
            // Text-only turns stay plain strings for strict servers.
            assertEquals("first", messages.getJSONObject(1).get("content"))
            assertEquals("data:image/jpeg;base64,SlBFRw==", messages.getJSONObject(3).getJSONArray("content")
                .getJSONObject(1).getJSONObject("image_url").getString("url"))
            assertTrue(http.body().has(if (provider == LlmProvider.OPENAI) "max_completion_tokens" else "max_tokens"))
        }
    }

    @Test fun everyProviderHasAUsableAddressAndModel() {
        for (provider in LlmProvider.entries - LlmProvider.CHATGPT - LlmProvider.CUSTOM - LlmProvider.ON_PHONE) {
            assertEquals(provider.baseUrl, Endpoint.clean(provider.baseUrl))
            assertTrue(provider.id, Credentials.validModel(provider.defaultModel))
            assertTrue(provider.keyUrl!!.startsWith("https://"))
        }
        assertEquals(LlmProvider.entries.size, LlmProvider.entries.distinctBy { it.id }.size)
        assertEquals(LlmProvider.CHATGPT, LlmProvider.of(null))
    }

    @Test fun aLocalServerNeedsNoKey() {
        val http = Fake(openAi)
        LlmClient(config(LlmProvider.CUSTOM, "http://127.0.0.1:11434/v1", ""), http).complete("s", screen)
        assertFalse("Authorization" in http.calls.single().headers)
    }

    @Test fun aModelWithoutVisionContinuesOnText() {
        val http = Fake(HttpReply(404, """{"error":{"message":"No endpoints found that support image input","code":404}}"""), openAi, openAi)
        val client = client(LlmProvider.OPENROUTER, http)
        assertEquals("hi", client.complete("s", screen))
        assertFalse(client.vision)
        assertEquals("now", http.body().getJSONArray("messages").getJSONObject(3).get("content"))
        client.complete("s", screen)
        assertEquals("The refusal is remembered", 3, http.calls.size)
    }

    @Test fun theTokenFieldAdaptsOnce() {
        val refusal = HttpReply(400, """{"error":{"message":"Unsupported parameter: 'max_tokens'. Use 'max_completion_tokens' instead."}}""")
        val http = Fake(refusal, openAi)
        assertEquals("hi", client(LlmProvider.GROQ, http).complete("s", screen))
        assertTrue(http.body().has("max_completion_tokens"))
        assertFalse(http.body().has("max_tokens"))
        val stubborn = Fake(refusal, refusal)
        assertEquals(400, fails { client(LlmProvider.GROQ, stubborn).complete("s", screen) }.status)
    }

    @Test fun shortLimitsAreRetriedAndLongOnesReported() {
        val waits = mutableListOf<Long>()
        val http = Fake(HttpReply(429, "{}", "2"), HttpReply(503, "busy"), openAi)
        assertEquals("hi", client(LlmProvider.GROQ, http, waits).complete("s", screen))
        assertEquals(listOf(2000L, 2000L), waits)
        val quota = Fake(HttpReply(429, """{"error":{"message":"Daily quota used"}}""", "3600"))
        val error = fails { client(LlmProvider.GROQ, quota, waits).complete("s", screen) }
        assertEquals("Groq's rate or usage limit was reached. Daily quota used", error.message)
        assertEquals(1, quota.calls.size)
    }

    @Test fun commonFailuresReadLikeInstructions() {
        fun message(status: Int, body: String) =
            fails { client(LlmProvider.ANTHROPIC, Fake(HttpReply(status, body))).complete("s", screen) }.message!!
        assertEquals("Claude (Anthropic) rejected the API key. invalid x-api-key",
            message(401, """{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""))
        assertTrue("claude-sonnet-5-6" in message(404, "<html>"))
        assertTrue("redirects" in message(302, ""))
        assertTrue("Check your connection" in fails {
            client(LlmProvider.GEMINI, Fake(UnknownHostException("x"))).complete("s", screen) }.message!!)
        // Google wraps errors in a list, and some servers use a bare string.
        assertTrue("API key not valid" in message(400, """[{"error":{"code":400,"message":"API key not valid"}}]"""))
        assertTrue("model not found" in message(400, """{"error":"model not found"}"""))
    }

    @Test fun emptyRefusedAndWrappedRepliesAreExplained() {
        assertTrue("declined" in fails { client(LlmProvider.ANTHROPIC,
            Fake(HttpReply(200, """{"stop_reason":"refusal","content":[]}"""))).complete("s", screen) }.message!!)
        assertTrue("thinking" in fails { client(LlmProvider.OPENAI,
            Fake(HttpReply(200, """{"choices":[{"finish_reason":"length","message":{"content":null}}]}"""))).complete("s", screen) }.message!!)
        assertTrue("credit" in fails { client(LlmProvider.OPENROUTER,
            Fake(HttpReply(200, """{"error":{"code":402,"message":"Add credits"}}"""))).complete("s", screen) }.message!!)
        assertTrue("valid JSON" in fails { client(LlmProvider.CUSTOM, Fake(HttpReply(200, "<html>"))).complete("s", screen) }.message!!)
    }

    @Test fun modelListsFromEachServiceAreUnderstood() {
        val router = Fake(HttpReply(200, """{"data":[
            {"id":"b/text","architecture":{"input_modalities":["text"]}},
            {"id":"a/eyes","architecture":{"input_modalities":["text","image"]}}]}"""))
        val list = client(LlmProvider.OPENROUTER, router).models()
        assertEquals(listOf("a/eyes" to true, "b/text" to false), list.map { it.id to it.vision })
        val gemini = Fake(HttpReply(200, """{"models":[
            {"name":"models/gemini-x","supportedGenerationMethods":["generateContent"]},
            {"name":"models/embed","supportedGenerationMethods":["embedContent"]}]}"""))
        assertEquals(listOf("gemini-x"), client(LlmProvider.GEMINI, gemini).models().map { it.id })
        assertEquals("GET", gemini.calls.single().method)
    }

    @Test fun addressesAreCleanedAndPlainHttpStaysAtHome() {
        assertEquals("https://x.example/v1", Endpoint.clean(" https://x.example/v1/chat/completions/ "))
        assertEquals("http://192.168.1.5:11434/v1", Endpoint.clean("http://192.168.1.5:11434/v1/"))
        for (good in listOf("http://localhost:1234/v1", "http://10.0.2.2/v1", "http://172.16.0.1/v1", "http://pc.local/v1",
            "http://100.101.102.103/v1", "http://[::1]:80/v1")) assertNotNull(good, Endpoint.clean(good))
        for (bad in listOf("http://api.example.com/v1", "http://8.8.8.8/v1", "http://172.32.0.1/v1", "http://192.168.1.5.evil.com/v1",
            "http://user:pw@10.0.0.1/v1", "https://a.example/v1?key=1", "ftp://10.0.0.1", "192.168.1.5", "", "http://010.0.0.1/v1"))
            assertNull(bad, Endpoint.clean(bad))
        assertTrue(Endpoint.needsLocalNetwork("http://192.168.1.5:1/v1"))
        assertFalse(Endpoint.needsLocalNetwork("http://127.0.0.1:1/v1"))
        assertFalse(Endpoint.needsLocalNetwork("https://openrouter.ai/api/v1"))
    }

    @Test fun credentialsCannotBreakARequest() {
        assertTrue(Credentials.validKey("sk-or-v1-abc_DEF.123"))
        assertFalse(Credentials.validKey("sk a"))
        assertFalse(Credentials.validKey("sk\nHost: x"))
        assertTrue(Credentials.validModel("~google/gemini-latest:free"))
        assertFalse(Credentials.validModel("../../files?x"))
        assertFalse(Credentials.validModel(""))
        assertFalse("secret" in LlmConfig(LlmProvider.OPENAI, "", "m", "secret").toString())
    }

    @Test fun aRealSocketCarriesTheRequestAndNeverFollowsARedirect() {
        ServerSocket(0).use { server ->
            val seen = mutableListOf<String>()
            val worker = thread {
                for (reply in listOf("HTTP/1.1 200 OK\r\nContent-Length: ${openAi.body.length}\r\nConnection: close\r\n\r\n${openAi.body}",
                    "HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:1/steal\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")) {
                    server.accept().use { socket ->
                        val input = socket.getInputStream().buffered()
                        val head = StringBuilder()
                        while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                        val length = Regex("Content-Length: (\\d+)").find(head)!!.groupValues[1].toInt()
                        seen += head.toString() + String(input.readNBytes(length))
                        socket.getOutputStream().write(reply.toByteArray())
                        socket.getOutputStream().flush()
                    }
                }
            }
            val client = LlmClient(config(LlmProvider.CUSTOM, "http://127.0.0.1:${server.localPort}/v1", "k-1"))
            assertEquals("hi", client.complete("नमस्ते", screen))
            assertTrue("redirects" in fails { client.complete("s", screen) }.message!!)
            worker.join(2000)
            assertTrue(seen[0].startsWith("POST /v1/chat/completions HTTP/1.1"))
            assertTrue("Authorization: Bearer k-1" in seen[0])
            assertEquals(2, seen.size)
        }
    }
}
