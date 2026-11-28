package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.data.Lead
import com.vedantinvest.app.domain.FollowUpStatus
import com.vedantinvest.app.domain.LEAD_STAGES
import com.vedantinvest.app.domain.OPEN_STAGES
import com.vedantinvest.app.domain.displayStoredDate
import com.vedantinvest.app.domain.followUpStatus
import com.vedantinvest.app.domain.formatDays
import com.vedantinvest.app.domain.leadMessage
import com.vedantinvest.app.domain.leadQuoteTimes
import com.vedantinvest.app.domain.rupees
import com.vedantinvest.app.domain.stageLabel
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.ContactButtons
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.ErrorText
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SearchField
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.Tone

fun stageTone(stage: String) = when (stage) {
    "contacted" -> Tone.Info
    "quote-sent" -> Tone.Accent
    "negotiation" -> Tone.Warning
    "won" -> Tone.Success
    "lost" -> Tone.Danger
    else -> Tone.Neutral
}

/** The CRM pipeline: leads by stage, with search and "assigned to me" */
@Composable
fun LeadsScreen(nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val state by app.leads.collectAsStateWithLifecycle()
    var stage by rememberSaveable { mutableStateOf("open") }
    var mine by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    val q = query.trim().lowercase()
    val shown = state.items.filter { lead ->
        (stage == "all" || (stage == "open" && lead.stage in OPEN_STAGES) || lead.stage == stage) &&
            (!mine || lead.assignedTo?.userId == user?.userId) &&
            (q.isEmpty() || listOfNotNull(lead.name, lead.phone, lead.email).any { it.lowercase().contains(q) })
    }
    val open = state.items.count { it.stage in OPEN_STAGES }

    Box(modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SearchField(query, { query = it }, "Search name, phone or email") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = stage == "open", onClick = { stage = "open" }, label = { Text("Open $open") })
                    LEAD_STAGES.forEach { s ->
                        FilterChip(selected = stage == s, onClick = { stage = s }, label = { Text("${stageLabel(s)} ${state.items.count { it.stage == s }}") })
                    }
                    FilterChip(selected = stage == "all", onClick = { stage = "all" }, label = { Text("All ${state.items.size}") })
                }
            }
            item { FilterChip(selected = mine, onClick = { mine = !mine }, label = { Text("Assigned to me") }) }
            item { ErrorText(state.error) }
            when {
                state.loading -> item { Loading() }
                shown.isEmpty() -> item {
                    EmptyState(
                        if (state.items.isEmpty()) "No leads yet" else "No leads match",
                        if (state.items.isEmpty()) "Add people who may buy a policy, then move them through the pipeline as you talk to them."
                        else "Try another stage, search or filter.",
                        Icons.Outlined.TrackChanges,
                    )
                }
                else -> items(shown, key = { it.id }) { lead -> LeadCard(lead, user?.displayName) { nav.navigate(Routes.lead(lead.id)) } }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { nav.navigate(Routes.NEW_LEAD) },
            icon = { Icon(Icons.Outlined.PersonAdd, null) },
            text = { Text("Add lead") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun LeadCard(lead: Lead, senderName: String?, onClick: () -> Unit) {
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(lead.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(lead.interestedIn, lead.expectedPremium?.let(::rupees)).joinToString(" · ").ifBlank { "No details yet" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Badge(stageLabel(lead.stage), stageTone(lead.stage))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FollowUpBadge(lead)
            LeadQuoteBadge(lead)
            if (lead.convertedPolicyId != null) Badge("Policy added", Tone.Success)
            lead.lostReason?.takeIf { lead.stage == "lost" }?.let { Badge(it, Tone.Neutral) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(lead.assignedTo?.name ?: "Unassigned", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            ContactButtons(lead.phone, lead.email, leadMessage(lead, senderName), "Your insurance enquiry")
        }
    }
}

@Composable
fun FollowUpBadge(lead: Lead) {
    val date = lead.nextFollowUpDate ?: return
    if (lead.stage !in OPEN_STAGES) return
    when (followUpStatus(date, today())) {
        FollowUpStatus.Overdue -> Badge("Overdue · ${displayStoredDate(date)}", Tone.Danger)
        FollowUpStatus.Today -> Badge("Follow up today", Tone.Warning)
        FollowUpStatus.Upcoming -> Badge("Follow up ${displayStoredDate(date)}", Tone.Info)
        FollowUpStatus.None -> Unit
    }
}

/** Closed N days after the quote, or quote open N days (amber after a week) */
@Composable
fun LeadQuoteBadge(lead: Lead) {
    val times = leadQuoteTimes(lead, today())
    when {
        times.quoteToCloseDays != null -> Badge("Closed in ${formatDays(times.quoteToCloseDays)}", if (lead.stage == "won") Tone.Success else Tone.Neutral)
        times.openDays != null -> Badge("Quote open ${formatDays(times.openDays)}", if (times.openDays > 7) Tone.Warning else Tone.Neutral)
    }
}
