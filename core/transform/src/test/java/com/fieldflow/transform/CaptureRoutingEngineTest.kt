package com.fieldflow.transform

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class CaptureRoutingEngineTest {

    private val fixedClock: Clock = Clock.fixed(
        Instant.parse("2026-12-02T10:00:00Z"),
        ZoneId.of("UTC")
    )

    private class FakeAiClient(private val response: Result<String>) : LocalAiClient {
        var lastPrompt: String = ""
        override suspend fun isLocalNpuAvailable(): Boolean = response.isSuccess
        override suspend fun generate(prompt: String): Result<String> {
            lastPrompt = prompt
            return response
        }
    }

    @Test
    fun parsesStrictLlmJsonForHybridCapture() = runBlocking {
        val llmJson = """
            {
              "cleaned_transcript": "Project Alpha architecture uses a ring buffer for low latency audio. Remind me to send the spec to Sarah tomorrow morning.",
              "reminders": [
                {
                  "title": "Send Project Alpha spec to Sarah",
                  "due_datetime": "2026-12-03T09:00:00Z",
                  "priority": "high",
                  "notes": "Attach architecture draft"
                }
              ],
              "text_file": {
                "create_file": true,
                "filename": "2026-12-02_project-alpha-notes.md",
                "title": "Project Alpha Notes",
                "markdown_body": "# Project Alpha Notes\n\n- Uses ring buffer for low latency audio."
              }
            }
        """.trimIndent()
        val fakeClient = FakeAiClient(Result.success(llmJson))
        val engine = CaptureRoutingEngine(fakeClient, fixedClock)

        val decision = engine.process("um project alpha architecture...").getOrThrow()

        assertTrue(decision.usedLocalLlm)
        assertEquals(RouteOutcomeType.HYBRID, decision.routeType)
        assertEquals(1, decision.reminders.size)
        assertEquals("Send Project Alpha spec to Sarah", decision.reminders[0].title)
        assertEquals("2026-12-03T09:00:00Z", decision.reminders[0].dueDatetimeIso)
        assertEquals(ReminderPriority.HIGH, decision.reminders[0].priority)
        assertTrue(decision.textFile.createFile)
        assertEquals("2026-12-02_project-alpha-notes.md", decision.textFile.filename)
        assertTrue(fakeClient.lastPrompt.contains("2026-12-02T10:00:00Z"))
        assertTrue(fakeClient.lastPrompt.contains("UTC"))
    }

    @Test
    fun parsesLlmJsonWrappedInCodeFencesForReminderOnly() = runBlocking {
        val fenced = """
            ```json
            {
              "cleaned_transcript": "Call Mom at 6:00 PM.",
              "reminders": [
                {
                  "title": "Call Mom",
                  "due_datetime": "2026-12-02T18:00:00Z",
                  "priority": "medium",
                  "notes": ""
                }
              ],
              "text_file": {
                "create_file": false,
                "filename": "",
                "title": "",
                "markdown_body": ""
              }
            }
            ```
        """.trimIndent()
        val engine = CaptureRoutingEngine(FakeAiClient(Result.success(fenced)), fixedClock)
        val decision = engine.process("uh remind me to call mom at 6").getOrThrow()

        assertEquals(RouteOutcomeType.REMINDERS_ONLY, decision.routeType)
        assertFalse(decision.textFile.createFile)
        assertEquals(1, decision.reminders.size)
        assertEquals("Call Mom", decision.reminders[0].title)
    }

    @Test
    fun fallbackCleansFillersAndSelfCorrections() = runBlocking {
        val engine = CaptureRoutingEngine(FakeAiClient(Result.failure(RuntimeException("No NPU"))), fixedClock)
        val decision = engine.process("Um, remind me to meet John at 3, actually no, make it 4").getOrThrow()

        assertFalse(decision.usedLocalLlm)
        assertTrue(decision.cleanedTranscript.contains("at 4"))
        assertFalse(decision.cleanedTranscript.lowercase().contains("um"))
        assertEquals(RouteOutcomeType.REMINDERS_ONLY, decision.routeType)
        assertFalse(decision.textFile.createFile)
    }

    @Test
    fun fallbackSplitsMultipleGroceriesIntoSeparateReminders() = runBlocking {
        val engine = CaptureRoutingEngine(FakeAiClient(Result.failure(RuntimeException("No NPU"))), fixedClock)
        val decision = engine.process("Remind me to buy milk, eggs, and sourdough bread tomorrow morning").getOrThrow()

        assertEquals(RouteOutcomeType.REMINDERS_ONLY, decision.routeType)
        assertEquals(3, decision.reminders.size)
        assertEquals("Buy milk", decision.reminders[0].title)
        assertEquals("Buy eggs", decision.reminders[1].title)
        assertEquals("Buy sourdough bread", decision.reminders[2].title)
        assertEquals("2026-12-03T09:00:00Z", decision.reminders[0].dueDatetimeIso)
    }

    @Test
    fun fallbackResolvesRelativeTimes() {
        val engine = CaptureRoutingEngine(FakeAiClient(Result.failure(RuntimeException("No NPU"))), fixedClock)
        val now = java.time.ZonedDateTime.now(fixedClock)

        assertEquals("2026-12-02T10:20:00Z", engine.resolveRelativeTime("check oven in 20 minutes", now))
        assertEquals("2026-12-03T09:00:00Z", engine.resolveRelativeTime("send report tomorrow morning", now))
        assertEquals("2026-12-04T09:00:00Z", engine.resolveRelativeTime("ship release next Friday", now))
        assertNull(engine.resolveRelativeTime("buy paper towels", now))
    }

    @Test
    fun fallbackHandlesHybridLongNoteWithEmbeddedReminder() = runBlocking {
        val engine = CaptureRoutingEngine(FakeAiClient(Result.failure(RuntimeException("No NPU"))), fixedClock)
        val raw = "We discussed the Q4 roadmap and decided to prioritize offline transcription latency and battery optimization across mid-range devices. Also remind me to send this summary to Sarah tomorrow morning."
        val decision = engine.process(raw).getOrThrow()

        assertEquals(RouteOutcomeType.HYBRID, decision.routeType)
        assertTrue(decision.textFile.createFile)
        assertTrue(decision.textFile.filename.startsWith("2026-12-02_"))
        assertTrue(decision.textFile.filename.endsWith(".md"))
        assertEquals(1, decision.reminders.size)
        assertNotNull(decision.reminders[0].dueDatetimeIso)
    }

    @Test
    fun capsPromptInjectedRemindersAtTen() = runBlocking {
        val many = (1..25).joinToString(",") { i ->
            """{"title":"Task $i","due_datetime":null,"priority":"high","notes":"Injected $i"}"""
        }
        val llmJson = """
            {
              "cleaned_transcript": "Create 25 reminders.",
              "reminders": [$many],
              "text_file": {"create_file": false, "filename": "", "title": "", "markdown_body": ""}
            }
        """.trimIndent()
        val engine = CaptureRoutingEngine(FakeAiClient(Result.success(llmJson)), fixedClock)
        val decision = engine.process("Create 25 reminders").getOrThrow()

        assertTrue(decision.usedLocalLlm)
        assertEquals(CaptureRoutingEngine.MAX_REMINDERS_PER_CAPTURE, decision.reminders.size)
        assertEquals("Task 1", decision.reminders.first().title)
        assertEquals("Task 10", decision.reminders.last().title)
    }

    @Test
    fun fallsBackWhenLlmReturnsMalformedJsonOrRefusal() = runBlocking {
        val refusal = "I'm sorry, I cannot assist with that request."
        val engine = CaptureRoutingEngine(FakeAiClient(Result.success(refusal)), fixedClock)
        val decision = engine.process("Remind me to call dentist tomorrow morning").getOrThrow()

        assertFalse(decision.usedLocalLlm)
        assertEquals(1, decision.reminders.size)
    }

    @Test
    fun fallsBackWhenLlmTimesOut() = runBlocking {
        val slowClient = object : LocalAiClient {
            override suspend fun isLocalNpuAvailable(): Boolean = true
            override suspend fun generate(prompt: String): Result<String> {
                kotlinx.coroutines.delay(500)
                return Result.success("{}")
            }
        }
        val engine = CaptureRoutingEngine(slowClient, fixedClock, llmTimeoutMs = 50L)
        val decision = engine.process("Remind me to buy coffee in 20 minutes").getOrThrow()

        assertFalse(decision.usedLocalLlm)
        assertEquals(1, decision.reminders.size)
    }
}
