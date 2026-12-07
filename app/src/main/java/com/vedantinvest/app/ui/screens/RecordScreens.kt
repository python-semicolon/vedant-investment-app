package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.data.ActivityLog
import com.vedantinvest.app.data.ActivityLogs
import com.vedantinvest.app.data.DeletedPolicy
import com.vedantinvest.app.data.DeletionRequest
import com.vedantinvest.app.data.LapsedPolicy
import com.vedantinvest.app.data.PolicyRepository
import com.vedantinvest.app.domain.ClientStanding
import com.vedantinvest.app.domain.TermOutcome
import com.vedantinvest.app.domain.buildClientRenewals
import com.vedantinvest.app.domain.displayDay
import com.vedantinvest.app.domain.displayDayTime
import com.vedantinvest.app.domain.displayStoredDate
import com.vedantinvest.app.domain.matches
import com.vedantinvest.app.domain.premium
import com.vedantinvest.app.domain.rupees
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.ConfirmDialog
import com.vedantinvest.app.ui.components.DetailRow
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.ErrorText
import com.vedantinvest.app.ui.components.Field
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SearchField
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.StatCard
import com.vedantinvest.app.ui.components.Tone
import com.vedantinvest.app.ui.components.rememberRunner
import kotlin.math.roundToInt

/** Admin: each client's record of renewing or lapsing, from Renew and Mark as Lapsed */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun RenewalTrackerScreen(nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val policies by app.policies.collectAsStateWithLifecycle()
    val lapsed by app.lapsed.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var standing by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf<String?>(null) }
    val records = remember(policies.items, lapsed.items) { buildClientRenewals(policies.items, lapsed.items, today()) }
    val renewed = records.sumOf { it.renewed }
    val lapsedCount = records.sumOf { it.lapsed }
    val shown = records
        .filter { (standing == null || it.standing.name == standing) && (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true)) }
        .sortedWith(compareByDescending<com.vedantinvest.app.domain.ClientRenewalRecord> { it.due }.thenBy { it.name.lowercase() })

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (policies.loading) {
            item { Loading() }
            return@LazyColumn
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    "Renewal rate",
                    if (renewed + lapsedCount > 0) "${(renewed * 100.0 / (renewed + lapsedCount)).roundToInt()}%" else "—",
                    Modifier.weight(1f), "$renewed renewed · $lapsedCount lapsed", Tone.Success, Icons.Outlined.Repeat,
                )
                StatCard("Not marked", "${records.sumOf { it.unmarked }}", Modifier.weight(1f), "Expired with no renewal or lapse recorded", Tone.Warning)
            }
        }
        item { SearchField(query, { query = it }, "Search clients") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = standing == null, onClick = { standing = null }, label = { Text("All ${records.size}") })
                ClientStanding.entries.forEach { s ->
                    FilterChip(selected = standing == s.name, onClick = { standing = s.name }, label = { Text("${s.label} ${records.count { it.standing == s }}") })
                }
            }
        }
        if (shown.isEmpty()) item { EmptyState("No clients match", icon = Icons.Outlined.Repeat) }
        items(shown, key = { it.key }) { record ->
            SectionCard(onClick = { expanded = if (expanded == record.key) null else record.key }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(record.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Badge(
                        record.standing.label,
                        when (record.standing) {
                            ClientStanding.Consistent -> Tone.Success
                            ClientStanding.Renewing -> Tone.Info
                            ClientStanding.AtRisk -> Tone.Danger
                            ClientStanding.NoHistory -> Tone.Neutral
                        },
                    )
                }
                Text(
                    "${record.renewed} renewed · ${record.lapsed} lapsed · ${record.due} due" +
                        (record.renewalRate?.let { " · ${(it * 100).roundToInt()}% renewal rate" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (expanded == record.key) {
                    record.terms.forEach { term ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { if (term.outcome != TermOutcome.Lapsed) nav.navigate(Routes.policy(term.policy.id)) }, modifier = Modifier.weight(1f)) {
                                Text(
                                    "${com.vedantinvest.app.domain.displayProductType(term.policy.productType).ifBlank { "Policy" }} · to ${displayStoredDate(term.expiryDate)}",
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Badge(
                                term.outcome.label,
                                when (term.outcome) {
                                    TermOutcome.Renewed -> Tone.Success
                                    TermOutcome.Lapsed -> Tone.Danger
                                    TermOutcome.Unmarked -> Tone.Warning
                                    TermOutcome.Due -> Tone.Info
                                    TermOutcome.Active -> Tone.Neutral
                                },
                            )
                        }
                        term.lapsedReason?.takeIf { it.isNotBlank() }?.let { Text("Reason: $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}

/** Policies marked lapsed on Reminders; restore brings one back with every field it had */
@Composable
fun LapsedScreen(modifier: Modifier) {
    val app = LocalAppState.current
    val state by app.lapsed.collectAsStateWithLifecycle()
    val runner = rememberRunner()
    var query by rememberSaveable { mutableStateOf("") }
    var restoring by remember { mutableStateOf<LapsedPolicy?>(null) }
    val shown = state.items.filter { it.matches(query) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SearchField(query, { query = it }, "Search lapsed policies") }
        item { ErrorText(state.error) }
        when {
            state.loading -> item { Loading() }
            shown.isEmpty() -> item { EmptyState("No lapsed policies", "Policies marked lapsed on Reminders show here.", Icons.Outlined.EventBusy) }
            else -> items(shown, key = { it.id }) { policy ->
                SectionCard {
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text(policy.policyholderName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                listOf(com.vedantinvest.app.domain.displayProductType(policy.productType), policy.insuranceCompany, policy.policyNumber).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(rupees(policy.premium()))
                    }
                    DetailRow("Expired", displayStoredDate(policy.expiryDate))
                    DetailRow("Lapsed on", policy.lapsedAt.displayDay())
                    DetailRow("Reason", policy.lapsedReason.ifBlank { "Not given" })
                    OutlinedButton(onClick = { restoring = policy }) { Text("Restore to policies") }
                }
            }
        }
    }
    restoring?.let { policy ->
        ConfirmDialog(
            "Restore ${policy.policyholderName}?", "The policy goes back to active policies with all its details.", "Restore",
            onDismiss = { restoring = null },
            onConfirm = {
                restoring = null
                runner.run("Policy restored") { PolicyRepository.restoreLapsed(policy) }
            },
        )
    }
}

/** The latest 100 changes to policies and leads, newest first */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ActivityLogScreen(modifier: Modifier) {
    var logs by remember { mutableStateOf<List<ActivityLog>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var action by rememberSaveable { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reload) {
        runCatching { ActivityLogs.latest(100) }
            .onSuccess { logs = it; error = null }
            .onFailure { error = "Couldn't load the activity log." }
    }
    val q = query.trim().lowercase()
    val shown = logs.orEmpty().filter {
        (action.isEmpty() || it.action == action) &&
            (q.isEmpty() || it.entityName.lowercase().contains(q) || it.description.lowercase().contains(q))
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SearchField(query, { query = it }, "Search name or description") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("" to "All", "CREATE" to "Created", "UPDATE" to "Updated", "DELETE" to "Deleted", "RESTORE" to "Restored", "PERMANENT_DELETE" to "Deleted for good")
                    .forEach { (key, label) -> FilterChip(selected = action == key, onClick = { action = key }, label = { Text(label) }) }
                TextButton(onClick = { reload++ }) { Text("Refresh") }
            }
        }
        item { ErrorText(error) }
        when {
            logs == null && error == null -> item { Loading() }
            shown.isEmpty() -> item { EmptyState("No activity found", icon = Icons.Outlined.History) }
            else -> items(shown, key = { it.id }) { log ->
                SectionCard(onClick = { open = if (open == log.id) null else log.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Badge(
                            log.action.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                            when (log.action) {
                                "CREATE" -> Tone.Success
                                "UPDATE" -> Tone.Info
                                "RESTORE" -> Tone.Accent
                                else -> Tone.Danger
                            },
                        )
                        Text("  ${log.timestamp.displayDayTime()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(log.entityName, style = MaterialTheme.typography.titleMedium)
                    Text(log.description)
                    Text("${if (log.entityType == "LEAD") "Lead" else "Policy"} · ${log.userDisplayName ?: "System"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (open == log.id) {
                        log.newData?.let { data ->
                            Text("Changes", style = MaterialTheme.typography.labelLarge)
                            data.entries.take(30).forEach { (k, v) ->
                                val before = log.oldData?.get(k)
                                Text("$k: ${if (before != null && before != v) "$before → " else ""}$v", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Deleted policies (restore, or admins delete for good) and deletion requests */
@Composable
fun RestoreScreen(modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val runner = rememberRunner()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var deleted by remember { mutableStateOf<List<DeletedPolicy>?>(null) }
    var requests by remember { mutableStateOf<List<DeletionRequest>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var restoring by remember { mutableStateOf<DeletedPolicy?>(null) }
    var purging by remember { mutableStateOf<DeletedPolicy?>(null) }
    var reviewing by remember { mutableStateOf<Pair<DeletionRequest, Boolean>?>(null) }
    val me = user ?: return

    LaunchedEffect(reload) {
        runCatching { PolicyRepository.deletedPolicies() }.onSuccess { deleted = it }.onFailure { error = "Couldn't load deleted policies." }
        runCatching { PolicyRepository.deletionRequests(me) }.onSuccess { requests = it }.onFailure { requests = emptyList() }
    }

    Column(modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Deleted policies") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Deletion requests") })
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ErrorText(error) }
            if (tab == 0) {
                item { SearchField(query, { query = it }, "Search deleted policies") }
                val shown = deleted.orEmpty().filter { it.matches(query) }
                when {
                    deleted == null -> item { Loading() }
                    shown.isEmpty() -> item { EmptyState("Nothing to restore", "Deleted policies stay here until restored.", Icons.Outlined.RestoreFromTrash) }
                    else -> items(shown, key = { it.id }) { policy ->
                        SectionCard {
                            Text(policy.policyholderName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                listOf(policy.policyNumber, policy.insuranceCompany).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            DetailRow("Deleted", "${policy.deletedAt.displayDay()}${policy.deletedByName.takeIf { it.isNotBlank() }?.let { " by $it" }.orEmpty()}")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { restoring = policy }) { Text("Restore") }
                                if (me.isAdmin) TextButton(onClick = { purging = policy }) { Text("Delete for good") }
                            }
                        }
                    }
                }
            } else {
                val list = requests
                when {
                    list == null -> item { Loading() }
                    list.isEmpty() -> item { EmptyState("No deletion requests") }
                    else -> items(list, key = { it.id }) { request ->
                        SectionCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(request.policyholderName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Badge(
                                    request.status.replaceFirstChar { it.uppercase() },
                                    when (request.status) { "approved" -> Tone.Success; "rejected" -> Tone.Danger; else -> Tone.Warning },
                                )
                            }
                            DetailRow("Policy no.", request.policyNumber)
                            DetailRow("Requested by", "${request.requestedByName} · ${request.requestDate.displayDay()}")
                            DetailRow("Reason", request.requestReason)
                            DetailRow("Reviewed by", request.reviewedByName?.let { n -> "$n${request.reviewDate?.let { " · ${it.displayDay()}" }.orEmpty()}" })
                            DetailRow("Comments", request.reviewComments)
                            if (me.isAdmin && request.status == "pending") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { reviewing = request to true }) { Text("Approve") }
                                    TextButton(onClick = { reviewing = request to false }) { Text("Reject") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    restoring?.let { policy ->
        ConfirmDialog("Restore ${policy.policyholderName}?", "The policy goes back to active policies.", "Restore", onDismiss = { restoring = null }, onConfirm = {
            restoring = null
            runner.run("Policy restored", onDone = { reload++ }) { PolicyRepository.restoreDeleted(policy, me) }
        })
    }
    purging?.let { policy ->
        ConfirmDialog(
            "Delete for good?", "${policy.policyholderName}'s policy can't be brought back after this.", "Delete for good",
            destructive = true,
            onDismiss = { purging = null },
            onConfirm = {
                purging = null
                runner.run("Policy permanently deleted", onDone = { reload++ }) { PolicyRepository.deletePermanently(policy.id, policy.policyholderName, me) }
            },
        )
    }
    reviewing?.let { (request, approve) ->
        var comments by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reviewing = null },
            title = { Text(if (approve) "Approve deletion" else "Reject deletion") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (approve) Text("${request.policyholderName}'s policy is deleted for good.")
                    Field("Comments", comments, { comments = it }, singleLine = false)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    reviewing = null
                    runner.run(if (approve) "Deletion request approved and policy permanently deleted" else "Deletion request rejected", onDone = { reload++ }) {
                        PolicyRepository.reviewRequest(request, approve, comments, me)
                    }
                }) { Text(if (approve) "Approve" else "Reject") }
            },
            dismissButton = { TextButton(onClick = { reviewing = null }) { Text("Cancel") } },
        )
    }
}
