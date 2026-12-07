package com.vedantinvest.app.domain

import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.data.positiveNumber
import kotlin.math.roundToLong

// Ported from the website's src/utils/commission.ts. Commission is a % of the net premium
// (premium before GST) or an amount in rupees, booked in the month the policy starts.
// Statements follow the Indian financial year (April to March). Amounts are admin-only.

private fun round2(value: Double) = (value * 100).roundToLong() / 100.0

fun commissionFor(netPremium: Any?, percent: Any?): Double? {
    val net = netPremium.positiveNumber() ?: return null
    val rate = percent.positiveNumber() ?: return null
    return (net * rate).roundToLong() / 100.0
}

fun fixedCommission(amount: Any?): Double? = amount.positiveNumber()?.let(::round2)

fun rateFor(netPremium: Any?, commission: Any?): Double? {
    val net = netPremium.positiveNumber() ?: return null
    val amount = commission.positiveNumber() ?: return null
    return (amount / net * 10000).roundToLong() / 100.0
}

enum class CommissionStatus { Calculated, MissingCommission, MissingNetPremium }

data class CommissionEntry(
    val policy: Policy,
    val monthKey: String?, // yyyy-MM of the start date
    val netPremium: Double?,
    val isAmount: Boolean, // Entered in rupees rather than as a %
    val percent: Double?,
    val commission: Double,
    val status: CommissionStatus,
)

fun commissionEntry(policy: Policy): CommissionEntry {
    val net = policy.netPremium.positiveNumber()
    val monthKey = parseDay(policy.startDate)?.let { "%04d-%02d".format(it.year, it.monthValue) }
    if (policy.commissionAmount.isNotBlank()) {
        val commission = fixedCommission(policy.commissionAmount)
        return CommissionEntry(
            policy, monthKey, net, true, rateFor(net, commission), commission ?: 0.0,
            if (commission == null) CommissionStatus.MissingCommission else CommissionStatus.Calculated,
        )
    }
    val percent = policy.commissionPercent.positiveNumber()
    return CommissionEntry(
        policy, monthKey, net, false, percent, commissionFor(net, percent) ?: 0.0,
        when {
            percent == null -> CommissionStatus.MissingCommission
            net == null -> CommissionStatus.MissingNetPremium
            else -> CommissionStatus.Calculated
        },
    )
}

/** Financial year a month belongs to, named by the year it starts in (2027-02 -> 2026) */
fun financialYearOf(monthKey: String): Int {
    val (year, month) = monthKey.split("-").map(String::toInt)
    return if (month >= 4) year else year - 1
}

fun financialYearLabel(startYear: Int) = "FY $startYear-${"%02d".format((startYear + 1) % 100)}"

/** The twelve yyyy-MM keys of a financial year, April first */
fun financialYearMonths(startYear: Int): List<String> = (0 until 12).map { i ->
    val month = ((i + 3) % 12) + 1
    "%04d-%02d".format(if (i < 9) startYear else startYear + 1, month)
}

data class CommissionTotals(
    val key: String,
    val policies: Int,
    val pending: Int,
    val premium: Double,
    val netPremium: Double,
    val commission: Double,
) {
    /** Average rate on policies that have a net premium */
    val averageRate: Double? get() = if (netPremium > 0) commission / netPremium * 100 else null
}

private fun totals(key: String, entries: List<CommissionEntry>): CommissionTotals {
    val done = entries.filter { it.status == CommissionStatus.Calculated }
    return CommissionTotals(
        key = key,
        policies = done.size,
        pending = entries.size - done.size,
        premium = done.sumOf { it.policy.premium() },
        netPremium = done.sumOf { it.netPremium ?: 0.0 },
        commission = done.sumOf { it.commission },
    )
}

/** Month-on-month totals for the given months, in that order */
fun summariseByMonth(entries: List<CommissionEntry>, monthKeys: List<String>): List<CommissionTotals> {
    val byMonth = entries.groupBy { it.monthKey }
    return monthKeys.map { totals(it, byMonth[it].orEmpty()) }
}

const val NO_LEAD_SOURCE = "Not recorded"

/**
 * Commission per lead source, most revenue first and Not recorded last (the website's
 * summariseBySource). A source's spelling follows the listed sources, so "google " and "Google"
 * count together.
 */
fun summariseBySource(entries: List<CommissionEntry>): List<CommissionTotals> {
    fun sourceOf(raw: String): String {
        val cleaned = raw.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return NO_LEAD_SOURCE
        return LEAD_SOURCES.firstOrNull { it.equals(cleaned, ignoreCase = true) } ?: cleaned
    }
    val groups = linkedMapOf<String, Pair<String, MutableList<CommissionEntry>>>()
    entries.forEach { e ->
        val source = sourceOf(e.policy.leadSource)
        groups.getOrPut(source.lowercase()) { source to mutableListOf() }.second += e
    }
    return groups.values.map { (source, list) -> totals(source, list) }
        .sortedWith(
            compareBy<CommissionTotals> { it.key == NO_LEAD_SOURCE }
                .thenByDescending { it.commission }
                .thenByDescending { it.policies }
                .thenBy { it.key },
        )
}

/** Totals per line of business (Motor, Health, ...), highest commission first */
fun summariseByLine(entries: List<CommissionEntry>): List<CommissionTotals> =
    entries.groupBy { lineLabel(it.policy.lineOfBusiness()) }
        .map { (line, list) -> totals(line, list) }
        .sortedWith(
            compareByDescending<CommissionTotals> { it.commission }
                .thenByDescending { it.netPremium }
                .thenByDescending { it.pending }
                .thenBy { it.key },
        )
