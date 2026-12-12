package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.data.FolderRepository
import com.vedantinvest.app.data.Policy
import com.vedantinvest.app.data.PolicyRepository
import com.vedantinvest.app.domain.ExpiringPolicy
import com.vedantinvest.app.domain.collectFollowUps
import com.vedantinvest.app.domain.displayStoredDate
import com.vedantinvest.app.domain.expiringPolicies
import com.vedantinvest.app.domain.isTaskOverdue
import com.vedantinvest.app.domain.premium
import com.vedantinvest.app.domain.renewalCandidates
import com.vedantinvest.app.domain.renewalMessage
import com.vedantinvest.app.domain.rupees
import com.vedantinvest.app.domain.taskOrder
import com.vedantinvest.app.domain.toLocalDate
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.ContactButtons
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.ErrorText
import com.vedantinvest.app.ui.components.Field
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.TextPromptDialog
import com.vedantinvest.app.ui.components.Tone
import com.vedantinvest.app.ui.components.WhatsAppButton
import com.vedantinvest.app.ui.components.SearchField
import com.vedantinvest.app.ui.components.DateField
import com.vedantinvest.app.domain.parseDay
import com.vedantinvest.app.domain.display
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import com.vedantinvest.app.domain.whatsappNumber
import com.vedantinvest.app.ui.components.rememberRunner
import androidx.compose.material.icons.automirrored.outlined.Sort
import com.vedantinvest.app.domain.taskComparator
import com.vedantinvest.app.domain.TaskSort
import com.vedantinvest.app.domain.reminderComparator
import com.vedantinvest.app.domain.ReminderSort

/**
 * What needs doing: policies due for renewal (30 days before expiry to 10 days after),
 * lead follow-ups, and tasks that are due.
 */
@Composable
fun RemindersScreen(nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val policies by app.policies.collectAsStateWithLifecycle()
    val leads by app.leads.collectAsStateWithLifecycle()
    val tasks by app.tasks.collectAsStateWithLifecycle()
    val user by app.user.collectAsStateWithLifecycle()
    val today = today()
    var tab by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var fromDate by rememberSaveable { mutableStateOf("") }
    var toDate by rememberSaveable { mutableStateOf("") }
    var showDates by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(ReminderSort.DeadlineSoonest) }
    val q = query.trim().lowercase()
    fun matches(vararg fields: String?) = q.isEmpty() || fields.any { it?.lowercase()?.contains(q) == true }

    val allExpiring = remember(policies.items) { expiringPolicies(policies.items, today) }
    // The website's Reminders search: client, policy, insurer, product, contact, reference, remark;
    // and an expiry date range
    val from = parseDay(fromDate)
    val to = parseDay(toDate)
    val expiring = allExpiring.filter { item ->
        val p = item.policy
        val expiry = parseDay(p.expiryDate)
        matches(p.policyholderName, p.policyNumber, p.insuranceCompany, p.productType, com.vedantinvest.app.domain.displayProductType(p.productType), p.registrationNo, p.contactNo, p.emailId, p.referenceFromName, p.businessType, p.remark) &&
            (from == null || (expiry != null && !expiry.isBefore(from))) &&
            (to == null || (expiry != null && !expiry.isAfter(to)))
    }.sortedWith(reminderComparator(sort, { parseDay(it.policy.expiryDate) }, { it.policy.policyholderName }, { it.policy.createdAt.time }))
    val followUps = remember(leads.items) { collectFollowUps(leads.items, today, daysAhead = 7) }
        .filter { f -> matches(f.lead.name, f.lead.phone, f.lead.email, f.lead.interestedIn, f.lead.notes, f.lead.assignedTo?.name) }
        .sortedWith(reminderComparator(sort, { parseDay(it.date) }, { it.lead.name }, { it.lead.createdAt.time }))
    val dueTasks = tasks.items.filter { task ->
        task.status != "completed" && !task.archived && task.deadline != null &&
            (isTaskOverdue(task) || task.deadline.toLocalDate() <= today.plusDays(7)) &&
            (task.assigneeId == user?.userId || task.participants.any { it.userId == user?.userId } || task.createdById == user?.userId) &&
            matches(task.title, task.description, task.assigneeName, task.relatedPolicyholderName, task.relatedLeadName)
    }.sortedWith(
        // The same orders as the Tasks screen; same-day deadlines keep their time and priority order
        when (sort) {
            ReminderSort.DeadlineSoonest -> taskComparator(TaskSort.DeadlineSoonest)
            ReminderSort.DeadlineLatest -> taskComparator(TaskSort.DeadlineLatest)
            ReminderSort.NameAZ -> compareBy<com.vedantinvest.app.data.Task> { it.title.trim().lowercase() }.then(taskComparator(TaskSort.DeadlineSoonest))
            ReminderSort.Newest -> taskComparator(TaskSort.Newest)
        },
    )

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchField(
                query, { query = it },
                when (tab) {
                    0 -> "Search name, policy no., phone, vehicle"
                    1 -> "Search leads"
                    else -> "Search tasks"
                },
            )
            if (tab == 0) {
                val datesSet = from != null || to != null
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = datesSet,
                        onClick = { showDates = !showDates },
                        leadingIcon = { Icon(Icons.Outlined.CalendarMonth, null) },
                        label = {
                            Text(
                                if (!datesSet) "Expiry dates"
                                else "Expiry ${from?.display() ?: "…"} – ${to?.display() ?: "…"}",
                            )
                        },
                    )
                    if (datesSet || q.isNotEmpty()) {
                        TextButton(onClick = { fromDate = ""; toDate = ""; query = ""; showDates = false }) { Text("Clear") }
                    }
                }
                if (showDates) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DateField("From", fromDate, { fromDate = it }, modifier = Modifier.weight(1f))
                        DateField("To", toDate, { toDate = it }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        // Existing clients due their regular check-in call (Stay in Touch)
        val (clientRows, _) = rememberClientRows()
        val dueClients = com.vedantinvest.app.domain.dueClients(clientRows).filter { row ->
            q.isEmpty() || row.client.name.lowercase().contains(q.lowercase())
        }.sortedWith(
            reminderComparator(sort, { parseDay(it.state.nextDue) }, { it.client.name }, { it.client.policies.maxOfOrNull { p -> p.createdAt.time } ?: 0L }),
        )
        // Sort sits apart from the search: it reorders the list, it hides nothing
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val count = when (tab) { 0 -> expiring.size; 1 -> followUps.size; 2 -> dueTasks.size; else -> dueClients.size }
            Text(
                "$count ${when (tab) { 0 -> "renewals"; 1 -> "follow-ups"; 2 -> "tasks"; else -> "clients" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            ReminderSortButton(sort) { sort = it }
        }
        androidx.compose.material3.ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Renewals ${expiring.size}") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Follow-ups ${followUps.size}") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Tasks ${dueTasks.size}") })
            Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Clients to call ${dueClients.size}") })
        }
        when (tab) {
            0 -> RenewalList(expiring, policies.items, policies.loading, policies.error, nav, filtered = q.isNotEmpty() || from != null || to != null)
            1 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (followUps.isEmpty()) item {
                    if (q.isNotEmpty()) EmptyState("No matches", "No follow-ups match \"$query\".", Icons.Outlined.CalendarMonth)
                    else EmptyState("No follow-ups due", "Leads with a follow-up overdue, today or in the next week show here.", Icons.Outlined.CalendarMonth)
                }
                items(followUps, key = { it.lead.id }) { f -> LeadCard(f.lead, user?.displayName) { nav.navigate(Routes.lead(f.lead.id)) } }
            }
            3 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (dueClients.isEmpty()) item {
                    EmptyState("No clients due a call", "Clients show here when their regular check-in (3 a quarter) is due.", Icons.Outlined.CalendarMonth)
                }
                items(dueClients, key = { it.client.key }) { row ->
                    com.vedantinvest.app.ui.components.SectionCard(onClick = { nav.navigate(Routes.client(row.client.key)) }) {
                        Text(row.client.name, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            NextContactBadge(row.state.status, row.state.nextDue)
                            QuarterBadge(row.state.thisQuarter)
                        }
                        com.vedantinvest.app.ui.components.ContactButtons(
                            row.client.phone, row.client.email,
                            com.vedantinvest.app.domain.checkInMessage(row.client.name, user?.displayName), "Checking in",
                        )
                    }
                }
            }
            else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (dueTasks.isEmpty()) item { EmptyState("No tasks due", "Your tasks that are overdue or due in the next week show here.", Icons.Outlined.TaskAlt) }
                items(dueTasks, key = { it.id }) { task -> TaskCard(task, user, onOpen = { nav.navigate(Routes.task(task.id)) }, onToggle = { nav.navigate(Routes.task(task.id)) }) }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RenewalList(expiring: List<ExpiringPolicy>, all: List<Policy>, loading: Boolean, error: String?, nav: NavHostController, filtered: Boolean) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val runner = rememberRunner()
    var lapsing by remember { mutableStateOf<Policy?>(null) }
    var renewing by remember { mutableStateOf<Policy?>(null) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ErrorText(error) }
        when {
            loading -> item { Loading() }
            expiring.isEmpty() && filtered -> item { EmptyState("No matches", "No renewals match your search or dates. Tap Clear to see them all.", Icons.Outlined.NotificationsNone) }
            expiring.isEmpty() -> item { EmptyState("No renewals due", "Policies show here from 30 days before expiry until 10 days after.", Icons.Outlined.NotificationsNone) }
            else -> items(expiring, key = { it.policy.id }) { item ->
                val policy = item.policy
                SectionCard(onClick = { nav.navigate(Routes.policy(policy.id)) }) {
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text(policy.policyholderName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                listOf(com.vedantinvest.app.domain.displayProductType(policy.productType), policy.insuranceCompany, policy.registrationNo).filter { it.isNotBlank() }.joinToString(" · "),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Text(rupees(policy.premium()), fontWeight = FontWeight.SemiBold)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val days = item.daysRemaining
                        Badge(
                            when {
                                days < 0 -> "Expired ${-days} ${if (days == -1L) "day" else "days"} ago"
                                days == 0L -> "Expires today"
                                else -> "Expires in $days ${if (days == 1L) "day" else "days"}"
                            },
                            if (days < 0) Tone.Danger else if (days <= 7) Tone.Warning else Tone.Info,
                        )
                        Badge(displayStoredDate(policy.expiryDate), Tone.Neutral)
                        if (policy.isOthersPolicy) Badge("Others policy", Tone.Neutral)
                        item.newerPolicyExpiry?.let { Badge("Newer policy on file (to ${displayStoredDate(it)})", Tone.Success) }
                    }
                    val message = renewalMessage(policy.policyholderName, policy)
                    WhatsAppButton(
                        if (whatsappNumber(policy.contactNo) != null) "Send reminder on WhatsApp" else "WhatsApp reminder (pick contact)",
                        policy.contactNo,
                        message,
                    )
                    ContactButtons(policy.contactNo, policy.emailId, message, "Your insurance renewal", showWhatsApp = false)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { renewing = policy }, modifier = Modifier.weight(1f)) { Text("Renew") }
                        OutlinedButton(onClick = { lapsing = policy }, modifier = Modifier.weight(1f)) { Text("Mark lapsed") }
                    }
                    if (policy.isOthersPolicy) {
                        TextButton(onClick = {
                            runner.run("${policy.policyholderName} is now included in dashboard statistics") {
                                PolicyRepository.update(policy, mapOf("isOthersPolicy" to false), user)
                            }
                        }) { Text("Include in business stats") }
                    }
                }
            }
        }
    }

    lapsing?.let { policy ->
        TextPromptDialog(
            title = "Mark as lapsed",
            label = "Reason (optional)",
            message = "${policy.policyholderName}'s policy moves to Lapsed, where it can be restored.",
            confirmLabel = "Mark lapsed",
            required = false,
            onDismiss = { lapsing = null },
            onConfirm = { reason ->
                lapsing = null
                runner.run("Policy for ${policy.policyholderName} marked as lapsed") { PolicyRepository.markLapsed(policy, reason, user) }
            },
        )
    }
    renewing?.let { previous ->
        RenewDialog(previous, all, onDismiss = { renewing = null }, onAddNew = {
            renewing = null
            nav.navigate(Routes.renewPolicy(previous.id))
        }) { renewal ->
            renewing = null
            runner.run("${previous.policyholderName} marked renewed with ${renewal.policyNumber.ifBlank { "the selected policy" }}") {
                if (renewal.businessType != "Renewal" || renewal.renewedFromPolicyId != previous.id) {
                    PolicyRepository.update(renewal, mapOf("businessType" to "Renewal", "renewedFromPolicyId" to previous.id), user)
                }
                // Recording the expiry hides only this term; the next one still gets a reminder
                PolicyRepository.update(previous, mapOf("isRenewed" to true, "renewedForExpiry" to previous.expiryDate), user)
                runCatching { FolderRepository.fileRenewal(previous.id, renewal.id) }
            }
        }
    }
}

/** Renew Policy: add the new year's policy, or pick it from the policies already added */
@Composable
private fun RenewDialog(previous: Policy, all: List<Policy>, onDismiss: () -> Unit, onAddNew: () -> Unit, onLink: (Policy) -> Unit) {
    val (suggested, others) = remember(previous.id, all) { renewalCandidates(previous, all) }
    var filter by rememberSaveable { mutableStateOf("") }
    var showOthers by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Renew ${previous.policyholderName}") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAddNew, modifier = Modifier.fillMaxWidth()) { Text("Add the new policy") }
                Text("Or mark renewed with a policy already added:", style = MaterialTheme.typography.bodyMedium)
                if (suggested.isEmpty()) Text("No likely matches found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                suggested.forEach { p -> CandidateRow(p) { onLink(p) } }
                HorizontalDivider()
                if (!showOthers) {
                    TextButton(onClick = { showOthers = true }) { Text("Choose from all policies") }
                } else {
                    Field("Search", filter, { filter = it })
                    others.filter { filter.isBlank() || it.policyholderName.contains(filter, true) || it.policyNumber.contains(filter, true) }
                        .take(30).forEach { p -> CandidateRow(p) { onLink(p) } }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CandidateRow(policy: Policy, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Text(policy.policyholderName, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "${policy.policyNumber} · to ${displayStoredDate(policy.expiryDate)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** "Sort: Deadline" button, as on the Tasks screen */
@Composable
private fun ReminderSortButton(sort: ReminderSort, onChange: (ReminderSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        TextButton(onClick = { open = true }) {
            Icon(androidx.compose.material.icons.Icons.AutoMirrored.Outlined.Sort, null)
            Text("  Sort: " + sort.label.substringBefore(':'), maxLines = 1)
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                "Sort reminders by",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            ReminderSort.entries.forEach { option ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(option.label) },
                    leadingIcon = { androidx.compose.material3.RadioButton(selected = option == sort, onClick = null) },
                    onClick = { onChange(option); open = false },
                )
            }
        }
    }
}
