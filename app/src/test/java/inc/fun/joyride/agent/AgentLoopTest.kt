package inc.`fun`.joyride.agent

import inc.`fun`.joyride.skydive.SkydiveEditor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AgentLoopTest {
    private val pixels = ActionParser.Frame(540, 1200, (1..20).toSet(), false)
    private val grid = ActionParser.Frame(540, 1200, (1..20).toSet(), true)
    private fun parse(reply: String, frame: ActionParser.Frame = pixels) = ActionParser.parse(reply, frame).action
    private fun rejected(reply: String, frame: ActionParser.Frame = pixels) =
        try { parse(reply, frame); throw AssertionError("Accepted: $reply") } catch (e: InvalidAction) { e.message!! }

    @Test fun repliesSurviveThinkingFencesAndProse() {
        for (reply in listOf("""{"thought":"go","action":"tap","element":3}""",
            "```json\n{\"action\":\"tap\",\"element\":\"3\"}\n```",
            "<think>maybe {\"action\":\"done\"}</think>\nSure! {\"action\":\"click\",\"element\":3} Hope that helps {",
            """{"action":{"type":"tap","element":3}}""", """{"action":"tap","params":{"element":3}}"""))
            assertEquals(reply, 3, (parse(reply) as AgentAction.Tap).at.element)
        val typed = parse("""{"action":"type","text":"a \"{quoted}\" }","element":2,"clear":true}""") as AgentAction.Type
        assertEquals("a \"{quoted}\" }", typed.text)
        assertTrue(typed.clear)
        assertFalse(typed.submit)
    }

    @Test fun onlyTheFirstOfSeveralActionsRuns() {
        assertTrue(parse("""{"action":"tap","element":1}{"action":"done","text":"Paid"}""") is AgentAction.Tap)
    }

    @Test fun pointsFollowEachModelsOwnScale() {
        val exact = parse("""{"action":"tap","x":270,"y":600}""") as AgentAction.Tap
        assertEquals(270 to 600, exact.at.x to exact.at.y)
        val scaled = parse("""{"action":"tap","x":500,"y":500}""", grid) as AgentAction.Tap
        assertEquals(270 to 600, scaled.at.x to scaled.at.y)
        val edge = parse("""{"action":"tap","x":1000,"y":1000}""", grid) as AgentAction.Tap
        assertEquals(539 to 1199, edge.at.x to edge.at.y)
        assertEquals(270, (parse("""{"action":"tap","coordinate":[270,600]}""") as AgentAction.Tap).at.x)
        assertTrue("outside" in rejected("""{"action":"tap","x":800,"y":600}"""))
        assertTrue(AgentLoop.usesGrid("google/gemini-3.8-flash"))
        assertTrue(AgentLoop.usesGrid("qwen/qwen3.8-27b"))
        assertFalse(AgentLoop.usesGrid("claude-sonnet-5-6"))
        assertFalse(AgentLoop.usesGrid("qwen2.5-vl-72b"))
    }

    @Test fun impossibleActionsAreExplained() {
        assertTrue("JSON" in rejected("I tapped it."))
        assertTrue("not on the current screen" in rejected("""{"action":"tap","element":99}"""))
        assertTrue("needs" in rejected("""{"action":"tap"}"""))
        assertTrue("Unknown action" in rejected("""{"action":"rm_rf"}"""))
        assertTrue("Unknown key" in rejected("""{"action":"key","key":"power"}"""))
        assertTrue("Scroll" in rejected("""{"action":"scroll","direction":"sideways"}"""))
        assertTrue("needs" in rejected("""{"action":"type","text":""}"""))
        assertEquals("back", (parse("""{"action":"key","key":"back"}""") as AgentAction.Global).name)
        assertEquals(10, (parse("""{"action":"wait","seconds":900}""") as AgentAction.Wait).seconds)
    }

    private class Phone(var looks: Int = Int.MAX_VALUE, private val problem: String? = null,
                        private val changes: Boolean = true) : AgentPhone {
        val acts = mutableListOf<AgentAction>()
        val captions = mutableListOf<String>()
        var count = 0
        override suspend fun look(): Look? = if (looks-- <= 0) null else
            Look("com.example", 540, 1200, setOf(1, 2), "[1] button \"A${if (changes) count++ else 0}\" at 10,10", "IMG$count")
        override suspend fun act(action: AgentAction, look: Look): String? { acts += action; return problem }
        override suspend fun caption(text: String) { captions += text }
    }

    private fun loop(phone: Phone, replies: List<String>, seen: MutableList<List<Message>> = mutableListOf(),
                     steps: Int = 60, blocked: Long = 0): AgentLoop {
        val queue = ArrayDeque(replies)
        return AgentLoop(phone, steps, blocked) { messages ->
            seen += messages.toList()
            Reply(if (queue.size > 1) queue.removeFirst() else queue.first(), false)
        }
    }

    @Test fun aTaskRunsToTheEndAndSendsOnlyTheNewestScreen() = runBlocking {
        val phone = Phone()
        val seen = mutableListOf<List<Message>>()
        val result = loop(phone, listOf("""{"thought":"Opening it","action":"open_app","app":"Clock"}""",
            """{"action":"tap","element":1}""", """{"action":"done","text":"Alarm set"}"""), seen).run("set an alarm")
        assertEquals("Alarm set", result.text)
        assertTrue((result as Outcome.Done).success)
        assertEquals(2, phone.acts.size)
        assertEquals(listOf("Opening it"), phone.captions)
        for (messages in seen) {
            assertEquals(Role.USER, messages.first().role)
            messages.zipWithNext { a, b -> assertNotEquals(a.role, b.role) }
            assertEquals("Only the last message has a picture", 1, messages.count { it.image != null })
            assertNotNull(messages.last().image)
            assertEquals(1, messages.count { "[1] button" in it.text })
        }
        assertTrue(seen.last().first().text.contains("set an alarm"))
    }

    @Test fun aSwitchedModelsOwnScaleIsUsedForThatStep() = runBlocking {
        val phone = Phone()
        val replies = ArrayDeque(listOf(Reply("""{"action":"tap","x":500,"y":500}""", true),
            Reply("""{"action":"tap","x":500,"y":500}""", false), Reply("""{"action":"done"}""", false)))
        AgentLoop(phone, blockedMs = 0) { replies.removeFirst() }.run("x")
        assertEquals(listOf(270 to 600, 500 to 500), phone.acts.map { (it as AgentAction.Tap).at.x to it.at.y })
    }

    @Test fun anAnswerContinuesTheTaskThatAskedForIt() = runBlocking {
        val seen = mutableListOf<List<Message>>()
        val loop = loop(Phone(), listOf("""{"action":"ask","text":"Pay 500?"}""", """{"action":"done","text":"Paid"}"""), seen)
        assertTrue(loop.run("pay the bill") is Outcome.Question)
        assertTrue(loop.run("yes") is Outcome.Done)
        assertTrue("The user answered: yes" in seen[1].last().text)
        loop.run("open maps")
        assertTrue("New task from the user: open maps" in seen[2].last().text)
    }

    @Test fun badRepliesAreCorrectedThenGivenUp() = runBlocking {
        val seen = mutableListOf<List<Message>>()
        assertTrue(loop(Phone(), listOf("oops", """{"action":"done","text":"ok"}"""), seen).run("x") is Outcome.Done)
        assertTrue("could not be used" in seen[1].last().text)
        val phone = Phone()
        assertTrue("Try another model" in loop(phone, listOf("never json")).run("x").text)
        assertTrue(phone.acts.isEmpty())
    }

    @Test fun repeatingOneStepOnAStillScreenStops() = runBlocking {
        val phone = Phone(changes = false)
        val seen = mutableListOf<List<Message>>()
        assertTrue("stuck" in loop(phone, listOf("""{"action":"tap","element":1}"""), seen).run("x").text)
        assertEquals(6, phone.acts.size)
        assertTrue(seen.any { "Try something different" in it.last().text })
        // The same tap on a changing screen, such as a Next button, is progress.
        assertTrue("stopped after 20" in loop(Phone(), listOf("""{"action":"tap","element":1}"""), steps = 20).run("x").text)
    }

    @Test fun aBlockedScreenAsksForTheUserInsteadOfTouching() = runBlocking {
        val phone = Phone(looks = 0)
        val result = loop(phone, listOf("""{"action":"tap","element":1}""")).run("x")
        assertTrue(result is Outcome.Failed)
        assertTrue(phone.acts.isEmpty())
        assertEquals(1, phone.captions.size)
    }

    @Test fun failuresReachTheModelAndHistoryStaysBounded() = runBlocking {
        val seen = mutableListOf<List<Message>>()
        loop(Phone(problem = "The screen changed."), listOf("""{"action":"tap","element":1}"""), seen, steps = 60).run("x")
        assertTrue("The action failed: The screen changed." in seen[1].last().text)
        assertTrue(seen.maxOf { it.size } <= AgentLoop.MAX_HISTORY + 1)
        assertTrue(seen.all { it.first().role == Role.USER })
        assertTrue("The task survives trimming", "The task is still: x" in seen.last().last().text)
    }

    @Test fun appNamesMatchTheWayPeopleSayThem() {
        val apps = listOf("Chrome Beta" to "c.beta", "Chrome" to "c.main", "Google Maps" to "maps", "WhatsApp" to "wa", "X" to "x")
        assertEquals("c.main", AppNames.pick("chrome", apps))
        assertEquals("maps", AppNames.pick("Maps app", apps))
        assertEquals("wa", AppNames.pick("whats app", apps))
        assertEquals("wa", AppNames.pick("WA", apps))
        assertEquals("x", AppNames.pick("X", apps))
        assertNull(AppNames.pick("Telegram", apps))
        assertNull(AppNames.pick("...", apps))
    }

    @Test fun olderAndroidErasesWholeCharacters() {
        assertEquals("ab" to 2, SkydiveEditor.erase("abc", 3, 3, false))
        assertEquals("a" to 1, SkydiveEditor.erase("a😀", 3, 3, false))
        assertEquals("ac" to 1, SkydiveEditor.erase("abc", 1, 1, true))
        assertEquals("d" to 0, SkydiveEditor.erase("abcd", 0, 3, false))
        assertNull(SkydiveEditor.erase("abc", 0, 0, false))
        assertNull(SkydiveEditor.erase("abc", 3, 3, true))
        assertNull(SkydiveEditor.erase("abc", -1, -1, false))
    }
}
