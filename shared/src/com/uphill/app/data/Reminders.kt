package com.uphill.app.data

import java.time.LocalDate
import java.time.LocalDateTime

/** One notification to show: about [task], or about the whole day in the evening. */
data class Reminder(val at: LocalDateTime, val task: Long?, val title: String, val text: String)

/** Works out which notifications are due and when. Showing them is up to each system. */
object Reminders {
    /** What to remind of after [after], up to and including [until]. */
    fun between(state: AppState, after: LocalDateTime, until: LocalDateTime): List<Reminder> {
        val days = generateSequence(after.toLocalDate()) { it.plusDays(1) }.takeWhile { it <= until.toLocalDate() }
        return days.flatMap { on(state, it) }.filter { it.at > after && it.at <= until }.sortedBy { it.at }.toList()
    }

    fun next(state: AppState, after: LocalDateTime): LocalDateTime? = between(state, after, after.plusDays(7)).firstOrNull()?.at

    private fun on(state: AppState, day: LocalDate): List<Reminder> {
        val open = state.tasksOn(day).filter { !it.done }
        val timed = open.filter { it.time >= 0 }
            .map { Reminder(day.atStartOfDay().plusMinutes(it.time.toLong()), it.id, it.title, "${it.weight.label} task on today's climb") }
        val hour = state.settings.eveningNudge
        if (hour == 0 || open.isEmpty()) return timed
        val names = open.take(3).joinToString(", ") { it.title } + if (open.size > 3) " and ${open.size - 3} more" else ""
        return timed + Reminder(day.atTime(hour, 0), null, if (open.size == 1) "One task from the top" else "${open.size} tasks from the top", names)
    }
}

/** What the notification says when a focus session or a break has run its full time. */
fun endTitle(session: FocusSession): String = if (session.isBreak) "Break's over" else "Time's up"

fun endText(state: AppState, session: FocusSession): String =
    if (session.isBreak) "Ready for the next push?" else "Did you finish “${state.tasks.firstOrNull { it.id == session.taskId }?.title ?: "your task"}”?"

/** What the user hears back after answering that. */
fun answerText(title: String, done: Boolean): String =
    if (done) "“$title” is done. The boulder moved up." else "“$title” stays on your list. The boulder waits for you."

/** What the timer is for, under the time left. */
fun focusName(state: AppState, session: FocusSession): String =
    if (session.isBreak) "Break" else state.tasks.firstOrNull { it.id == session.taskId }?.title ?: "Focus"

/** The time left as a clock shows it, 24:35 or 1:05:00. It reaches 0:00 only at the very end. */
fun clockText(left: Long): String {
    val s = (left.coerceAtLeast(0) + 999) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(java.util.Locale.ENGLISH, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(java.util.Locale.ENGLISH, s / 60, s % 60)
}

/** Minutes since midnight as people say them: 6:30 PM. */
fun timeText(minutes: Int): String {
    val hour = minutes / 60
    return "%d:%02d %s".format(java.util.Locale.ENGLISH, if (hour % 12 == 0) 12 else hour % 12, minutes % 60, if (hour < 12) "AM" else "PM")
}

private val TIME = Regex("""(\d{1,2})(?:\s*[:.]\s*(\d{2}))?\s*(?:([ap])\.?\s*m?\.?)?""")

/** Understands 7, 7pm, 7:30 pm, 19:30 and 7.30. Null for anything else. */
fun parseTime(text: String): Int? {
    val (h, m, half) = TIME.matchEntire(text.trim().lowercase())?.destructured ?: return null
    val hour = h.toInt()
    val minute = m.ifEmpty { "0" }.toInt()
    if (minute > 59) return null
    return when {
        half.isEmpty() -> if (hour > 23) null else hour * 60 + minute
        hour !in 1..12 -> null
        else -> (hour % 12 + if (half == "p") 12 else 0) * 60 + minute
    }
}
