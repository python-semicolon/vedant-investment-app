package com.vedantinvest.app

import com.vedantinvest.app.data.Lead
import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.domain.CommissionStatus
import com.vedantinvest.app.domain.StageChange
import com.vedantinvest.app.domain.commissionEntry
import com.vedantinvest.app.domain.expiringPolicies
import com.vedantinvest.app.domain.financialYearLabel
import com.vedantinvest.app.domain.financialYearMonths
import com.vedantinvest.app.domain.financialYearOf
import com.vedantinvest.app.domain.formatDays
import com.vedantinvest.app.domain.leadQuoteTimes
import com.vedantinvest.app.domain.leadStageStamps
import com.vedantinvest.app.domain.lineOfBusiness
import com.vedantinvest.app.domain.nextTermDates
import com.vedantinvest.app.domain.parseDay
import com.vedantinvest.app.domain.premium
import com.vedantinvest.app.domain.stageChange
import com.vedantinvest.app.domain.taskVisibleTo
import com.vedantinvest.app.domain.toDate
import com.vedantinvest.app.domain.whatsappNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

// The same rules as the website's tests (src/utils/*.test.ts in the web repository)
class RulesTest {
    private fun policy(id: String, vararg fields: Pair<String, Any?>) = Policy(id, mapOf(*fields))
    private fun day(d: Int) = LocalDate.of(2026, 11, d)

    @Test fun parsesStoredDatesAsLocalDays() {
        assertEquals(LocalDate.of(2026, 10, 6), parseDay("2026-10-06"))
        assertEquals(LocalDate.of(2026, 3, 5), parseDay("05/03/2026"))
        assertNull(parseDay(""))
        assertNull(parseDay("not a date"))
    }

    @Test fun remindersShowFrom30DaysBeforeTo10DaysAfterExpiry() {
        val today = day(20)
        val list = listOf(
            policy("soon", "expiryDate" to "2026-12-10"),
            policy("far", "expiryDate" to "2027-01-30"),
            policy("expired", "expiryDate" to "2026-11-15"),
            policy("long-gone", "expiryDate" to "2026-11-01"),
            policy("one-time", "expiryDate" to "2026-11-25", "isOneTimePolicy" to true),
            policy("renewed", "expiryDate" to "2026-11-25", "renewedForExpiry" to "2026-11-25"),
        )
        val due = expiringPolicies(list, today)
        assertEquals(listOf("expired", "soon"), due.map { it.policy.id })
        assertEquals(-5L, due.first().daysRemaining)
    }

    @Test fun pointsOutANewerPolicyForTheSameVehicle() {
        val old = policy("old", "expiryDate" to "2026-11-15", "registrationNo" to "MH 12 AB 1234")
        val newer = policy("new", "expiryDate" to "2027-11-15", "registrationNo" to "MH12AB1234")
        assertEquals("2027-11-15", expiringPolicies(listOf(old, newer), day(20)).first { it.policy.id == "old" }.newerPolicyExpiry)
    }

    @Test fun nextTermStartsTheDayAfterExpiry() {
        assertEquals("2026-11-16" to "2027-11-15", nextTermDates("2026-11-15"))
    }

    @Test fun premiumPrefersTotalPremium() {
        assertEquals(1234.0, policy("a", "totalPremium" to "1,234", "premiumAmount" to 99).premium(), 0.0)
        assertEquals(99.0, policy("b", "totalPremium" to "", "premiumAmount" to 99).premium(), 0.0)
    }

    @Test fun lineOfBusinessFromProductType() {
        assertEquals("Motor Insurance", policy("a", "productType" to "TW").lineOfBusiness())
        assertEquals("Marine Insurance", policy("b", "productType" to "MARINE CARGO").lineOfBusiness())
        assertEquals("Health Insurance", policy("c", "productType" to "GHI").lineOfBusiness())
        assertEquals("Motor Insurance", policy("d", "registrationNo" to "MH01").lineOfBusiness())
        assertEquals("Miscellaneous Insurance", policy("e").lineOfBusiness())
    }

    @Test fun commissionIsAPercentOfNetPremiumOrAnAmount() {
        val percent = commissionEntry(policy("a", "netPremium" to "10,000", "commissionPercent" to "15", "startDate" to "2026-05-03"))
        assertEquals(1500.0, percent.commission, 0.0)
        assertEquals("2026-05", percent.monthKey)
        assertEquals(CommissionStatus.Calculated, percent.status)
        val amount = commissionEntry(policy("b", "commissionAmount" to "750", "netPremium" to "5000"))
        assertEquals(750.0, amount.commission, 0.0)
        assertEquals(15.0, amount.percent!!, 0.0)
        assertEquals(CommissionStatus.MissingNetPremium, commissionEntry(policy("c", "commissionPercent" to "10")).status)
        assertEquals(CommissionStatus.MissingCommission, commissionEntry(policy("d", "netPremium" to "100")).status)
    }

    @Test fun financialYearRunsAprilToMarch() {
        assertEquals(2026, financialYearOf("2027-02"))
        assertEquals(2026, financialYearOf("2026-04"))
        assertEquals("FY 2026-27", financialYearLabel(2026))
        assertEquals("2026-04", financialYearMonths(2026).first())
        assertEquals("2027-03", financialYearMonths(2026).last())
    }

    private fun lead(stage: String, created: LocalDate = day(1), quoted: LocalDate? = null, closed: LocalDate? = null, converted: String? = null) = Lead(
        id = "l", name = "Asha", phone = null, email = null, interestedIn = null, expectedPremium = null, stage = stage,
        lostReason = null, leadSource = null, assignedTo = null, nextFollowUpDate = null, notes = null, lastInteractionAt = null,
        lastInteractionSummary = null, convertedPolicyId = converted, convertedAt = null, quotedAt = quoted?.toDate(),
        closedAt = closed?.toDate(), createdAt = created.toDate(), updatedAt = created.toDate(),
    )

    @Test fun leadStagesFollowThePipelineRules() {
        assertTrue(stageChange(lead("new"), "quote-sent") is StageChange.Ok)
        assertTrue(stageChange(lead("won"), "negotiation") is StageChange.Error)
        assertTrue(stageChange(lead("lost"), "contacted") is StageChange.Ok)
        assertTrue(stageChange(lead("won", converted = "p1"), "contacted") is StageChange.Error)
        assertEquals(StageChange.Error("Give a reason the lead was lost"), stageChange(lead("new"), "lost", " "))
    }

    @Test fun quoteAndCloseDatesAreStampedOnStageChanges() {
        val now = day(20).toDate()
        assertEquals(now, leadStageStamps("contacted", null, null, "quote-sent", now).quotedAt)
        assertNull(leadStageStamps("negotiation", day(3).toDate(), null, "quote-sent", now).quotedAt)
        assertEquals(now, leadStageStamps("negotiation", day(3).toDate(), null, "won", now).closedAt)
        assertTrue(leadStageStamps("lost", null, day(10).toDate(), "contacted", now).clearClosed)
    }

    @Test fun quoteTimesCountDays() {
        val closed = leadQuoteTimes(lead("won", day(1), day(4), day(11)), day(20))
        assertEquals(3L, closed.toQuoteDays)
        assertEquals(7L, closed.quoteToCloseDays)
        assertEquals(16L, leadQuoteTimes(lead("quote-sent", day(1), day(4)), day(20)).openDays)
        assertNull(leadQuoteTimes(lead("contacted", day(1), day(4), day(9)), day(20)).quoteToCloseDays)
        assertEquals("Same day", formatDays(0))
        assertEquals("1 day", formatDays(1))
        assertEquals("2.3 days", formatDays(2.25))
    }

    @Test fun tasksAreVisibleOnlyToTheirPeople() {
        assertEquals(listOf("ved"), taskVisibleTo("ved", "ved", emptyList(), emptyList()))
        assertEquals(listOf("ved", "asha", "raj", "mina"), taskVisibleTo("ved", "asha", listOf("raj", "asha"), listOf("mina")))
    }

    @Test fun whatsappNumbersGetTheIndianCode() {
        assertEquals("919876543210", whatsappNumber("98765 43210"))
        assertEquals("919876543210", whatsappNumber("09876543210"))
        assertNull(whatsappNumber("12345"))
    }

    private fun repeatTask(deadline: LocalDate, status: String = "in_progress") = com.vedantinvest.app.data.Task(
        id = "t", title = "Google reviews", description = null, status = status, priority = "medium", assigneeId = "a", assigneeName = "A",
        participants = emptyList(), observers = emptyList(), createdById = "a", createdByName = "A", deadline = deadline.toDate(),
        relatedPolicyId = null, relatedPolicyholderName = null, relatedPolicyNumber = null, relatedLeadId = null, relatedLeadName = null,
        createdAt = day(1).toDate(), updatedAt = day(1).toDate(), completedAt = null, archived = false, quotedAt = null,
        history = emptyList(), messageCount = 0, readCounts = emptyMap(), hasVisibleTo = true, recurrenceId = "r1",
    )

    @Test fun repeatsShowThreeDaysBeforeTheirDate() {
        val today = day(2)
        assertTrue(com.vedantinvest.app.domain.isUpcomingRepeat(repeatTask(day(6)), today))
        assertEquals(false, com.vedantinvest.app.domain.isUpcomingRepeat(repeatTask(day(5)), today))
        assertEquals(false, com.vedantinvest.app.domain.isUpcomingRepeat(repeatTask(day(9), status = "completed"), today))
    }

    @Test fun spotsNewerAppVersions() {
        assertTrue(com.vedantinvest.app.data.UpdateCheck.isNewer("v1.1.1", "1.1.0"))
        assertTrue(com.vedantinvest.app.data.UpdateCheck.isNewer("1.10.0", "1.9.2"))
        assertEquals(false, com.vedantinvest.app.data.UpdateCheck.isNewer("v1.1.0", "1.1.0"))
        assertEquals(false, com.vedantinvest.app.data.UpdateCheck.isNewer("1.0.2", "1.1.0"))
    }
}
