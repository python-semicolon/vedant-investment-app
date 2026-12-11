package com.vedantinvest.app

import com.vedantinvest.app.data.ClientContact
import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.domain.CROSS_SELL_PRODUCTS
import com.vedantinvest.app.domain.ContactStatus
import com.vedantinvest.app.domain.clientContactState
import com.vedantinvest.app.domain.clientKeyOf
import com.vedantinvest.app.domain.contactsThisQuarter
import com.vedantinvest.app.domain.crossSellProfile
import com.vedantinvest.app.domain.crossSellTaskDraft
import com.vedantinvest.app.domain.nextContactDate
import com.vedantinvest.app.domain.opportunityReason
import com.vedantinvest.app.domain.quarterOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

// The same cases as the website's tests (src/utils/clientContact.test.ts, crossSell.test.ts)
class ClientRulesTest {
    private val today = LocalDate.of(2026, 11, 14)
    private fun record(vararg dates: String, reminder: String? = null) = ClientContact("a", "A", dates.toList(), reminder, null, null)
    private fun policy(id: String, product: String) = Policy(id, mapOf("policyholderName" to "Hinpa Inc", "productType" to product))

    @Test fun clientKeysIgnoreTitlesAndPunctuation() {
        assertEquals("ATUL-PATEL", clientKeyOf("Mr. Atul  Patel"))
        assertEquals("ATUL-PATEL", clientKeyOf("atul patel"))
        assertEquals("HINPA", clientKeyOf("M/S Hinpa Pvt. Ltd."))
        assertNull(clientKeyOf("  "))
    }

    @Test fun quartersAndContactsInThem() {
        val q = quarterOf(today)
        assertEquals(LocalDate.of(2026, 10, 1), q.start)
        assertEquals(LocalDate.of(2026, 12, 31), q.end)
        assertEquals("Oct–Dec 2026", q.label)
        assertEquals(47L, q.daysLeft)
        assertEquals(2, contactsThisQuarter(listOf("2026-09-30", "2026-10-01", "2026-11-02", "2026-11-02", "2027-01-01"), today))
    }

    @Test fun nextContactFollowsTheRules() {
        assertEquals("2026-11-20", nextContactDate(record("2026-11-01", reminder = "2026-11-20"), today))
        assertNull(nextContactDate(null, today))
        assertNull(nextContactDate(record(), today))
        assertEquals("2026-11-04", nextContactDate(record("2026-10-05"), today))
        assertEquals("2026-08-31", nextContactDate(record("2026-08-01"), today))
        assertEquals("2026-12-24", nextContactDate(record("2026-11-25"), LocalDate.of(2026, 12, 1)))
        assertEquals("2026-12-28", nextContactDate(record("2026-12-27"), LocalDate.of(2026, 12, 28)))
        assertEquals("2027-01-01", nextContactDate(record("2026-10-02", "2026-10-20", "2026-11-10"), today))
    }

    @Test fun contactStatus() {
        assertEquals(ContactStatus.Never, clientContactState(null, today).status)
        assertEquals(ContactStatus.Overdue, clientContactState(record("2026-10-05"), today).status)
        assertEquals(ContactStatus.Today, clientContactState(record("2026-10-15"), today).status)
        assertEquals(ContactStatus.Upcoming, clientContactState(record(reminder = "2026-12-01"), today).status)
    }

    @Test fun crossSellPitchesRelatedProductsFirst() {
        val profile = crossSellProfile(listOf(policy("1", "FIRE"), policy("2", "Marine")))
        assertEquals(listOf("FIRE", "MARINE"), profile.owned)
        assertEquals(CROSS_SELL_PRODUCTS.size - 2, profile.opportunities.size)
        assertEquals("LIABILITY", profile.opportunities.first().product)
        assertEquals(listOf("FIRE", "MARINE"), profile.opportunities.first().suggestedBy)
        assertEquals(listOf("LIABILITY", "GCV", "GHI", "GPA", "WC"), profile.opportunities.filter { it.suggestedBy.isNotEmpty() }.map { it.product })
        assertEquals("Goes with their Fire, Marine", opportunityReason(profile.opportunities.first()))
        assertEquals(listOf("TRAVEL"), crossSellProfile(listOf(policy("1", "MISC"))).owned)
    }

    @Test fun lapsedPoliciesAreNotHeld() {
        val profile = crossSellProfile(listOf(policy("1", "HEALTH"), policy("2", "TW")), lapsedIds = setOf("2"))
        assertEquals(listOf("HEALTH"), profile.owned)
        assertEquals(listOf("TRAVEL", "LIFE", "PA", "TW"), profile.opportunities.take(4).map { it.product })
    }

    @Test fun pitchTaskDraft() {
        val (title, description) = crossSellTaskDraft("Hinpa Inc", "LIABILITY", listOf("FIRE", "MARINE"), "9825012345", null)
        assertEquals("Cross-sell Liability: Hinpa Inc", title)
        assertEquals("Pitch Liability to Hinpa Inc.\nThey have with us: Fire, Marine\nPhone: 9825012345", description)
    }
}
