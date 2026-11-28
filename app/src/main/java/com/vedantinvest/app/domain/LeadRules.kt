package com.vedantinvest.app.domain

import com.vedantinvest.app.data.Lead
import com.vedantinvest.app.data.Policy
import java.time.LocalDate
import java.util.Date
import kotlin.math.roundToInt

// Ported from the website: src/utils/leadPipeline.ts, followUps.ts and quoteTiming.ts

val LEAD_STAGES = listOf("new", "contacted", "quote-sent", "negotiation", "won", "lost")
val OPEN_STAGES = listOf("new", "contacted", "quote-sent", "negotiation")
const val REOPEN_STAGE = "contacted"

val LEAD_STAGE_LABELS = mapOf(
    "new" to "New",
    "contacted" to "Contacted",
    "quote-sent" to "Quote sent",
    "negotiation" to "Negotiation",
    "won" to "Won",
    "lost" to "Lost",
)

fun stageLabel(stage: String) = LEAD_STAGE_LABELS[stage] ?: stage

fun isOpenStage(stage: String) = stage in OPEN_STAGES

/** Open leads move freely between open stages, and can be won or lost */
fun canMoveLead(from: String, to: String) = from != to && isOpenStage(from)

/** Won and lost are final; only Reopen (back to Contacted) moves them, unless a policy was added */
fun canReopenLead(lead: Lead) = lead.stage == "lost" || (lead.stage == "won" && lead.convertedPolicyId == null)

fun canConvertLead(lead: Lead) = lead.stage == "won" && lead.convertedPolicyId == null

sealed interface StageChange {
    data class Ok(val stage: String, val lostReason: String?) : StageChange
    data class Error(val message: String) : StageChange
}

fun stageChange(lead: Lead, to: String, lostReason: String? = null): StageChange {
    val reopening = !isOpenStage(lead.stage) && to == REOPEN_STAGE
    val allowed = if (reopening) canReopenLead(lead) else canMoveLead(lead.stage, to)
    if (!allowed) return StageChange.Error("A ${stageLabel(lead.stage).lowercase()} lead can't move to ${stageLabel(to)}")
    if (to == "lost") {
        val reason = lostReason?.trim().orEmpty()
        return if (reason.isEmpty()) StageChange.Error("Give a reason the lead was lost") else StageChange.Ok(to, reason)
    }
    return StageChange.Ok(to, null)
}

// Quotation time tracking: a lead's quote is given when it first reaches Quote sent or
// Negotiation, and it closes when won or lost (reopening clears the close date)

private val QUOTED_STAGES = listOf("quote-sent", "negotiation")
private val CLOSED_STAGES = listOf("won", "lost")

/** Dates to save when a lead moves: set (a date), clear (null in [clearClosed]) or leave */
data class StageStamps(val quotedAt: Date? = null, val closedAt: Date? = null, val clearClosed: Boolean = false)

fun leadStageStamps(stage: String, quotedAt: Date?, closedAt: Date?, to: String, now: Date): StageStamps = StageStamps(
    quotedAt = if (to in QUOTED_STAGES && quotedAt == null) now else null,
    closedAt = if (to in CLOSED_STAGES) now else null,
    clearClosed = to !in CLOSED_STAGES && stage in CLOSED_STAGES && closedAt != null,
)

data class QuoteTimes(val toQuoteDays: Long?, val quoteToCloseDays: Long?, val openDays: Long?)

private fun timesFor(created: Date, quoted: Date?, closed: Date?, today: LocalDate): QuoteTimes {
    fun days(a: Date, b: LocalDate) = maxOf(0, daysBetween(a.toLocalDate(), b))
    return QuoteTimes(
        toQuoteDays = quoted?.let { days(created, it.toLocalDate()) },
        quoteToCloseDays = if (quoted != null && closed != null) days(quoted, closed.toLocalDate()) else null,
        openDays = if (quoted != null && closed == null) days(quoted, today) else null,
    )
}

fun leadQuoteTimes(lead: Lead, today: LocalDate) =
    timesFor(lead.createdAt, lead.quotedAt, if (lead.stage in CLOSED_STAGES) lead.closedAt else null, today)

fun averageDays(values: List<Long?>): Double? = values.filterNotNull().takeIf { it.isNotEmpty() }?.average()

fun formatDays(days: Number?): String {
    if (days == null) return "—"
    val value = days.toDouble()
    if (value < 0.5) return "Same day"
    val rounded = (value * 10).roundToInt() / 10.0
    val text = if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
    return "$text ${if (rounded == 1.0) "day" else "days"}"
}

// Follow-ups

enum class FollowUpStatus { Overdue, Today, Upcoming, None }

fun followUpStatus(date: String?, today: LocalDate): FollowUpStatus {
    val due = parseDay(date) ?: return FollowUpStatus.None
    val days = daysBetween(today, due)
    return when {
        days < 0 -> FollowUpStatus.Overdue
        days == 0L -> FollowUpStatus.Today
        else -> FollowUpStatus.Upcoming
    }
}

data class FollowUp(val lead: Lead, val date: String, val status: FollowUpStatus, val daysOverdue: Long)

/** Open leads whose follow-up is overdue, today, or within [daysAhead] days; oldest first */
fun collectFollowUps(leads: List<Lead>, today: LocalDate, daysAhead: Int = 0): List<FollowUp> =
    leads.filter { isOpenStage(it.stage) }.mapNotNull { lead ->
        val date = lead.nextFollowUpDate ?: return@mapNotNull null
        val status = followUpStatus(date, today)
        if (status == FollowUpStatus.None) return@mapNotNull null
        val days = daysBetween(today, parseDay(date)!!)
        if (status == FollowUpStatus.Upcoming && days > daysAhead) return@mapNotNull null
        FollowUp(lead, date, status, maxOf(0, -days))
    }.sortedWith(compareBy<FollowUp> { it.date }.thenBy { it.lead.name })

// Messages and quick contact links

fun leadMessage(lead: Lead, senderName: String?): String =
    "Dear ${lead.name.trim().ifEmpty { "Sir/Madam" }},\nThank you for your interest" +
        (lead.interestedIn?.takeIf { it.isNotBlank() }?.let { " in ${it.lowercase()} insurance" } ?: " in insurance") + ". " +
        (if (!senderName.isNullOrBlank()) "This is $senderName from" else "We are") +
        " Vedant Invest & Insure. When would be a good time to talk about the best options for you?" +
        "\n\nThank you,\nVedant Invest & Insure"

fun renewalMessage(clientName: String, policy: Policy?): String {
    val greeting = "Dear ${clientName.trim().ifEmpty { "Sir/Madam" }},"
    if (policy == null) {
        return "$greeting\nThis is a reminder from Vedant Invest & Insure about your insurance renewal. Please let us know a convenient time to talk.\n\nThank you,\nVedant Invest & Insure"
    }
    val expiry = parseDay(policy.expiryDate)
    val kind = policy.productType.ifBlank { policy.policyType.ifBlank { "insurance" } }
    val details = listOfNotNull(
        policy.policyNumber.takeIf { it.isNotBlank() }?.let { "no. $it" },
        policy.insuranceCompany.takeIf { it.isNotBlank() }?.let { "with $it" },
    ).joinToString(" ")
    return "$greeting\nYour $kind policy${if (details.isNotEmpty()) " $details" else ""} " +
        (if (expiry != null) "expires on ${expiry.display()}" else "is due for renewal") +
        ". Please reply to this message and we will arrange the renewal for you.\n\nThank you,\nVedant Invest & Insure"
}

fun isValidPhone(phone: String?) = phone.orEmpty().count(Char::isDigit) >= 10
fun isValidEmail(email: String?) = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""").matches(email.orEmpty().trim())

/** WhatsApp number with country code; Indian numbers without one get +91 */
fun whatsappNumber(phone: String?): String? {
    var digits = phone.orEmpty().filter(Char::isDigit)
    if (digits.length == 11 && digits.startsWith("0")) digits = digits.drop(1)
    if (digits.length == 10) return "91$digits"
    return digits.takeIf { it.length in 11..15 }
}

fun whatsappLink(phone: String?, message: String?): String? {
    val number = whatsappNumber(phone) ?: return null
    return "https://wa.me/$number" + (message?.let { "?text=" + java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") } ?: "")
}

fun telNumber(phone: String?): String? {
    val value = phone.orEmpty().filter { it.isDigit() || it == '+' }
    return value.takeIf { it.count(Char::isDigit) >= 6 }
}
