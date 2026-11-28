package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vedantinvest.app.data.AppUser
import com.vedantinvest.app.data.NewTask
import com.vedantinvest.app.data.TaskMember
import com.vedantinvest.app.data.TaskRepository
import com.vedantinvest.app.domain.TASK_PRIORITIES
import com.vedantinvest.app.domain.TASK_PRIORITY_LABELS
import com.vedantinvest.app.domain.endOfDay
import com.vedantinvest.app.domain.parseDay
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.SubScreen
import com.vedantinvest.app.ui.components.ChoiceField
import com.vedantinvest.app.ui.components.DateField
import com.vedantinvest.app.ui.components.Field
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.rememberRunner

/** A new task, optionally for a policy or a CRM lead (a follow-up) */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun TaskFormScreen(policyId: String?, leadId: String?, onDone: (String) -> Unit, onBack: () -> Unit, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val members by app.members.collectAsStateWithLifecycle()
    val policies by app.policies.collectAsStateWithLifecycle()
    val leads by app.leads.collectAsStateWithLifecycle()
    val policy = policyId?.let { id -> policies.items.firstOrNull { it.id == id } }
    val lead = leadId?.let { id -> leads.items.firstOrNull { it.id == id } }
    val runner = rememberRunner()

    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var assigneeId by rememberSaveable { mutableStateOf(user?.userId.orEmpty()) }
    var deadline by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableStateOf("medium") }
    var participants by remember { mutableStateOf(listOf<TaskMember>()) }
    var observers by remember { mutableStateOf(listOf<TaskMember>()) }
    var picking by remember { mutableStateOf<String?>(null) } // "participants" | "observers"
    var titleError by remember { mutableStateOf<String?>(null) }
    var prefilled by rememberSaveable { mutableStateOf(false) }

    // A follow-up task for a lead starts with its details and its follow-up date
    LaunchedEffect(lead?.id, policy?.id) {
        if (prefilled) return@LaunchedEffect
        if (lead != null) {
            title = "Follow up with ${lead.name}"
            description = listOfNotNull(
                "Lead${lead.interestedIn?.let { " interested in $it" }.orEmpty()}",
                lead.phone?.let { "Phone: $it" },
                lead.lastInteractionSummary?.let { "Last contact: $it" },
            ).joinToString("\n")
            deadline = lead.nextFollowUpDate.orEmpty()
            prefilled = true
        } else if (policy != null) {
            title = "${policy.policyholderName}: "
            prefilled = true
        }
    }

    SubScreen("New task", onBack, modifier) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (policy != null) Text("For ${policy.policyholderName}'s policy ${policy.policyNumber}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (lead != null) Text("Follow-up for lead ${lead.name}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            SectionCard {
                Field("Title *", title, { title = it; titleError = null }, error = titleError)
                Field("Description", description, { description = it }, singleLine = false, minLines = 3)
                ChoiceField("Assigned to", assigneeId, members.map { it.userId to it.displayName }, { assigneeId = it })
                DateField("Deadline", deadline, { deadline = it })
                Text("Priority", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TASK_PRIORITIES.forEach { p -> FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(TASK_PRIORITY_LABELS[p].orEmpty()) }) }
                }
            }
            SectionCard(title = "Who else sees it") {
                Text(
                    "Only you and the person it's assigned to see this task, plus anyone added here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MemberChips("Participants (work on it)", participants, onAdd = { picking = "participants" }) { m -> participants = participants - m }
                MemberChips("Observers (follow it)", observers, onAdd = { picking = "observers" }) { m -> observers = observers - m }
            }
            PrimaryButton("Create task", runner.busy) {
                val me = user ?: return@PrimaryButton
                val assignee = members.firstOrNull { it.userId == assigneeId } ?: me
                if (title.isBlank()) {
                    titleError = "Give the task a title"
                    return@PrimaryButton
                }
                val input = NewTask(
                    title = title,
                    description = description,
                    assignee = assignee,
                    participants = participants.filter { it.userId != assignee.userId },
                    observers = observers.filter { it.userId != assignee.userId && participants.none { p -> p.userId == it.userId } },
                    deadline = parseDay(deadline)?.endOfDay(),
                    priority = priority,
                    relatedPolicy = policy,
                    relatedLead = lead,
                )
                var newId = ""
                runner.run("Task created", onDone = { onDone(newId) }) { newId = TaskRepository.create(input, me) }
            }
        }
    }

    picking?.let { which ->
        MemberPickerDialog(
            title = if (which == "participants") "Add participants" else "Add observers",
            members = members.filter { it.userId != assigneeId },
            selected = if (which == "participants") participants else observers,
            onDismiss = { picking = null },
        ) { chosen ->
            if (which == "participants") participants = chosen else observers = chosen
            picking = null
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MemberChips(label: String, members: List<TaskMember>, onAdd: (() -> Unit)?, onRemove: ((TaskMember) -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            if (onAdd != null) TextButton(onClick = onAdd) { Text("Add") }
        }
        if (members.isEmpty()) Text("None", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            members.forEach { m ->
                InputChip(
                    selected = false,
                    onClick = { onRemove?.invoke(m) },
                    label = { Text(m.name) },
                    trailingIcon = if (onRemove != null) ({ Text("×") }) else null,
                )
            }
        }
    }
}

@Composable
fun MemberPickerDialog(title: String, members: List<AppUser>, selected: List<TaskMember>, onDismiss: () -> Unit, onDone: (List<TaskMember>) -> Unit) {
    var chosen by remember { mutableStateOf(selected.map { it.userId }.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                members.forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(checked = m.userId in chosen, onCheckedChange = { chosen = if (it) chosen + m.userId else chosen - m.userId })
                        Text(m.displayName)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDone(members.filter { it.userId in chosen }.map { TaskMember(it.userId, it.displayName) })
            }) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
