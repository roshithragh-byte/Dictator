package com.fieldflow.transform

enum class ReminderPriority(val wireValue: String) {
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high");

    companion object {
        fun fromWire(value: String?): ReminderPriority = when (value?.trim()?.lowercase()) {
            "low" -> LOW
            "high" -> HIGH
            else -> MEDIUM
        }
    }
}

enum class RouteOutcomeType {
    REMINDERS_ONLY,
    NOTE_ONLY,
    HYBRID,
    EMPTY
}

data class ExtractedReminder(
    val title: String,
    val dueDatetimeIso: String? = null,
    val priority: ReminderPriority = ReminderPriority.MEDIUM,
    val notes: String = ""
)

data class StructuredTextFile(
    val createFile: Boolean = false,
    val filename: String = "",
    val title: String = "",
    val markdownBody: String = ""
)

data class RoutingDecision(
    val cleanedTranscript: String,
    val reminders: List<ExtractedReminder> = emptyList(),
    val textFile: StructuredTextFile = StructuredTextFile(),
    val usedLocalLlm: Boolean = false
) {
    val routeType: RouteOutcomeType
        get() = when {
            reminders.isNotEmpty() && textFile.createFile -> RouteOutcomeType.HYBRID
            reminders.isNotEmpty() -> RouteOutcomeType.REMINDERS_ONLY
            textFile.createFile -> RouteOutcomeType.NOTE_ONLY
            else -> RouteOutcomeType.EMPTY
        }
}
