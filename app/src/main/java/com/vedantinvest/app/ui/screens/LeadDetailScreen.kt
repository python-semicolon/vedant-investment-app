package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.data.AppUser
import com.vedantinvest.app.data.INTERACTION_TYPE_LABELS
import com.vedantinvest.app.data.Lead
import com.vedantinvest.app.data.LeadRepository
import com.vedantinvest.app.domain.OPEN_STAGES
import com.vedantinvest.app.domain.REOPEN_STAGE
import com.vedantinvest.app.domain.StageChange
import com.vedantinvest.app.domain.canConvertLead
import com.vedantinvest.app.domain.canReopenLead
import com.vedantinvest.app.domain.displayDay
import com.vedantinvest.app.domain.displayStoredDate
import com.vedantinvest.app.domain.formatDays
import com.vedantinvest.app.domain.iso
import com.vedantinvest.app.domain.leadMessage
import com.vedantinvest.app.domain.leadQuoteTimes
import com.vedantinvest.app.domain.rupees
import com.vedantinvest.app.domain.stageChange
import com.vedantinvest.app.domain.stageLabel
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.SubScreen
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.ConfirmDialog
import com.vedantinvest.app.ui.components.ContactButtons
import com.vedantinvest.app.ui.components.DateField
import com.vedantinvest.app.ui.components.DetailRow
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.Field
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.Runner
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.TextPromptDialog
import com.vedantinvest.app.ui.components.rememberRunner

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun LeadDetailScreen(id: String, nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val leads by app.leads.collectAsStateWithLifecycle()
    val tasks by app.tasks.collectAsStateWithLifecycle()
    val lead = leads.items.firstOrNull { it.id == id }
    val interactions by remember(id) { LeadRepository.listenInteractions(id) }.collectAsState(initial = emptyList())
    val runner = rememberRunner()
    var menu by remember { mutableStateOf(false) }
    var losing by remember { mutableStateOf(false) }
    var logging by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    SubScreen(
        title = lead?.name ?: "Lead",
        onBack = { nav.popBackStack() },
        modifier = modifier,
        actions = {
            if (lead != null) {
                IconButton(onClick = { nav.navigate(Routes.editLead(lead.id)) }) { Icon(Icons.Outlined.Edit, "Edit lead") }
                if (user?.isAdmin == true) {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More actions") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Delete lead") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) }, onClick = {
                            menu = false
                            confirmDelete = true
                        })
                    }
                }
            }
        },
    ) { padding ->
        if (lead == null) {
            if (leads.loading) Loading(Modifier.padding(padding)) else EmptyState("Lead not found", "It may have been deleted.", modifier = Modifier.padding(padding))
            return@SubScreen
        }
        val me = user ?: return@SubScreen
        val times = leadQuoteTimes(lead, today())
        val leadTasks = tasks.items.filter { it.relatedLeadId == lead.id && !it.archived }

        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard {
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text(lead.name, style = MaterialTheme.typography.titleLarge)
                            Text(
                                listOfNotNull(lead.interestedIn?.let { com.vedantinvest.app.domain.displayProductType(it) }, lead.expectedPremium?.let(::rupees)).joinToString(" · ").ifBlank { "No details yet" },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Badge(stageLabel(lead.stage), stageTone(lead.stage))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FollowUpBadge(lead)
                        LeadQuoteBadge(lead)
                        if (lead.convertedPolicyId != null) Badge("Policy added", com.vedantinvest.app.ui.components.Tone.Success)
                    }
                    ContactButtons(lead.phone, lead.email, leadMessage(lead, me.displayName), "Your insurance enquiry")
                }
            }
            item { StageActions(lead, me, runner, nav, onLose = { losing = true }) }
            item {
                SectionCard(title = "Details") {
                    DetailRow("Phone", lead.phone ?: "Not set")
                    DetailRow("Email", lead.email ?: "Not set")
                    DetailRow("Source", lead.leadSource)
                    DetailRow("Assigned to", lead.assignedTo?.name ?: "Nobody")
                    DetailRow("Next follow-up", lead.nextFollowUpDate?.let(::displayStoredDate) ?: "Not set")
                    DetailRow("Lost because", lead.lostReason.takeIf { lead.stage == "lost" })
                    DetailRow("Added", lead.createdAt.displayDay())
                    DetailRow("Quote given", lead.quotedAt?.let { "${it.displayDay()} · ${formatDays(times.toQuoteDays)} after added" } ?: "Not yet")
                    if (lead.quotedAt != null) {
                        when {
                            times.quoteToCloseDays != null -> DetailRow(
                                if (lead.stage == "won") "Won" else "Lost",
                                "${lead.closedAt?.displayDay().orEmpty()} · ${formatDays(times.quoteToCloseDays)} after the quote",
                            )
                            times.openDays != null -> DetailRow("Quote open for", formatDays(times.openDays))
                        }
                    }
                    lead.notes?.let { Text(it) }
                }
            }
            item {
                SectionCard(title = "Follow-up tasks", action = {
                    TextButton(onClick = { nav.navigate(Routes.newTask(leadId = lead.id)) }) { Text("New task") }
                }) {
                    if (leadTasks.isEmpty()) Text("No tasks for this lead", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    leadTasks.forEach { task ->
                        TextButton(onClick = { nav.navigate(Routes.task(task.id)) }) {
                            Text("${if (task.status == "completed") "✓ " else ""}${task.title} · ${task.assigneeName}", modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
            item {
                SectionCard(title = "Calls, messages and notes", action = { TextButton(onClick = { logging = true }) { Text("Log contact") } }) {
                    if (interactions.isEmpty()) Text("Nothing logged yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(interactions, key = { it.id }) { item ->
                SectionCard {
                    Row {
                        Text(INTERACTION_TYPE_LABELS[item.type] ?: item.type, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text(displayStoredDate(item.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(item.summary)
                    item.outcome?.let { Text("Outcome: $it", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text("by ${item.by.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (losing) {
            TextPromptDialog(
                title = "Mark ${lead.name} lost",
                label = "Why was it lost?",
                confirmLabel = "Mark lost",
                onDismiss = { losing = false },
                onConfirm = { reason ->
                    losing = false
                    move(runner, lead, "lost", me, reason)
                },
            )
        }
        if (logging) {
            LogContactDialog(lead, onDismiss = { logging = false }) { type, summary, outcome, date, followUp ->
                logging = false
                runner.run("Contact logged") { LeadRepository.addInteraction(lead, type, summary, outcome, date, me, followUp) }
            }
        }
        if (confirmDelete) {
            ConfirmDialog(
                "Delete ${lead.name}?", "The lead and its logged calls and notes are deleted for good.", "Delete",
                destructive = true,
                onDismiss = { confirmDelete = false },
                onConfirm = {
                    confirmDelete = false
                    runner.run("Lead deleted", onDone = { nav.popBackStack() }) { LeadRepository.delete(lead, me) }
                },
            )
        }
    }
}

private fun move(runner: Runner, lead: Lead, to: String, me: AppUser, reason: String? = null) {
    when (val change = stageChange(lead, to, reason)) {
        is StageChange.Error -> runner.say(change.message)
        is StageChange.Ok -> runner.run("Moved to ${stageLabel(to)}") { LeadRepository.move(lead, change, me) }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StageActions(lead: Lead, me: AppUser, runner: Runner, nav: NavHostController, onLose: () -> Unit) {
    SectionCard(title = "Stage") {
        if (lead.stage in OPEN_STAGES) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OPEN_STAGES.filter { it != lead.stage }.forEach { stage ->
                    AssistChip(onClick = { move(runner, lead, stage, me) }, label = { Text(stageLabel(stage)) }, enabled = !runner.busy)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { move(runner, lead, "won", me) }, enabled = !runner.busy, modifier = Modifier.weight(1f)) { Text("Won") }
                OutlinedButton(onClick = onLose, enabled = !runner.busy, modifier = Modifier.weight(1f)) { Text("Lost") }
            }
        } else {
            if (canConvertLead(lead)) {
                Button(onClick = { nav.navigate(Routes.policyFromLead(lead.id)) }, modifier = Modifier.fillMaxWidth()) { Text("Add their policy") }
            }
            lead.convertedPolicyId?.let { policyId ->
                OutlinedButton(onClick = { nav.navigate(Routes.policy(policyId)) }, modifier = Modifier.fillMaxWidth()) { Text("Open their policy") }
            }
            if (canReopenLead(lead)) {
                OutlinedButton(onClick = { move(runner, lead, REOPEN_STAGE, me) }, enabled = !runner.busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Reopen (back to ${stageLabel(REOPEN_STAGE)})")
                }
            }
        }
    }
}

/** A call, WhatsApp, email, meeting or note, and optionally the next follow-up date */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LogContactDialog(lead: Lead, onDismiss: () -> Unit, onSave: (String, String, String?, String, String?) -> Unit) {
    var type by rememberSaveable { mutableStateOf("call") }
    var summary by rememberSaveable { mutableStateOf("") }
    var outcome by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(today().iso()) }
    var followUp by rememberSaveable { mutableStateOf(lead.nextFollowUpDate.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log contact with ${lead.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    INTERACTION_TYPE_LABELS.forEach { (key, label) -> FilterChip(selected = type == key, onClick = { type = key }, label = { Text(label) }) }
                }
                Field("What was discussed *", summary, { summary = it }, singleLine = false, minLines = 2)
                Field("Outcome", outcome, { outcome = it })
                DateField("Date", date, { date = it }, clearable = false)
                DateField("Next follow-up", followUp, { followUp = it })
            }
        },
        confirmButton = {
            TextButton(enabled = summary.isNotBlank() && date.isNotBlank(), onClick = {
                onSave(type, summary, outcome, date, if (followUp != lead.nextFollowUpDate.orEmpty()) followUp else null)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
