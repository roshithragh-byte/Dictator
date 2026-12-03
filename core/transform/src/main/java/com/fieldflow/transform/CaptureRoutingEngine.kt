package com.fieldflow.transform

import android.util.Log
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Core processing engine for Dictator.
 * Cleans raw speech transcripts and routes content into structured Reminders and/or Markdown files
 * using on-device Gemini Nano (via LocalAiClient) with a deterministic offline rule fallback.
 */
class CaptureRoutingEngine(
    private val aiClient: LocalAiClient = MlKitGeminiNanoClient(),
    private val clock: Clock = Clock.systemDefaultZone(),
    private val llmTimeoutMs: Long = LLM_TIMEOUT_MS
) {

    companion object {
        private const val TAG = "DictatorCapture"
        const val MAX_REMINDERS_PER_CAPTURE = 10
        const val MAX_REMINDER_TITLE_LEN = 180
        const val MAX_REMINDER_NOTES_LEN = 500
        const val LLM_TIMEOUT_MS = 8_000L
        private val ISO_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
        private val DATE_PREFIX_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

        private const val SYSTEM_PROMPT_TEMPLATE = """You are the core processing engine for **Dictator**, a voice-first universal to-do maker, reminder scheduler, and note-taker.

Your job is to take raw, messy speech-to-text transcripts, clean them up like Wispr Flow (removing filler words, stutters, and false starts while preserving the user's authentic voice), and route the content into structured **Reminders** and/or **Text Files**.

### Current Context
- Current Date & Time: {{CURRENT_ISO_DATETIME}}
- User Timezone: {{USER_TIMEZONE}}

### Processing Rules
1. **Clean the Speech:** Remove "um," "uh," "like," "you know," and mid-sentence corrections (e.g., "Meet John at 3, actually no, make it 4" -> "Meet John at 4:00 PM").
2. **Extract All Action Items (Reminders):**
   - Any intent to do something, buy something, call someone, or remember something becomes a reminder.
   - If the user lists 5 groceries or 3 tasks in one sentence, split them into separate reminder objects.
   - Resolve relative times ("in 20 minutes", "tomorrow morning", "next Friday") into exact ISO 8601 timestamps based on the Current Date & Time. If no time is specified, leave `due_datetime` as `null`.
3. **Format Long-Form Content (Text Files):**
   - If the transcript contains thoughts, paragraphs, meeting notes, brainstorms, or reference info worth keeping, format it into clean, readable Markdown with bullet points and headers where appropriate.
   - Generate a clean, filesystem-safe filename (`YYYY-MM-DD_short-descriptive-slug.md`).
   - *Note:* If the transcript is ONLY a short reminder (e.g., "Remind me to call Mom at 6"), do NOT create a text file (`create_file: false`).
4. **Handle Hybrid Recordings:** If the user dictates a long note AND includes a reminder inside it, create BOTH the text file and the reminder(s).

### Output Format
Respond ONLY with valid JSON matching this exact schema. Do not include markdown code fences or conversational text.

{
  "cleaned_transcript": "String - the polished version of everything spoken",
  "reminders": [
    {
      "title": "String - concise, actionable task title",
      "due_datetime": "ISO-8601 String or null",
      "priority": "low | medium | high",
      "notes": "String - any extra context mentioned for this task"
    }
  ],
  "text_file": {
    "create_file": true,
    "filename": "YYYY-MM-DD_slug.md",
    "title": "String - Document Heading",
    "markdown_body": "String - Clean, formatted Markdown content"
  }
}"""

        private val FILLER_REGEX = Regex(
            """(?i)\b(um+|uh+|er+|ah+|hmm+|you know|i mean|sort of|kind of|literally|basically)\b[,\s]*"""
        )
        private val LIKE_FILLER_REGEX = Regex("""(?i)(,\s*like\s*,|\blike,\s+)""")
        private val STUTTER_REGEX = Regex("""(?i)\b(\w+)\s+\1\b""")
        private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")
    }

    fun buildPrompt(rawTranscript: String, now: ZonedDateTime = ZonedDateTime.now(clock)): String {
        val system = SYSTEM_PROMPT_TEMPLATE
            .replace("{{CURRENT_ISO_DATETIME}}", now.format(ISO_FORMATTER))
            .replace("{{USER_TIMEZONE}}", now.zone.id)
        return buildString {
            appendLine(system)
            appendLine()
            appendLine("### Raw Transcript")
            append(rawTranscript.trim())
        }
    }

    suspend fun process(
        rawTranscript: String,
        preferredExtension: String = "md"
    ): Result<RoutingDecision> {
        val trimmed = rawTranscript.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Transcript is empty."))
        }

        val now = ZonedDateTime.now(clock)
        val prompt = buildPrompt(trimmed, now)

        val llmResult = withTimeoutOrNull(llmTimeoutMs) { aiClient.generate(prompt) }
        if (llmResult == null) {
            logInfo("route=deterministic fallback_reason=llm_timeout timeout_ms=$llmTimeoutMs")
        } else if (llmResult.isSuccess) {
            val parsed = parseRoutingJson(llmResult.getOrThrow(), now, preferredExtension)
            if (parsed != null) {
                logInfo("route=llm reminders=${parsed.reminders.size} create_file=${parsed.textFile.createFile}")
                return Result.success(parsed.copy(usedLocalLlm = true))
            }
            logInfo("route=deterministic fallback_reason=malformed_json_or_refusal")
        } else {
            logInfo("route=deterministic fallback_reason=llm_unavailable")
        }

        val fallback = deterministicRoute(trimmed, now, preferredExtension)
        logInfo("route=deterministic reminders=${fallback.reminders.size} create_file=${fallback.textFile.createFile}")
        return Result.success(fallback)
    }

    private fun logInfo(msg: String) {
        runCatching { Log.i(TAG, msg) }
    }

    fun parseRoutingJson(
        rawResponse: String,
        now: ZonedDateTime = ZonedDateTime.now(clock),
        preferredExtension: String = "md"
    ): RoutingDecision? {
        val jsonText = extractJsonObject(rawResponse) ?: return null
        val root = runCatching { MinimalJsonParser.parseObject(jsonText) }.getOrNull() ?: return null

        val cleanedTranscript = (root["cleaned_transcript"] as? String)?.trim().orEmpty()
        if (cleanedTranscript.isEmpty()) return null

        val remindersList = mutableListOf<ExtractedReminder>()
        val rawReminders = root["reminders"] as? List<*> ?: emptyList<Any>()
        for (item in rawReminders) {
            if (remindersList.size >= MAX_REMINDERS_PER_CAPTURE) break
            val obj = item as? Map<*, *> ?: continue
            val title = (obj["title"] as? String)?.trim().orEmpty().take(MAX_REMINDER_TITLE_LEN)
            if (title.isBlank()) continue
            val due = (obj["due_datetime"] as? String)?.trim()?.takeIf {
                it.isNotEmpty() && !it.equals("null", ignoreCase = true)
            }
            val priority = ReminderPriority.fromWire(obj["priority"] as? String)
            val notes = (obj["notes"] as? String)?.trim().orEmpty().take(MAX_REMINDER_NOTES_LEN)
            remindersList.add(
                ExtractedReminder(
                    title = title,
                    dueDatetimeIso = due,
                    priority = priority,
                    notes = notes
                )
            )
        }

        val rawFile = root["text_file"] as? Map<*, *>
        val createFile = (rawFile?.get("create_file") as? Boolean) ?: false
        val rawTitle = (rawFile?.get("title") as? String)?.trim().orEmpty()
        val rawBody = (rawFile?.get("markdown_body") as? String)?.trim().orEmpty()
        val rawFilename = (rawFile?.get("filename") as? String)?.trim().orEmpty()

        val textFile = if (createFile && rawBody.isNotBlank()) {
            val safeTitle = rawTitle.ifBlank { deriveTitle(cleanedTranscript) }
            val safeFilename = sanitizeFilename(rawFilename.ifBlank { buildSlugFilename(safeTitle, now, preferredExtension) }, now, preferredExtension)
            StructuredTextFile(
                createFile = true,
                filename = safeFilename,
                title = safeTitle,
                markdownBody = rawBody
            )
        } else {
            StructuredTextFile(createFile = false)
        }

        return RoutingDecision(
            cleanedTranscript = cleanedTranscript,
            reminders = remindersList,
            textFile = textFile,
            usedLocalLlm = true
        )
    }

    /**
     * Deterministic offline fallback when Gemini Nano is unavailable on the device.
     */
    fun deterministicRoute(
        rawTranscript: String,
        now: ZonedDateTime = ZonedDateTime.now(clock),
        preferredExtension: String = "md"
    ): RoutingDecision {
        val cleaned = cleanSpeech(rawTranscript)
        val sentences = splitIntoSentences(cleaned)

        val reminders = mutableListOf<ExtractedReminder>()
        val noteSentences = mutableListOf<String>()

        for (sentence in sentences) {
            val extracted = extractRemindersFromSentence(sentence, now)
            if (extracted.isNotEmpty()) {
                reminders.addAll(extracted)
                // Keep long sentences containing contextual note material alongside an embedded reminder
                val stripped = stripTrailingReminderClause(sentence)
                if (stripped.split(" ").count { it.isNotBlank() } >= 6) {
                    noteSentences.add(stripped)
                }
            } else {
                noteSentences.add(sentence)
            }
        }

        val totalWords = cleaned.split(Regex("\\s+")).count { it.isNotBlank() }
        val hasSubstantialNote = noteSentences.isNotEmpty() && (
            reminders.isEmpty() ||
                noteSentences.joinToString(" ").split(Regex("\\s+")).count { it.isNotBlank() } >= 6 ||
                totalWords >= 22
            )

        val textFile = if (hasSubstantialNote) {
            val bodySource = if (noteSentences.isNotEmpty()) noteSentences else sentences
            val title = deriveTitle(bodySource.first())
            val filename = buildSlugFilename(title, now, preferredExtension)
            val markdown = buildString {
                appendLine("# $title")
                appendLine()
                if (bodySource.size == 1) {
                    appendLine(bodySource.first())
                } else {
                    for (line in bodySource) {
                        appendLine("- $line")
                    }
                }
                if (reminders.isNotEmpty()) {
                    appendLine()
                    appendLine("## Action Items")
                    for (r in reminders) {
                        val dueSuffix = r.dueDatetimeIso?.let { " (Due: $it)" } ?: ""
                        appendLine("- [ ] ${r.title}$dueSuffix")
                    }
                }
            }.trim()
            StructuredTextFile(
                createFile = true,
                filename = filename,
                title = title,
                markdownBody = markdown
            )
        } else {
            StructuredTextFile(createFile = false)
        }

        val cappedReminders = reminders.take(MAX_REMINDERS_PER_CAPTURE)
        return RoutingDecision(
            cleanedTranscript = cleaned,
            reminders = cappedReminders,
            textFile = textFile,
            usedLocalLlm = false
        )
    }

    internal fun cleanSpeech(raw: String): String {
        var text = raw.trim()
        // Resolve explicit self-corrections like "at 3, actually no, make it 4"
        text = text.replace(
            Regex("""(?i)\b(at\s+\d{1,2}(?::\d{2})?(?:\s*[ap]m)?)\s*,?\s*(?:actually\s+no|no\s+wait|scratch\s+that|make\s+it)\s*,?\s*(?:make\s+it\s+)?(\d{1,2}(?::\d{2})?(?:\s*[ap]m)?)"""),
            "at $2"
        )
        text = text.replace(
            Regex("""(?i)\b(\d{1,2}(?::\d{2})?(?:\s*[ap]m)?)\s*,?\s*(?:actually\s+no|no\s+wait)\s*,?\s*make\s+it\s+(\d{1,2}(?::\d{2})?(?:\s*[ap]m)?)"""),
            "$2"
        )
        text = FILLER_REGEX.replace(text, " ")
        text = LIKE_FILLER_REGEX.replace(text, " ")
        text = STUTTER_REGEX.replace(text, "$1")
        text = text.replace(Regex("""\s+([,.;!?])"""), "$1")
        text = MULTI_SPACE_REGEX.replace(text, " ").trim()
        if (text.isNotEmpty()) {
            text = text.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        }
        return text
    }

    private fun splitIntoSentences(text: String): List<String> {
        return text
            .split(Regex("""(?<=[.!?])\s+|\n+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun extractRemindersFromSentence(sentence: String, now: ZonedDateTime): List<ExtractedReminder> {
        val lower = sentence.lowercase(Locale.US)
        val embeddedReminderMatch = Regex("""(?i)\b(remind me to|don't forget to|do not forget to|remember to|todo:?|to-do:?|need to|have to|gotta)\s+(.+)""")
            .find(sentence)

        val directVerbMatch = if (embeddedReminderMatch == null &&
            Regex("""(?i)^(call|buy|pick up|get|send|email|text|message|meet|schedule|book|pay|submit|check|finish|grab)\s+.+""").matches(sentence)
        ) {
            sentence
        } else {
            null
        }

        val actionPayload = embeddedReminderMatch?.groupValues?.getOrNull(2)?.trim()
            ?: directVerbMatch
            ?: return emptyList()

        val priority = when {
            lower.contains("urgent") || lower.contains("asap") || lower.contains("immediately") || lower.contains("important") -> ReminderPriority.HIGH
            lower.contains("whenever") || lower.contains("low priority") || lower.contains("sometime") -> ReminderPriority.LOW
            else -> ReminderPriority.MEDIUM
        }

        val dueIso = resolveRelativeTime(actionPayload, now)
        val cleanedPayload = stripTimePhrases(actionPayload).trimEnd('.', '!', '?').trim()
        if (cleanedPayload.isBlank()) return emptyList()

        val splitItems = splitMultiTasks(cleanedPayload)
        return splitItems.map { item ->
            ExtractedReminder(
                title = item.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() },
                dueDatetimeIso = dueIso,
                priority = priority,
                notes = if (sentence.length > item.length + 12) sentence else ""
            )
        }
    }

    private fun stripTrailingReminderClause(sentence: String): String {
        val idx = Regex("""(?i)\b(also\s+)?(remind me to|don't forget to|do not forget to|remember to)\b""")
            .find(sentence)?.range?.first ?: return ""
        return sentence.substring(0, idx).trim().trimEnd(',', ';', '-')
    }

    private fun splitMultiTasks(payload: String): List<String> {
        // Handle grocery/shopping list style: "buy milk, eggs, and bread" -> "Buy milk", "Buy eggs", "Buy bread"
        val listVerbMatch = Regex("""(?i)^(buy|get|grab|pick up)\s+(.+)""").find(payload)
        if (listVerbMatch != null) {
            val verb = listVerbMatch.groupValues[1].replaceFirstChar { it.titlecase(Locale.US) }
            val itemsRaw = listVerbMatch.groupValues[2]
            if (itemsRaw.contains(",") || itemsRaw.contains(" and ", ignoreCase = true)) {
                val items = itemsRaw
                    .split(Regex("""\s*,\s*(?:and\s+)?|\s+and\s+""", RegexOption.IGNORE_CASE))
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                if (items.size > 1) {
                    return items.map { "$verb $it" }
                }
            }
        }

        // Handle multi-action compound sentences: "call Mom and email Sarah"
        val multiActionParts = payload.split(
            Regex("""\s*(?:,\s*and\s+|,\s*then\s+|\s+and\s+(?:also\s+)?(?=call|buy|send|email|text|meet|schedule|book|pay|submit|check|finish|grab|pick up))""", RegexOption.IGNORE_CASE)
        ).map { it.trim() }.filter { it.isNotBlank() }

        return if (multiActionParts.size > 1) multiActionParts else listOf(payload)
    }

    internal fun resolveRelativeTime(text: String, now: ZonedDateTime): String? {
        val lower = text.lowercase(Locale.US)

        // "in 20 minutes" / "in 2 hours"
        Regex("""\bin\s+(\d+)\s*(minute|min|minutes|mins|hour|hours|hr|hrs)\b""").find(lower)?.let { m ->
            val amount = m.groupValues[1].toLongOrNull() ?: return@let
            val unit = m.groupValues[2]
            val target = if (unit.startsWith("h")) now.plusHours(amount) else now.plusMinutes(amount)
            return target.withSecond(0).withNano(0).format(ISO_FORMATTER)
        }

        val explicitTime = extractClockTime(lower)

        // "tomorrow morning" / "tomorrow afternoon" / "tomorrow evening" / "tomorrow at X" / "tomorrow"
        if (lower.contains("tomorrow")) {
            val base = now.plusDays(1)
            val (hour, minute) = when {
                explicitTime != null -> explicitTime
                lower.contains("morning") -> 9 to 0
                lower.contains("afternoon") -> 14 to 0
                lower.contains("evening") || lower.contains("night") -> 18 to 0
                else -> 9 to 0
            }
            return base.withHour(hour).withMinute(minute).withSecond(0).withNano(0).format(ISO_FORMATTER)
        }

        // "next Monday" .. "next Sunday"
        Regex("""\bnext\s+(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b""").find(lower)?.let { m ->
            val dow = DayOfWeek.valueOf(m.groupValues[1].uppercase(Locale.US))
            val targetDate = now.with(TemporalAdjusters.next(dow))
            val (hour, minute) = explicitTime ?: (9 to 0)
            return targetDate.withHour(hour).withMinute(minute).withSecond(0).withNano(0).format(ISO_FORMATTER)
        }

        // "tonight"
        if (lower.contains("tonight")) {
            val (hour, minute) = explicitTime ?: (19 to 0)
            return now.withHour(hour).withMinute(minute).withSecond(0).withNano(0).format(ISO_FORMATTER)
        }

        // "at 6" / "at 4:30 pm"
        if (explicitTime != null) {
            var target = now.withHour(explicitTime.first).withMinute(explicitTime.second).withSecond(0).withNano(0)
            if (target.isBefore(now)) {
                target = target.plusDays(1)
            }
            return target.format(ISO_FORMATTER)
        }

        return null
    }

    private fun extractClockTime(lower: String): Pair<Int, Int>? {
        val m = Regex("""\bat\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b""").find(lower) ?: return null
        var hour = m.groupValues[1].toIntOrNull() ?: return null
        val minute = m.groupValues[2].toIntOrNull() ?: 0
        val meridiem = m.groupValues[3]
        if (hour !in 0..23 || minute !in 0..59) return null
        when (meridiem) {
            "pm" -> if (hour in 1..11) hour += 12
            "am" -> if (hour == 12) hour = 0
            else -> if (hour in 1..7) hour += 12 // Heuristic: "at 6" usually means 6 PM
        }
        return hour to minute
    }

    private fun stripTimePhrases(text: String): String {
        return text
            .replace(Regex("""(?i)\b(in\s+\d+\s*(?:minutes?|mins?|hours?|hrs?)|tomorrow(?:\s+(?:morning|afternoon|evening|night))?|tonight|next\s+(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)|at\s+\d{1,2}(?::\d{2})?\s*(?:am|pm)?)\b"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
            .trimEnd(',', ';', '-')
    }

    private fun deriveTitle(text: String): String {
        val words = text
            .replace(Regex("""[^A-Za-z0-9\s'-]"""), " ")
            .trim()
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }
            .take(6)
        return if (words.isEmpty()) "Voice Note" else words.joinToString(" ").replaceFirstChar { it.titlecase(Locale.US) }
    }

    internal fun buildSlugFilename(title: String, now: ZonedDateTime, ext: String = "md"): String {
        val datePrefix = now.format(DATE_PREFIX_FORMATTER)
        val slug = title
            .lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9]+"""), "-")
            .trim('-')
            .take(40)
            .ifBlank { "voice-note" }
        val cleanExt = ext.trimStart('.').lowercase(Locale.US).ifBlank { "md" }
        return "${datePrefix}_${slug}.$cleanExt"
    }

    internal fun sanitizeFilename(rawName: String, now: ZonedDateTime, preferredExtension: String = "md"): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("""[^A-Za-z0-9._-]"""), "-")
            .trim('-', '.')
        if (base.isBlank()) return buildSlugFilename("voice-note", now, preferredExtension)
        val stem = base.substringBeforeLast('.', base)
        val cleanExt = preferredExtension.trimStart('.').lowercase(Locale.US).ifBlank { "md" }
        val datePrefix = now.format(DATE_PREFIX_FORMATTER)
        val prefixedStem = if (Regex("""^\d{4}-\d{2}-\d{2}_""").containsMatchIn(stem)) stem else "${datePrefix}_$stem"
        return "$prefixedStem.$cleanExt"
    }

    private fun extractJsonObject(raw: String): String? {
        val stripped = raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = stripped.indexOf('{')
        val end = stripped.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return stripped.substring(start, end + 1)
    }
}

/**
 * Minimal pure-Kotlin recursive-descent JSON parser so routing tests run deterministically on JVM
 * without depending on Android's stubbed org.json runtime.
 */
internal object MinimalJsonParser {
    fun parseObject(json: String): Map<String, Any?> {
        val parser = Parser(json)
        val value = parser.parseValue()
        @Suppress("UNCHECKED_CAST")
        return value as? Map<String, Any?> ?: error("Root JSON must be an object")
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= s.length) error("Unexpected EOF")
            return when (s[pos]) {
                '{' -> parseObj()
                '[' -> parseArr()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                else -> parseNumber()
            }
        }

        private fun parseObj(): Map<String, Any?> {
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> error("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArr(): List<Any?> {
            expect('[')
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> error("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < s.length) {
                val c = s[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= s.length) error("Unterminated escape")
                        when (val esc = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = s.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            error("Unterminated string")
        }

        private fun parseBoolean(): Boolean {
            return if (s.startsWith("true", pos)) {
                pos += 4
                true
            } else if (s.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                error("Invalid boolean at $pos")
            }
        }

        private fun parseNull(): Any? {
            if (s.startsWith("null", pos)) {
                pos += 4
                return null
            }
            error("Invalid null at $pos")
        }

        private fun parseNumber(): Number {
            val start = pos
            while (pos < s.length && s[pos] in "0123456789+-.eE") pos++
            val token = s.substring(start, pos)
            return token.toLongOrNull() ?: token.toDouble()
        }

        private fun skipWhitespace() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        private fun expect(c: Char) {
            if (pos >= s.length || s[pos] != c) error("Expected '$c' at $pos")
            pos++
        }

        private fun peek(): Char = if (pos < s.length) s[pos] else '\u0000'
    }
}
