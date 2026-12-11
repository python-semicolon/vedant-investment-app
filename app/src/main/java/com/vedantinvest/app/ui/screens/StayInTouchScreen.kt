package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.data.ClientContactRepository
import com.vedantinvest.app.data.INTERACTION_TYPE_LABELS
import com.vedantinvest.app.domain.CONTACTS_PER_QUARTER
import com.vedantinvest.app.domain.ClientWithState
import com.vedantinvest.app.domain.ContactStatus
import com.vedantinvest.app.domain.checkInMessage
import com.vedantinvest.app.domain.clientContactState
import com.vedantinvest.app.domain.clientsWithState
import com.vedantinvest.app.domain.daysBetween
import com.vedantinvest.app.domain.displayProductType
import com.vedantinvest.app.domain.displayStoredDate
import com.vedantinvest.app.domain.groupClients
import com.vedantinvest.app.domain.isContactDue
import com.vedantinvest.app.domain.iso
import com.vedantinvest.app.domain.parseDay
import com.vedantinvest.app.domain.quarterOf
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.SubScreen
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.ContactButtons
import com.vedantinvest.app.ui.components.DateField
import com.vedantinvest.app.ui.components.DetailRow
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.ErrorText
import com.vedantinvest.app.ui.components.Field
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SearchField
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.Tone
import com.vedantinvest.app.ui.components.rememberRunner

private enum class TouchView(val label: String) {
    Due("Due now"), Week("Next 7 days"), Never("Never contacted"), Behind("Under $CONTACTS_PER_QUARTER this quarter"), Done("$CONTACTS_PER_QUARTER done"), All("All clients"),
}

private fun matches(view: TouchView, row: ClientWithState, today: java.time.LocalDate) = when (view) {
    TouchView.Due -> isContactDue(row.state)
    TouchView.Week -> row.state.status == ContactStatus.Upcoming && (parseDay(row.state.nextDue)?.let { daysBetween(today, it) <= 7 } ?: false)
    TouchView.Never -> row.state.status == ContactStatus.Never
    TouchView.Behind -> row.state.thisQuarter < CONTACTS_PER_QUARTER
    TouchView.Done -> row.state.thisQuarter >= CONTACTS_PER_QUARTER
    TouchView.All -> true
}

/** Every client and their contacts with us, worked out from their policies and logged calls */
@Composable
fun rememberClientRows(): Pair<List<ClientWithState>, Boolean> {
    val app = LocalAppState.current
    val policies by app.policies.collectAsStateWithLifecycle()
    val contacts by app.clientContacts.collectAsStateWithLifecycle()
    val today = today()
    val rows = remember(policies.items, contacts.items, today) {
        clientsWithState(groupClients(policies.items), contacts.items.associateBy { it.id }, today)
    }
    return rows to (policies.loading || contacts.loading)
}

/**
 * Stay in Touch: every existing client should hear from us at least 3 times a quarter. Log each
 * call with the date it happened; the next reminder follows from it.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun StayInTouchScreen(nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val contacts by app.clientContacts.collectAsStateWithLifecycle()
    val (rows, loading) = rememberClientRows()
    var view by rememberSaveable { mutableStateOf(TouchView.Due) }
    var query by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable { mutableStateOf(50) }
    val today = today()
    val quarter = quarterOf(today)

    val q = query.trim().lowercase()
    val digits = q.filter(Char::isDigit)
    val filtered = rows.filter { matches(view, it, today) }
        .filter { row ->
            q.isEmpty() || row.client.name.lowercase().contains(q) ||
                (digits.length >= 3 && row.client.phone.orEmpty().filter(Char::isDigit).contains(digits)) ||
                row.client.policies.any { it.policyNumber.lowercase().contains(q) }
        }
        .sortedWith(compareBy<ClientWithState> { it.state.nextDue ?: "9999" }.thenBy { it.client.key })

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(
                "Contact every client at least $CONTACTS_PER_QUARTER times a quarter. ${quarter.label}: ${quarter.daysLeft} ${if (quarter.daysLeft == 1L) "day" else "days"} left.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { SearchField(query, { query = it; shown = 50 }, "Search name, phone or policy number") }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TouchView.entries.forEach { v ->
                    FilterChip(selected = v == view, onClick = { view = v; shown = 50 }, label = { Text("${v.label} ${rows.count { matches(v, it, today) }}") })
                }
            }
        }
        item { ErrorText(contacts.error) }
        when {
            loading -> item { Loading() }
            filtered.isEmpty() -> item {
                EmptyState(
                    if (q.isNotEmpty()) "No clients match" else if (view == TouchView.Due) "Nobody is due right now" else "No clients here",
                    if (view == TouchView.Due && q.isEmpty()) "Clients show here when their next contact is due. Open a client to log a call." else "Try another list or search.",
                    Icons.Outlined.Handshake,
                )
            }
            else -> items(filtered.take(shown), key = { it.client.key }) { row ->
                SectionCard(onClick = { nav.navigate(Routes.client(row.client.key)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(row.client.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${row.client.policies.size} ${if (row.client.policies.size == 1) "policy" else "policies"}${row.client.phone?.let { " · $it" }.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        QuarterBadge(row.state.thisQuarter)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        NextContactBadge(row.state.status, row.state.nextDue)
                        Badge(row.state.lastContact?.let { "Last: ${displayStoredDate(it)}" } ?: "Never contacted", Tone.Neutral)
                    }
                    row.summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    ContactButtons(row.client.phone, row.client.email, checkInMessage(row.client.name, user?.displayName), "Checking in")
                }
            }
        }
        if (filtered.size > shown) item { TextButton(onClick = { shown += 50 }) { Text("Show more (${filtered.size - shown} left)") } }
    }
}

@Composable
fun QuarterBadge(count: Int) =
    Badge("${minOf(count, 99)}/$CONTACTS_PER_QUARTER this quarter", if (count >= CONTACTS_PER_QUARTER) Tone.Success else if (count > 0) Tone.Warning else Tone.Neutral)

@Composable
fun NextContactBadge(status: ContactStatus, nextDue: String?) = when (status) {
    ContactStatus.Overdue -> Badge("Overdue · ${displayStoredDate(nextDue)}", Tone.Danger)
    ContactStatus.Today -> Badge("Call today", Tone.Warning)
    ContactStatus.Upcoming -> Badge("Next ${displayStoredDate(nextDue)}", Tone.Info)
    ContactStatus.Never -> Badge("Not contacted yet", Tone.Neutral)
}

/** One client: contacts this quarter, the next reminder (automatic or set by hand), policies and the contact log */
@Composable
fun ClientContactScreen(clientKey: String, nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val contacts by app.clientContacts.collectAsStateWithLifecycle()
    val (rows, loading) = rememberClientRows()
    val row = rows.firstOrNull { it.client.key == clientKey }
    val record = contacts.items.firstOrNull { it.id == clientKey }
    val log by remember(clientKey) { ClientContactRepository.listenInteractions(clientKey) }.collectAsState(initial = emptyList())
    val runner = rememberRunner()
    var logging by remember { mutableStateOf(false) }
    var reminder by rememberSaveable(record?.nextFollowUpDate) { mutableStateOf(record?.nextFollowUpDate.orEmpty()) }

    SubScreen(row?.client?.name ?: "Client", onBack = { nav.popBackStack() }, modifier = modifier) { padding ->
        if (row == null) {
            if (loading) Loading(Modifier.padding(padding)) else EmptyState("Client not found", modifier = Modifier.padding(padding))
            return@SubScreen
        }
        val me = user ?: return@SubScreen
        val state = clientContactState(record, today())
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard {
                    Text(row.client.name, style = MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        QuarterBadge(state.thisQuarter)
                        NextContactBadge(state.status, state.nextDue)
                    }
                    ContactButtons(row.client.phone, row.client.email, checkInMessage(row.client.name, me.displayName), "Checking in")
                    Button(onClick = { logging = true }, modifier = Modifier.padding(top = 4.dp)) { Text("Log a call or note") }
                }
            }
            item {
                SectionCard(title = "Next contact") {
                    DetailRow("Last contact", state.lastContact?.let(::displayStoredDate) ?: "Never")
                    DetailRow("Next contact", state.nextDue?.let { displayStoredDate(it) + if (state.reminderSetByHand) " (set by hand)" else " (automatic)" } ?: "After the first call")
                    DateField("Remind me on", reminder, { reminder = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !runner.busy && reminder != record?.nextFollowUpDate.orEmpty(),
                            onClick = {
                                runner.run(if (reminder.isEmpty()) "Reminder set back to automatic" else "Reminder set for ${displayStoredDate(reminder)}") {
                                    ClientContactRepository.setReminder(clientKey, row.client.name, reminder, me)
                                }
                            },
                        ) { Text("Set reminder") }
                        if (record?.nextFollowUpDate != null) {
                            TextButton(enabled = !runner.busy, onClick = {
                                reminder = ""
                                runner.run("Reminder set back to automatic") { ClientContactRepository.setReminder(clientKey, row.client.name, "", me) }
                            }) { Text("Use automatic") }
                        }
                    }
                }
            }
            item {
                SectionCard(title = "Policies") {
                    row.client.policies.take(8).forEach { p ->
                        TextButton(onClick = { nav.navigate(Routes.policy(p.id)) }) {
                            Text("${displayProductType(p.productType).ifBlank { "Policy" }} · ${p.policyNumber} · to ${displayStoredDate(p.expiryDate)}", modifier = Modifier.weight(1f))
                        }
                    }
                    if (row.client.policies.size > 8) Text("and ${row.client.policies.size - 8} more", style = MaterialTheme.typography.bodySmall)
                }
            }
            item { Text("Calls, messages and notes", style = MaterialTheme.typography.titleMedium) }
            if (log.isEmpty()) item { Text("Nothing logged yet", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(log, key = { it.id }) { entry ->
                SectionCard {
                    Row {
                        Text(INTERACTION_TYPE_LABELS[entry.type] ?: entry.type, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text(displayStoredDate(entry.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(entry.summary)
                    entry.outcome?.let { Text("Outcome: $it", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text("by ${entry.by.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (logging) {
            ClientLogDialog(row.client.name, onDismiss = { logging = false }) { type, summary, outcome, date, nextReminder ->
                logging = false
                runner.run("${INTERACTION_TYPE_LABELS[type]} logged") {
                    // A client's reminder is worked out from their contacts unless one is typed; a
                    // note isn't a contact, so on its own it keeps the reminder
                    val follow = if (type == "note" && nextReminder.isEmpty()) null else nextReminder
                    ClientContactRepository.addContact(clientKey, row.client.name, type, summary, outcome, date, me, follow)
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ClientLogDialog(name: String, onDismiss: () -> Unit, onSave: (String, String, String?, String, String) -> Unit) {
    var type by rememberSaveable { mutableStateOf("call") }
    var summary by rememberSaveable { mutableStateOf("") }
    var outcome by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(today().iso()) }
    var reminder by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log contact with $name") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    INTERACTION_TYPE_LABELS.forEach { (key, label) -> FilterChip(selected = type == key, onClick = { type = key }, label = { Text(label) }) }
                }
                Field("What was discussed *", summary, { summary = it }, singleLine = false, minLines = 2)
                Field("Outcome", outcome, { outcome = it })
                DateField("Date of contact", date, { value -> date = value.takeIf { it.isNotBlank() && it <= today().iso() } ?: today().iso() }, clearable = false)
                DateField("Next reminder (optional)", reminder, { reminder = it })
                Text(
                    "Leave the reminder empty to be reminded automatically ($CONTACTS_PER_QUARTER contacts a quarter).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = summary.isNotBlank(), onClick = { onSave(type, summary, outcome, date, reminder) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
