package com.vedantinvest.app.domain

import com.vedantinvest.app.data.LapsedPolicy
import com.vedantinvest.app.data.Policy
import java.time.LocalDate

// Ported from the website: src/utils/policyUtils.ts, reminders.ts and renewals.ts

/** Product types offered on Add Policy, Edit Policy and the leads pipeline */
val PRODUCT_TYPES = listOf("TW", "FOUR WHEELER", "TRAVEL", "GCV", "PCV", "HEALTH", "FIRE", "LIABILITY", "MARINE", "GHI", "GPA", "WC", "LIFE", "EVENT", "SURETY BOND")

/** Product type choices for a picker: the code that's saved, shown by its full name */
val PRODUCT_TYPE_OPTIONS: List<Pair<String, String>> get() = PRODUCT_TYPES.map { it to displayProductType(it) }

/** How a client came to us; others typed in are kept too */
val LEAD_SOURCES = listOf("Vedant", "Bapu", "Google", "Website", "LinkedIn", "App", "Reference")

/** The fixed sources, then others already saved, A-Z, each once whatever its case */
fun leadSourceOptions(saved: List<String?>): List<String> {
    val seen = LEAD_SOURCES.map { it.lowercase() }.toMutableSet()
    val extra = saved.mapNotNull { it?.trim()?.replace(Regex("\\s+"), " ")?.takeIf(String::isNotEmpty) }
        .filter { seen.add(it.lowercase()) }
        .sortedBy { it.lowercase() }
    return LEAD_SOURCES + extra
}

// Spelling variants of the same product type stored in the data (the website's PRODUCT_TYPE_ALIASES).
// MISC was renamed TRAVEL; policies saved before keep MISC (or the MISD typo).
private val PRODUCT_TYPE_ALIASES = mapOf(
    "PERSONAL ACCIDENT" to "PA",
    "MISC" to "TRAVEL",
    "MISD" to "TRAVEL",
    "EVENT INSURANCE" to "EVENT",
    "SURETY BONDS" to "SURETY BOND",
    "SURETY" to "SURETY BOND",
)

fun canonicalProductType(productType: String?): String {
    val upper = productType.orEmpty().trim().replace(Regex("\\s+"), " ").uppercase()
    return PRODUCT_TYPE_ALIASES[upper] ?: upper
}

/** Full names for the product type codes saved on policies and leads */
private val PRODUCT_TYPE_NAMES = mapOf(
    "TW" to "Two Wheeler",
    "FOUR WHEELER" to "Four Wheeler",
    "TRAVEL" to "Travel",
    "GCV" to "Goods Carrying Vehicle",
    "PCV" to "Passenger Carrying Vehicle",
    "HEALTH" to "Health",
    "FIRE" to "Fire",
    "LIABILITY" to "Liability",
    "MARINE" to "Marine",
    "GHI" to "Group Health Insurance",
    "GPA" to "Group Personal Accident",
    "WC" to "Workmen's Compensation",
    "LIFE" to "Life",
    "PA" to "Personal Accident",
    "EVENT" to "Event Insurance",
    "SURETY BOND" to "Surety Bonds",
)

/** The product type to show: its full name (TW shows as Two Wheeler, MISC as Travel), else as saved */
fun displayProductType(productType: String?): String =
    PRODUCT_TYPE_NAMES[canonicalProductType(productType)] ?: productType.orEmpty().trim()

/** The premium paid: total premium when set, else the premium amount */
fun Policy.premium(): Double {
    val total = totalPremium.replace(",", "").trim().toDoubleOrNull()
    if (total != null && total > 0) return total
    return premiumAmount
}

/** Line of business (Motor, Health, ...) from the product type, registration number or remark */
fun Policy.lineOfBusiness(): String {
    val product = productType.uppercase()
    if (product.isNotBlank()) {
        when {
            Regex("\\b(TW|CAR|BIKE)\\b").containsMatchIn(product) ||
                listOf("TWO WHEELER", "FOUR WHEELER", "GCV", "PCV", "MOTOR", "VEHICLE").any(product::contains) -> return "Motor Insurance"
            listOf("HEALTH", "GHI", "GPA", "MEDICAL").any(product::contains) -> return "Health Insurance"
            listOf("FIRE", "PROPERTY").any(product::contains) -> return "Fire Insurance"
            listOf("MARINE", "CARGO").any(product::contains) -> return "Marine Insurance"
            listOf("LIABILITY", "WC", "WORKMEN", "COMPENSATION").any(product::contains) -> return "Liability Insurance"
            listOf("LIFE", "TERM", "ULIP").any(product::contains) -> return "Life Insurance"
        }
    }
    if (registrationNo.isNotBlank()) return "Motor Insurance"
    val remarkUpper = remark.uppercase()
    if (remarkUpper.isNotBlank()) {
        when {
            listOf("HEALTH", "MEDICAL", "FAMILY FLOATER", "CRITICAL ILLNESS").any(remarkUpper::contains) -> return "Health Insurance"
            listOf("LIFE", "TERM", "WHOLE LIFE").any(remarkUpper::contains) -> return "Life Insurance"
            listOf("FIRE", "PROPERTY", "INDUSTRIAL").any(remarkUpper::contains) -> return "Fire Insurance"
            listOf("MARINE", "CARGO", "IMPORT", "EXPORT").any(remarkUpper::contains) -> return "Marine Insurance"
            listOf("LIABILITY", "WORKMEN", "COMPENSATION").any(remarkUpper::contains) -> return "Liability Insurance"
        }
    }
    if (idv.isNotBlank() && registrationNo.isBlank()) return "Fire Insurance"
    return "Miscellaneous Insurance"
}

/** "Motor" from "Motor Insurance", as the Commission page labels lines */
fun lineLabel(line: String) = line.removeSuffix(" Insurance")

// Reminders: policies show from 30 days before expiry until 10 days after it

const val REMINDER_DAYS_PAST = 10
const val REMINDER_DAYS_AHEAD = 30

data class ExpiringPolicy(val policy: Policy, val daysRemaining: Long, val newerPolicyExpiry: String?)

/** Normalised keys used to spot a newer policy for the same customer or vehicle */
fun normalizeKey(value: String?): String =
    value.orEmpty().uppercase()
        .replace(Regex("""\b(MR|MRS|MS|MISS|M/S)\.?\s+"""), "")
        .replace(Regex("[^A-Z0-9]"), "")

fun isSameInsuredAsset(a: Policy, b: Policy): Boolean {
    val regA = normalizeKey(a.registrationNo)
    val regB = normalizeKey(b.registrationNo)
    if (regA.isNotEmpty() && regB.isNotEmpty()) return regA == regB
    return normalizeKey(a.policyholderName) == normalizeKey(b.policyholderName) &&
        normalizeKey(a.productType) == normalizeKey(b.productType)
}

/** Policies due for renewal as of [today], soonest first */
fun expiringPolicies(policies: List<Policy>, today: LocalDate): List<ExpiringPolicy> =
    policies.mapNotNull { policy ->
        if (policy.isOneTimePolicy) return@mapNotNull null
        // A term confirmed renewed is hidden; old isRenewed flags alone are ignored
        if (policy.renewedForExpiry.isNotBlank() && policy.renewedForExpiry == policy.expiryDate) return@mapNotNull null
        val expiry = parseDay(policy.expiryDate) ?: return@mapNotNull null
        val days = daysBetween(today, expiry)
        if (days > REMINDER_DAYS_AHEAD || days < -REMINDER_DAYS_PAST) return@mapNotNull null
        val newer = if (days < 0) {
            policies.firstOrNull { other ->
                other.id != policy.id && isSameInsuredAsset(policy, other) &&
                    (parseDay(other.expiryDate)?.isAfter(expiry) == true)
            }
        } else null
        ExpiringPolicy(policy, days, newer?.expiryDate)
    }.sortedBy { it.daysRemaining }

/** The next term starts the day after this one ends and runs for a year */
fun nextTermDates(expiryDate: String): Pair<String, String> {
    val expiry = parseDay(expiryDate) ?: return "" to ""
    return expiry.plusDays(1).iso() to expiry.plusYears(1).iso()
}

/**
 * Policies Renew Policy can link as this term's renewal: likely matches first (same vehicle
 * or client and product, expiring later), then the rest, newest first.
 */
fun renewalCandidates(previous: Policy, policies: List<Policy>): Pair<List<Policy>, List<Policy>> {
    val previousExpiry = parseDay(previous.expiryDate)
    val pickable = policies.filter {
        it.id != previous.id && (it.renewedFromPolicyId.isBlank() || it.renewedFromPolicyId == previous.id)
    }
    fun suggested(p: Policy) = isSameInsuredAsset(previous, p) &&
        (parseDay(p.expiryDate)?.let { e -> previousExpiry == null || e.isAfter(previousExpiry) } == true)
    return pickable.filter(::suggested).sortedBy { parseDay(it.expiryDate) ?: LocalDate.MAX } to
        pickable.filterNot(::suggested).sortedByDescending { it.createdAt }
}

// Renewal Tracker (admin): each client's record of renewing or lapsing

enum class TermOutcome(val label: String) { Renewed("Renewed"), Lapsed("Lapsed"), Unmarked("Not marked"), Due("Due"), Active("Active") }

data class RenewalTerm(val policy: Policy, val expiryDate: String, val outcome: TermOutcome, val lapsedReason: String? = null)

enum class ClientStanding(val label: String) {
    Consistent("Consistent"), Renewing("Renewing"), AtRisk("At risk"), NoHistory("No history yet")
}

data class ClientRenewalRecord(
    val key: String,
    val name: String,
    val terms: List<RenewalTerm>,
    val policyCount: Int,
    val renewed: Int,
    val lapsed: Int,
    val unmarked: Int,
    val due: Int,
    val renewalRate: Double?,
    val standing: ClientStanding,
)

private fun termsOf(policy: Policy, today: LocalDate, isLapsed: Boolean): List<RenewalTerm> {
    val terms = mutableListOf<RenewalTerm>()
    val holdsLaterTerm = policy.renewedForExpiry != policy.expiryDate
    if (policy.renewedForExpiry.isNotBlank() && (holdsLaterTerm || !isLapsed)) {
        terms += RenewalTerm(policy, policy.renewedForExpiry, TermOutcome.Renewed)
    }
    if (!holdsLaterTerm) return terms
    if (isLapsed) {
        terms += RenewalTerm(policy, policy.expiryDate, TermOutcome.Lapsed, (policy as? LapsedPolicy)?.lapsedReason)
        return terms
    }
    val expiry = parseDay(policy.expiryDate)
    if (expiry != null && !policy.isOneTimePolicy) {
        val days = daysBetween(today, expiry)
        val outcome = when {
            days < -REMINDER_DAYS_PAST -> TermOutcome.Unmarked
            days <= REMINDER_DAYS_AHEAD -> TermOutcome.Due
            else -> TermOutcome.Active
        }
        terms += RenewalTerm(policy, policy.expiryDate, outcome)
    }
    return terms
}

fun buildClientRenewals(policies: List<Policy>, lapsed: List<LapsedPolicy>, today: LocalDate): List<ClientRenewalRecord> {
    val activeIds = policies.map { it.id }.toSet()
    val allTerms = policies.filterNot { it.isOthersPolicy }.flatMap { termsOf(it, today, false) } +
        lapsed.filter { it.id !in activeIds && !it.isOthersPolicy }.flatMap { termsOf(it, today, true) }
    return allTerms.groupBy { normalizeKey(it.policy.policyholderName) }
        .filterKeys { it.isNotEmpty() }
        .map { (key, unsorted) ->
            val terms = unsorted.sortedByDescending { parseDay(it.expiryDate) ?: LocalDate.MIN }
            fun count(outcome: TermOutcome) = terms.count { it.outcome == outcome }
            val renewed = count(TermOutcome.Renewed)
            val lapsedCount = count(TermOutcome.Lapsed)
            ClientRenewalRecord(
                key = key,
                name = terms.first().policy.policyholderName.trim(),
                terms = terms,
                policyCount = terms.map { it.policy.id }.toSet().size,
                renewed = renewed,
                lapsed = lapsedCount,
                unmarked = count(TermOutcome.Unmarked),
                due = count(TermOutcome.Due),
                renewalRate = if (renewed + lapsedCount > 0) renewed.toDouble() / (renewed + lapsedCount) else null,
                standing = when {
                    renewed + lapsedCount == 0 -> ClientStanding.NoHistory
                    lapsedCount == 0 && renewed >= 2 -> ClientStanding.Consistent
                    lapsedCount >= renewed -> ClientStanding.AtRisk
                    else -> ClientStanding.Renewing
                },
            )
        }
}

/** Search text for a policy: name, number, company, product, vehicle, contact */
fun Policy.matches(query: String): Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return true
    return listOf(policyholderName, policyNumber, insuranceCompany, productType, displayProductType(productType), registrationNo, contactNo, emailId, referenceFromName, remark)
        .any { it.lowercase().contains(q) }
}
