package com.vedantinvest.app.domain

import com.vedantinvest.app.data.ClientContact
import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.data.Task
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale

// Ported from the website: src/utils/clientContact.ts (Stay in Touch) and crossSell.ts

// --- Stay in Touch: every client should be contacted at least 3 times each quarter
// (Jan–Mar, Apr–Jun, Jul–Sep, Oct–Dec)

const val CONTACTS_PER_QUARTER = 3
const val CONTACT_INTERVAL_DAYS = 30L // Next contact this long after the last one...
private const val MIN_GAP_DAYS = 7L // ...or sooner, so the quarter's remaining contacts still fit a week apart

// Words that don't tell clients apart: titles, and the legal form of a firm
private val IGNORED_WORDS = setOf(
    "MR", "MRS", "MS", "MISS", "SMT", "SHRI", "SHREE", "KUM", "DR",
    "THE", "AND", "PVT", "PRIVATE", "LTD", "LIMITED", "LLP", "CO", "COMPANY",
)

/** Words of a policyholder name: "M/S Hinpa Incorporation." -> HINPA, INCORPORATION */
fun nameTokens(name: String?): List<String> =
    name.orEmpty().uppercase()
        .replace(Regex("""\bM\s*/\s*S\b"""), " ")
        .replace(Regex("[^A-Z0-9]+"), " ")
        .split(' ')
        .filter { it.isNotEmpty() && it !in IGNORED_WORDS }

/** A client is everyone whose policies share a name; the key is their Firestore document id */
fun clientKeyOf(policyholderName: String?): String? = nameTokens(policyholderName).joinToString("-").ifEmpty { null }

data class ClientSummary(
    val key: String,
    val name: String, // As written on their latest policy
    val phone: String?,
    val email: String?,
    val policies: List<Policy>, // Latest first
)

private val newestFirst = compareByDescending<Policy> { it.startDate }.thenByDescending { it.createdAt }

/** Clients from their policies, by name. Contact details come from the latest policy that has them. */
fun groupClients(policies: List<Policy>): List<ClientSummary> =
    policies.mapNotNull { p -> clientKeyOf(p.policyholderName)?.let { it to p } }
        .groupBy({ it.first }, { it.second })
        .map { (key, list) ->
            val sorted = list.sortedWith(newestFirst)
            ClientSummary(
                key = key,
                name = sorted.first().policyholderName.trim(),
                phone = sorted.firstOrNull { isValidPhone(it.contactNo) }?.contactNo,
                email = sorted.firstOrNull { isValidEmail(it.emailId) }?.emailId?.trim(),
                policies = sorted,
            )
        }
        .sortedBy { it.key }

data class Quarter(val start: LocalDate, val end: LocalDate, val label: String, val daysLeft: Long)

fun quarterOf(today: LocalDate): Quarter {
    val start = today.with(IsoFields.DAY_OF_QUARTER, 1)
    val end = start.plusMonths(3).minusDays(1)
    val month = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
    return Quarter(start, end, "${start.format(month)}–${end.format(month)} ${end.year}", daysBetween(today, end))
}

/** Contacts on different days within today's quarter */
fun contactsThisQuarter(dates: List<String>, today: LocalDate): Int {
    val q = quarterOf(today)
    return dates.filter { it >= q.start.iso() && it <= q.end.iso() }.toSet().size
}

fun lastContactDate(dates: List<String>): String? = dates.maxOrNull()

/**
 * When the client should next be contacted: the reminder set by hand, if any; otherwise 30
 * days after the last contact, brought forward when the quarter is running out, or the start
 * of next quarter once this quarter's contacts are done. Never contacted: none.
 */
fun nextContactDate(record: ClientContact?, today: LocalDate): String? {
    record?.nextFollowUpDate?.let { return it }
    val last = parseDay(lastContactDate(record?.contactDates.orEmpty())) ?: return null
    val done = contactsThisQuarter(record?.contactDates.orEmpty(), today)
    val quarter = quarterOf(today)
    if (done >= CONTACTS_PER_QUARTER) return quarter.end.plusDays(1).iso()
    val remaining = CONTACTS_PER_QUARTER - done
    val latestToFit = quarter.end.minusDays(MIN_GAP_DAYS * (remaining - 1))
    val due = minOf(last.plusDays(CONTACT_INTERVAL_DAYS), latestToFit)
    return maxOf(due, last.plusDays(1)).iso()
}

enum class ContactStatus { Overdue, Today, Upcoming, Never }

data class ClientContactState(
    val lastContact: String?,
    val thisQuarter: Int,
    val nextDue: String?,
    val reminderSetByHand: Boolean,
    val status: ContactStatus,
    val daysOverdue: Long,
)

fun clientContactState(record: ClientContact?, today: LocalDate): ClientContactState {
    val nextDue = nextContactDate(record, today)
    val status = when (followUpStatus(nextDue, today)) {
        FollowUpStatus.Overdue -> ContactStatus.Overdue
        FollowUpStatus.Today -> ContactStatus.Today
        FollowUpStatus.Upcoming -> ContactStatus.Upcoming
        FollowUpStatus.None -> ContactStatus.Never
    }
    return ClientContactState(
        lastContact = lastContactDate(record?.contactDates.orEmpty()),
        thisQuarter = contactsThisQuarter(record?.contactDates.orEmpty(), today),
        nextDue = nextDue,
        reminderSetByHand = record?.nextFollowUpDate != null,
        status = status,
        daysOverdue = if (status == ContactStatus.Overdue) daysBetween(parseDay(nextDue)!!, today) else 0,
    )
}

data class ClientWithState(val client: ClientSummary, val state: ClientContactState, val summary: String?)

fun clientsWithState(clients: List<ClientSummary>, records: Map<String, ClientContact>, today: LocalDate) =
    clients.map { c -> records[c.key].let { r -> ClientWithState(c, clientContactState(r, today), r?.lastInteractionSummary) } }

fun isContactDue(state: ClientContactState) = state.status == ContactStatus.Overdue || state.status == ContactStatus.Today

/** Clients to contact now (overdue or due today), most overdue first */
fun dueClients(rows: List<ClientWithState>) =
    rows.filter { isContactDue(it.state) }.sortedWith(compareBy<ClientWithState> { it.state.nextDue.orEmpty() }.thenBy { it.client.key })

/** The WhatsApp/email message for a check-in */
fun checkInMessage(name: String, senderName: String?): String =
    "Dear ${name.trim().ifEmpty { "Sir/Madam" }},\n${if (!senderName.isNullOrBlank()) "This is $senderName from" else "Greetings from"} Vedant Invest & Insure. " +
        "Just checking in to see how you are, and whether you need any help with your policies or any new cover." +
        "\n\nThank you,\nVedant Invest & Insure"

// --- Cross-sell: which products a client holds with us, and which to pitch next

val CROSS_SELL_PRODUCTS: List<String> = (PRODUCT_TYPES + "PA").distinct()

// What a client holding the key product usually also needs
private val RELATED = mapOf(
    "TW" to listOf("FOUR WHEELER", "HEALTH", "PA", "LIFE"),
    "FOUR WHEELER" to listOf("HEALTH", "TW", "PA", "LIFE", "TRAVEL"),
    "HEALTH" to listOf("LIFE", "PA", "TRAVEL"),
    "LIFE" to listOf("HEALTH", "PA"),
    "TRAVEL" to listOf("HEALTH", "PA"),
    "PA" to listOf("HEALTH", "LIFE"),
    "GCV" to listOf("PCV", "WC", "GPA", "MARINE", "LIABILITY"),
    "PCV" to listOf("GCV", "WC", "GPA", "LIABILITY"),
    "FIRE" to listOf("MARINE", "LIABILITY", "WC", "GHI", "GPA"),
    "MARINE" to listOf("FIRE", "LIABILITY", "GCV"),
    "LIABILITY" to listOf("FIRE", "WC", "GHI"),
    "GHI" to listOf("GPA", "WC", "FIRE"),
    "GPA" to listOf("GHI", "WC"),
    "WC" to listOf("GPA", "GHI", "LIABILITY"),
    "EVENT" to listOf("LIABILITY", "GPA"),
    "SURETY BOND" to listOf("FIRE", "LIABILITY"),
)

data class CrossSellOpportunity(val product: String, val suggestedBy: List<String>, val lapsed: Boolean)
data class CrossSellProfile(val owned: List<String>, val opportunities: List<CrossSellOpportunity>)

private fun productOrder(product: String) = CROSS_SELL_PRODUCTS.indexOf(product).let { if (it == -1) CROSS_SELL_PRODUCTS.size else it }

/** A client's products and what to pitch them. Lapsed policies don't count as held. */
fun crossSellProfile(policies: List<Policy>, lapsedIds: Set<String> = emptySet()): CrossSellProfile {
    val held = mutableSetOf<String>()
    val lapsed = mutableSetOf<String>()
    policies.forEach { policy ->
        val product = canonicalProductType(policy.productType)
        if (product.isEmpty()) return@forEach
        if (policy.id in lapsedIds) lapsed += product else held += product
    }
    val owned = held.sortedBy(::productOrder)
    val opportunities = CROSS_SELL_PRODUCTS.filter { it !in held }
        .map { p -> CrossSellOpportunity(p, owned.filter { RELATED[it]?.contains(p) == true }, p in lapsed) }
        .sortedWith(
            compareByDescending<CrossSellOpportunity> { it.suggestedBy.size }
                .thenByDescending { it.lapsed }
                .thenBy { productOrder(it.product) },
        )
    return CrossSellProfile(owned, opportunities)
}

/** Why to pitch it, in words */
fun opportunityReason(o: CrossSellOpportunity): String = listOfNotNull(
    o.suggestedBy.takeIf { it.isNotEmpty() }?.let { "Goes with their ${it.joinToString(", ", transform = ::displayProductType)}" },
    "Had it before; it lapsed".takeIf { o.lapsed },
).joinToString(" · ")

/** Open cross-sell tasks for a folder, by product: a pitch already in hand */
fun openCrossSellTasks(tasks: List<Task>, folderId: String): Map<String, Task> {
    val map = mutableMapOf<String, Task>()
    tasks.forEach { t ->
        val product = t.crossSellProduct
        if (t.relatedClientFolderId != folderId || product == null || t.status == "completed" || t.archived) return@forEach
        map.putIfAbsent(product, t)
    }
    return map
}

/** Contact details from the client's latest policy that has them */
fun folderContact(members: List<Policy>): Pair<String?, String?> {
    val latest = members.sortedByDescending { it.startDate }
    return latest.firstOrNull { isValidPhone(it.contactNo) }?.contactNo to latest.firstOrNull { isValidEmail(it.emailId) }?.emailId?.trim()
}

/** The task that pitches a product to a client: title and description */
fun crossSellTaskDraft(clientName: String, product: String, owned: List<String>, phone: String?, email: String?): Pair<String, String> =
    "Cross-sell ${displayProductType(product)}: $clientName" to listOfNotNull(
        "Pitch ${displayProductType(product)} to $clientName.",
        owned.takeIf { it.isNotEmpty() }?.let { "They have with us: ${it.joinToString(", ", transform = ::displayProductType)}" },
        phone?.let { "Phone: $it" },
        email?.let { "Email: $it" },
    ).joinToString("\n")
