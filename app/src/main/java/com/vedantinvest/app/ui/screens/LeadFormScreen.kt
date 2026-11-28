package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vedantinvest.app.data.LeadInput
import com.vedantinvest.app.data.LeadRepository
import com.vedantinvest.app.data.StaffRef
import com.vedantinvest.app.domain.LEAD_STAGES
import com.vedantinvest.app.domain.PRODUCT_TYPES
import com.vedantinvest.app.domain.isValidEmail
import com.vedantinvest.app.domain.isValidPhone
import com.vedantinvest.app.domain.iso
import com.vedantinvest.app.domain.leadSourceOptions
import com.vedantinvest.app.domain.parseDay
import com.vedantinvest.app.domain.stageLabel
import com.vedantinvest.app.domain.toDate
import com.vedantinvest.app.domain.toLocalDate
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.SubScreen
import com.vedantinvest.app.ui.components.ChoiceField
import com.vedantinvest.app.ui.components.DateField
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.Field
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.rememberRunner
import com.vedantinvest.app.ui.components.simpleOptions

/**
 * Add or edit a lead. A new lead can start at any stage; an existing lead changes stage from
 * its page. Editing also lets the quote and close dates be corrected.
 */
@Composable
fun LeadFormScreen(id: String?, onBack: () -> Unit, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val leads by app.leads.collectAsStateWithLifecycle()
    val members by app.members.collectAsStateWithLifecycle()
    val policies by app.policies.collectAsStateWithLifecycle()
    val lead = id?.let { leadId -> leads.items.firstOrNull { it.id == leadId } }
    val runner = rememberRunner()

    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var interestedIn by rememberSaveable { mutableStateOf("") }
    var premium by rememberSaveable { mutableStateOf("") }
    var stage by rememberSaveable { mutableStateOf("new") }
    var lostReason by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf("") }
    var assigneeId by rememberSaveable { mutableStateOf(user?.userId.orEmpty()) }
    var followUp by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var quotedOn by rememberSaveable { mutableStateOf("") }
    var closedOn by rememberSaveable { mutableStateOf("") }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var errors by remember { mutableStateOf(mapOf<String, String>()) }

    LaunchedEffect(lead?.id) {
        if (loaded || lead == null) return@LaunchedEffect
        name = lead.name
        phone = lead.phone.orEmpty()
        email = lead.email.orEmpty()
        interestedIn = lead.interestedIn.orEmpty()
        premium = lead.expectedPremium?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.orEmpty()
        stage = lead.stage
        source = lead.leadSource.orEmpty()
        assigneeId = lead.assignedTo?.userId.orEmpty()
        followUp = lead.nextFollowUpDate.orEmpty()
        notes = lead.notes.orEmpty()
        quotedOn = lead.quotedAt?.toLocalDate()?.iso().orEmpty()
        closedOn = lead.closedAt?.toLocalDate()?.iso().orEmpty()
        loaded = true
    }

    SubScreen(if (id == null) "Add lead" else "Edit lead", onBack, modifier) { padding ->
        if (id != null && lead == null) {
            EmptyState("Lead not found", "It may have been deleted.", modifier = Modifier.padding(padding))
            return@SubScreen
        }
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard {
                Field("Name *", name, { name = it; errors = errors - "name" }, error = errors["name"])
                Field("Phone", phone, { phone = it; errors = errors - "phone" }, keyboardType = KeyboardType.Phone, error = errors["phone"])
                Field("Email", email, { email = it; errors = errors - "email" }, keyboardType = KeyboardType.Email, error = errors["email"])
                ChoiceField("Interested in", interestedIn, simpleOptions(PRODUCT_TYPES), { interestedIn = it }, allowCustom = true)
                Field("Expected premium (₹)", premium, { premium = it.filter { c -> c.isDigit() || c == '.' } }, keyboardType = KeyboardType.Decimal)
                ChoiceField("Lead source", source, simpleOptions(leadSourceOptions(policies.items.map { it.leadSource } + leads.items.map { it.leadSource })), { source = it }, allowCustom = true)
                ChoiceField("Assigned to", assigneeId, listOf("" to "Nobody") + members.map { it.userId to it.displayName }, { assigneeId = it })
                if (id == null) {
                    ChoiceField("Stage", stage, LEAD_STAGES.map { it to stageLabel(it) }, { stage = it })
                    if (stage == "lost") Field("Why was it lost? *", lostReason, { lostReason = it; errors = errors - "lostReason" }, error = errors["lostReason"])
                }
                DateField("Next follow-up", followUp, { followUp = it })
                Field("Notes", notes, { notes = it }, singleLine = false, minLines = 3)
            }
            if (lead != null) {
                SectionCard(title = "Quotation timing") {
                    Text(
                        "Saved automatically when the lead reaches Quote sent and when it's won or lost. Correct them here if the stage was updated late.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    DateField("Quote given on", quotedOn, { quotedOn = it; errors = errors - "closedOn" })
                    if (lead.stage == "won" || lead.stage == "lost") {
                        DateField(if (lead.stage == "won") "Won on" else "Lost on", closedOn, { closedOn = it; errors = errors - "closedOn" }, error = errors["closedOn"])
                    }
                }
            }
            PrimaryButton(if (id == null) "Add lead" else "Save changes", runner.busy) {
                val me = user ?: return@PrimaryButton
                val e = mutableMapOf<String, String>()
                if (name.isBlank()) e["name"] = "Enter the lead's name"
                if (phone.isNotBlank() && !isValidPhone(phone)) e["phone"] = "Enter a phone number with at least 10 digits"
                if (email.isNotBlank() && !isValidEmail(email)) e["email"] = "Enter a valid email address"
                if (id == null && stage == "lost" && lostReason.isBlank()) e["lostReason"] = "Give a reason the lead was lost"
                val quoted = parseDay(quotedOn)
                val closed = parseDay(closedOn)
                if (quoted != null && closed != null && closed.isBefore(quoted)) e["closedOn"] = "Closed can't be before the quote"
                errors = e
                if (e.isNotEmpty()) return@PrimaryButton
                val assignee = members.firstOrNull { it.userId == assigneeId }
                val input = LeadInput(
                    name = name,
                    phone = phone,
                    email = email,
                    interestedIn = interestedIn,
                    expectedPremium = premium.toDoubleOrNull()?.takeIf { it > 0 },
                    stage = lead?.stage ?: stage,
                    lostReason = if (lead == null && stage == "lost") lostReason else lead?.lostReason,
                    leadSource = source,
                    assignedTo = assignee?.let { StaffRef(it.userId, it.displayName) },
                    nextFollowUpDate = followUp,
                    notes = notes,
                )
                if (lead == null) {
                    runner.run("Lead added", onDone = onBack) { LeadRepository.create(input, me) }
                } else {
                    // Dates are only written when the day changed
                    val oldQuoted = lead.quotedAt?.toLocalDate()
                    val oldClosed = lead.closedAt?.toLocalDate()
                    val closedEditable = lead.stage == "won" || lead.stage == "lost"
                    runner.run("Lead saved", onDone = onBack) {
                        LeadRepository.update(
                            lead, input, me,
                            quotedAt = quoted?.takeIf { it != oldQuoted }?.toDate(),
                            closedAt = closed?.takeIf { closedEditable && it != oldClosed }?.toDate(),
                            clearQuoted = quoted == null && oldQuoted != null,
                            clearClosed = closedEditable && closed == null && oldClosed != null,
                        )
                    }
                }
            }
        }
    }
}

