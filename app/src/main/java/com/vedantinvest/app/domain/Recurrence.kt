package com.vedantinvest.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Ported from the website's src/utils/recurrence.ts. A task that repeats (every day, on chosen
// weekdays each week, or on the same date each month) is saved as one task per date, each due
// on its own date and linked to the others by recurrenceId.

enum class RecurrenceFrequency(val label: String, val one: String, val many: String) {
    Daily("Every day", "day", "days"),
    Weekly("Every week", "week", "weeks"),
    Monthly("Every month", "month", "months"),
}

sealed interface RecurrenceEnd {
    /** For N days / weeks / months */
    data class Count(val periods: Int) : RecurrenceEnd
    /** Until a date */
    data class Until(val date: LocalDate?) : RecurrenceEnd
}

data class RecurrenceRule(
    val frequency: RecurrenceFrequency,
    /** Weekly only */
    val weekdays: Set<DayOfWeek>,
    val start: LocalDate?,
    val end: RecurrenceEnd,
)

const val MAX_OCCURRENCES = 100

/** Monday first, as the website lists them */
val WEEKDAYS: List<DayOfWeek> = listOf(
    DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY,
)

fun DayOfWeek.shortLabel() = when (this) {
    DayOfWeek.MONDAY -> "Mon"
    DayOfWeek.TUESDAY -> "Tue"
    DayOfWeek.WEDNESDAY -> "Wed"
    DayOfWeek.THURSDAY -> "Thu"
    DayOfWeek.FRIDAY -> "Fri"
    DayOfWeek.SATURDAY -> "Sat"
    DayOfWeek.SUNDAY -> "Sun"
}

fun periodName(frequency: RecurrenceFrequency, count: Int) = if (count == 1) frequency.one else frequency.many

/** The last day the rule can fall on */
private fun lastDay(rule: RecurrenceRule, start: LocalDate): LocalDate? = when (val end = rule.end) {
    is RecurrenceEnd.Until -> end.date
    is RecurrenceEnd.Count -> if (end.periods < 1) null else when (rule.frequency) {
        RecurrenceFrequency.Daily -> start.plusDays(end.periods - 1L)
        RecurrenceFrequency.Weekly -> start.plusDays(end.periods * 7L - 1)
        RecurrenceFrequency.Monthly -> start.plusMonths(end.periods - 1L)
    }
}

/**
 * Every date the task falls on, in order (may be more than MAX_OCCURRENCES, which the form
 * refuses). Monthly dates keep the start's day of the month, or the month's last day if shorter
 * (31 Jan, 28 Feb, 31 Mar).
 */
fun recurrenceDates(rule: RecurrenceRule): List<LocalDate> {
    val start = rule.start ?: return emptyList()
    val last = lastDay(rule, start) ?: return emptyList()
    if (last.isBefore(start)) return emptyList()
    val dates = mutableListOf<LocalDate>()
    if (rule.frequency == RecurrenceFrequency.Monthly) {
        var i = 0L
        while (dates.size <= MAX_OCCURRENCES) {
            val month = start.withDayOfMonth(1).plusMonths(i++)
            val date = month.withDayOfMonth(minOf(start.dayOfMonth, month.lengthOfMonth()))
            if (date.isAfter(last)) break
            dates += date
        }
        return dates
    }
    val span = ChronoUnit.DAYS.between(start, last)
    var i = 0L
    while (i <= span && dates.size <= MAX_OCCURRENCES) {
        val date = start.plusDays(i++)
        if (rule.frequency == RecurrenceFrequency.Daily || date.dayOfWeek in rule.weekdays) dates += date
    }
    return dates
}

/** "Every week on Mon, Thu for 5 weeks", "Every day until 31 Dec 2026", "Every month on day 15 for 6 months" */
fun describeRecurrence(rule: RecurrenceRule): String {
    val base = when (rule.frequency) {
        RecurrenceFrequency.Daily -> "Every day"
        RecurrenceFrequency.Weekly -> "Every week on " + WEEKDAYS.filter { it in rule.weekdays }.joinToString(", ") { it.shortLabel() }
        RecurrenceFrequency.Monthly -> "Every month on day ${rule.start?.dayOfMonth ?: "?"}"
    }
    return when (val end = rule.end) {
        is RecurrenceEnd.Until -> "$base until ${end.date?.display() ?: "?"}"
        is RecurrenceEnd.Count -> "$base for ${end.periods} ${periodName(rule.frequency, end.periods)}"
    }
}

/** Why the rule can't be saved, or null */
fun recurrenceError(rule: RecurrenceRule): String? {
    val start = rule.start ?: return "Choose the start date"
    if (rule.frequency == RecurrenceFrequency.Weekly && rule.weekdays.isEmpty()) return "Choose at least one day of the week"
    when (val end = rule.end) {
        is RecurrenceEnd.Count -> if (end.periods < 1) return "Enter how many ${rule.frequency.many} it repeats for"
        is RecurrenceEnd.Until -> {
            val until = end.date ?: return "Choose the end date"
            if (until.isBefore(start)) return "The end date is before the start date"
        }
    }
    val count = recurrenceDates(rule).size
    if (count == 0) return "No dates fall in that range"
    if (count > MAX_OCCURRENCES) return "That makes more than $MAX_OCCURRENCES tasks. Choose a shorter range."
    return null
}
