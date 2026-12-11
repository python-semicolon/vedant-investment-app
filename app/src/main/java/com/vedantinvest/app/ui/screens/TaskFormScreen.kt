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
import com.vedantinvest.app.domain.RecurrenceEnd
import com.vedantinvest.app.domain.RecurrenceFrequency
import com.vedantinvest.app.domain.RecurrenceRule
import com.vedantinvest.app.domain.WEEKDAYS
import com.vedantinvest.app.domain.describeRecurrence
import com.vedantinvest.app.domain.endOfDay
import com.vedantinvest.app.domain.parseDay
import com.vedantinvest.app.domain.recurrenceDates
import com.vedantinvest.app.domain.recurrenceError
import com.vedantinvest.app.domain.shortLabel
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.components.ErrorText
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
fun TaskFormScreen(
    policyId: String?,
    leadId: String?,
    onDone: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
    folderId: String? = null,
    crossSellProduct: String? = null,
) {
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

    // Repeat (as on the website): one task per date, linked together
    var repeats by rememberSaveable { mutableStateOf(false) }
    var frequency by rememberSaveable { mutableStateOf(RecurrenceFrequency.Weekly) }
    var weekdays by rememberSaveable { mutableStateOf(setOf<Int>()) } // DayOfWeek values
    var repeatStart by rememberSaveable { mutableStateOf("") }
    var endByCount by rememberSaveable { mutableStateOf(true) }
    var periods by rememberSaveable { mutableStateOf("4") }
    var repeatUntil by rememberSaveable { mutableStateOf("") }
    val rule = RecurrenceRule(
        frequency = frequency,
        weekdays = weekdays.map { java.time.DayOfWeek.of(it) }.toSet(),
        start = parseDay(repeatStart.ifBlank { deadline }) ?: today(),
        end = if (endByCount) RecurrenceEnd.Count(periods.toIntOrNull() ?: 0) else RecurrenceEnd.Until(parseDay(repeatUntil)),
    )
    val repeatError = if (repeats) recurrenceError(rule) else null
    val repeatCount = if (repeats && repeatError == null) recurrenceDates(rule).size else 0

    // A follow-up task for a lead starts with its details and its follow-up date
    // A cross-sell pitch: a product for a client folder (Client Folders)
    val folders by app.folders.collectAsStateWithLifecycle()
    val lapsed by app.lapsed.collectAsStateWithLifecycle()
    val pitchFolder = folderId?.let { id -> folders.items.firstOrNull { it.id == id } }

    LaunchedEffect(lead?.id, policy?.id, pitchFolder?.id) {
        if (prefilled) return@LaunchedEffect
        if (pitchFolder != null && crossSellProduct != null) {
            val members = policies.items.filter { it.id in pitchFolder.policyIds } + lapsed.items.filter { it.id in pitchFolder.policyIds }
            val owned = com.vedantinvest.app.domain.crossSellProfile(members, lapsed.items.map { it.id }.toSet()).owned
            val (phone, email) = com.vedantinvest.app.domain.folderContact(members)
            val (draftTitle, draftDescription) = com.vedantinvest.app.domain.crossSellTaskDraft(pitchFolder.name, crossSellProduct, owned, phone, email)
            title = draftTitle
            description = draftDescription
            prefilled = true
        } else if (lead != null) {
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
            if (pitchFolder != null && crossSellProduct != null) {
                Text(
                    "Pitch ${com.vedantinvest.app.domain.displayProductType(crossSellProduct)} to ${pitchFolder.name}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SectionCard {
                Field("Title *", title, { title = it; titleError = null }, error = titleError)
                Field("Description", description, { description = it }, singleLine = false, minLines = 3)
                ChoiceField("Assigned to", assigneeId, members.map { it.userId to it.displayName }, { assigneeId = it })
                if (!repeats) DateField("Deadline", deadline, { deadline = it })
                Text("Priority", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TASK_PRIORITIES.forEach { p -> FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(TASK_PRIORITY_LABELS[p].orEmpty()) }) }
                }
            }
            SectionCard(title = "Repeat") {
                ToggleRow("Repeat this task", repeats) { repeats = it }
                if (repeats) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RecurrenceFrequency.entries.forEach { f ->
                            FilterChip(selected = frequency == f, onClick = { frequency = f }, label = { Text(f.label) })
                        }
                    }
                    if (frequency == RecurrenceFrequency.Weekly) {
                        Text("On these days", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            WEEKDAYS.forEach { day ->
                                val on = day.value in weekdays
                                FilterChip(selected = on, onClick = { weekdays = if (on) weekdays - day.value else weekdays + day.value }, label = { Text(day.shortLabel()) })
                            }
                        }
                    }
                    DateField(if (frequency == RecurrenceFrequency.Monthly) "First date (repeats on this day each month)" else "Starting from", repeatStart.ifBlank { deadline }, { repeatStart = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = endByCount, onClick = { endByCount = true }, label = { Text("For a number of ${frequency.many}") })
                        FilterChip(selected = !endByCount, onClick = { endByCount = false }, label = { Text("Until a date") })
                    }
                    if (endByCount) {
                        Field("How many ${frequency.many}", periods, { periods = it.filter(Char::isDigit).take(3) }, keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                    } else {
                        DateField("Until", repeatUntil, { repeatUntil = it })
                    }
                    if (repeatError != null) {
                        ErrorText(repeatError)
                    } else {
                        Text(
                            "${describeRecurrence(rule)}. Creates $repeatCount ${if (repeatCount == 1) "task" else "tasks"}, each due on its own date. Each shows in Tasks 3 days before its date.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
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
            PrimaryButton(if (repeatCount > 1) "Create $repeatCount tasks" else "Create task", runner.busy) {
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
                    relatedClientFolderId = pitchFolder?.id,
                    relatedClientFolderName = pitchFolder?.name,
                    crossSellProduct = crossSellProduct.takeIf { pitchFolder != null },
                )
                if (repeats) {
                    if (repeatError != null) {
                        runner.say(repeatError)
                        return@PrimaryButton
                    }
                    val dates = recurrenceDates(rule)
                    runner.run("${dates.size} repeating tasks created", onDone = onBack) {
                        TaskRepository.createRecurring(input, dates, describeRecurrence(rule), me)
                    }
                    return@PrimaryButton
                }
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
