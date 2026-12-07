package com.vedantinvest.app

import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.data.Task
import com.vedantinvest.app.domain.NO_LEAD_SOURCE
import com.vedantinvest.app.domain.RecurrenceEnd
import com.vedantinvest.app.domain.RecurrenceFrequency
import com.vedantinvest.app.domain.RecurrenceRule
import com.vedantinvest.app.domain.TaskSort
import com.vedantinvest.app.domain.commissionEntry
import com.vedantinvest.app.domain.describeRecurrence
import com.vedantinvest.app.domain.displayProductType
import com.vedantinvest.app.domain.isUpcomingRepeat
import com.vedantinvest.app.domain.matches
import com.vedantinvest.app.domain.recurrenceDates
import com.vedantinvest.app.domain.recurrenceError
import com.vedantinvest.app.domain.summariseBySource
import com.vedantinvest.app.domain.taskComparator
import com.vedantinvest.app.domain.toDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Date

// Rules added on the website in December 2026 (recurrence.test.ts, taskService.test.ts,
// commission.test.ts, policyUtils.test.ts), kept the same in the app
class WebsiteParityTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    private fun task(
        id: String,
        priority: String = "medium",
        deadline: LocalDate? = null,
        created: Long = 0,
        status: String = "in_progress",
        recurrenceId: String? = null,
    ) = Task(
        id = id, title = id, description = null, status = status, priority = priority,
        assigneeId = "a", assigneeName = "A", participants = emptyList(), observers = emptyList(),
        createdById = "a", createdByName = "A", deadline = deadline?.toDate(),
        relatedPolicyId = null, relatedPolicyholderName = null, relatedPolicyNumber = null, relatedLeadId = null, relatedLeadName = null,
        createdAt = Date(created), updatedAt = Date(created), completedAt = null, archived = false, quotedAt = null,
        history = emptyList(), messageCount = 0, readCounts = emptyMap(), hasVisibleTo = true, recurrenceId = recurrenceId,
    )

    // Recurring tasks

    @Test fun weeklyRepeatsFallOnTheChosenDays() {
        val rule = RecurrenceRule(RecurrenceFrequency.Weekly, setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), d(2026, 12, 7), RecurrenceEnd.Count(2))
        assertEquals(listOf(d(2026, 12, 7), d(2026, 12, 10), d(2026, 12, 14), d(2026, 12, 17)), recurrenceDates(rule))
        assertEquals("Every week on Mon, Thu for 2 weeks", describeRecurrence(rule))
    }

    @Test fun monthlyRepeatsUseTheMonthsLastDayWhenShorter() {
        val rule = RecurrenceRule(RecurrenceFrequency.Monthly, emptySet(), d(2027, 1, 31), RecurrenceEnd.Count(3))
        assertEquals(listOf(d(2027, 1, 31), d(2027, 2, 28), d(2027, 3, 31)), recurrenceDates(rule))
    }

    @Test fun dailyRepeatsUntilADate() {
        val rule = RecurrenceRule(RecurrenceFrequency.Daily, emptySet(), d(2026, 12, 30), RecurrenceEnd.Until(d(2027, 1, 2)))
        assertEquals(4, recurrenceDates(rule).size)
        assertNull(recurrenceError(rule))
    }

    @Test fun refusesBadOrHugeRepeats() {
        assertEquals("Choose at least one day of the week", recurrenceError(RecurrenceRule(RecurrenceFrequency.Weekly, emptySet(), d(2026, 12, 7), RecurrenceEnd.Count(2))))
        assertEquals("The end date is before the start date", recurrenceError(RecurrenceRule(RecurrenceFrequency.Daily, emptySet(), d(2026, 12, 7), RecurrenceEnd.Until(d(2026, 12, 1)))))
        assertTrue(recurrenceError(RecurrenceRule(RecurrenceFrequency.Daily, emptySet(), d(2026, 12, 7), RecurrenceEnd.Count(200)))!!.startsWith("That makes more than"))
    }

    @Test fun repeatsShowOnlyFromThreeDaysBeforeTheirDate() {
        val today = d(2026, 12, 7)
        assertFalse(isUpcomingRepeat(task("in3", deadline = d(2026, 12, 10), recurrenceId = "r"), today))
        assertTrue(isUpcomingRepeat(task("in4", deadline = d(2026, 12, 11), recurrenceId = "r"), today))
        assertFalse(isUpcomingRepeat(task("plain", deadline = d(2027, 1, 1)), today)) // Not a repeat
        assertFalse(isUpcomingRepeat(task("done", deadline = d(2027, 1, 1), status = "completed", recurrenceId = "r"), today))
    }

    // Sorting

    @Test fun sortsByDeadlineWithUndatedTasksLastAndPriorityBreakingTies() {
        val tasks = listOf(
            task("none", priority = "high"),
            task("late-low", priority = "low", deadline = d(2026, 12, 20)),
            task("soon-low", priority = "low", deadline = d(2026, 12, 8)),
            task("soon-high", priority = "high", deadline = d(2026, 12, 8)),
        )
        assertEquals(listOf("soon-high", "soon-low", "late-low", "none"), tasks.sortedWith(taskComparator(TaskSort.DeadlineSoonest)).map { it.id })
        assertEquals(listOf("late-low", "soon-high", "soon-low", "none"), tasks.sortedWith(taskComparator(TaskSort.DeadlineLatest)).map { it.id })
    }

    @Test fun sortsByPriorityNewestFirstWithinAPriority() {
        val tasks = listOf(task("old-high", "high", created = 1), task("low", "low", created = 5), task("new-high", "high", created = 9))
        assertEquals(listOf("new-high", "old-high", "low"), tasks.sortedWith(taskComparator(TaskSort.Priority)).map { it.id })
    }

    // Product names

    @Test fun showsFullProductNamesAndMiscAsTravel() {
        assertEquals("Two Wheeler", displayProductType("TW"))
        assertEquals("Travel", displayProductType("misc"))
        assertEquals("Travel", displayProductType("MISD"))
        assertEquals("Surety Bonds", displayProductType("Surety"))
        assertEquals("Something Else", displayProductType(" Something Else "))
        assertTrue(Policy("p", mapOf("productType" to "TW")).matches("two wheeler"))
    }

    // Commission by lead source

    @Test fun commissionByLeadSourceMergesSpellingsAndPutsNotRecordedLast() {
        fun p(id: String, source: String, commission: String) = Policy(
            id, mapOf("leadSource" to source, "netPremium" to "1000", "commissionPercent" to commission, "startDate" to "2026-12-01"),
        )
        val rows = summariseBySource(listOf(p("1", "google ", "10"), p("2", "Google", "5"), p("3", "", "20"), p("4", "Bapu", "1")).map(::commissionEntry))
        assertEquals(listOf("Google", "Bapu", NO_LEAD_SOURCE), rows.map { it.key })
        assertEquals(150.0, rows.first().commission, 0.001)
        assertEquals(2, rows.first().policies)
    }
}
