package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.domain.LEAD_STAGES
import com.vedantinvest.app.domain.OPEN_STAGES
import com.vedantinvest.app.domain.averageDays
import com.vedantinvest.app.domain.collectFollowUps
import com.vedantinvest.app.domain.display
import com.vedantinvest.app.domain.expiringPolicies
import com.vedantinvest.app.domain.formatDays
import com.vedantinvest.app.domain.isTaskOverdue
import com.vedantinvest.app.domain.leadQuoteTimes
import com.vedantinvest.app.domain.lineLabel
import com.vedantinvest.app.domain.lineOfBusiness
import com.vedantinvest.app.domain.parseDay
import com.vedantinvest.app.domain.premium
import com.vedantinvest.app.domain.rupees
import com.vedantinvest.app.domain.stageLabel
import com.vedantinvest.app.domain.toLocalDate
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Section
import com.vedantinvest.app.ui.components.ErrorText
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.StatCard
import com.vedantinvest.app.ui.components.Tone
import kotlin.math.roundToInt

private enum class Period(val label: String, val days: Long?) {
    Month("This month", null), Days90("90 days", 90), Year("12 months", 365), All("All time", null)
}

/** The business at a glance: policies, premium, renewals due, leads and tasks */
@Composable
fun DashboardScreen(nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val policiesState by app.policies.collectAsStateWithLifecycle()
    val leadsState by app.leads.collectAsStateWithLifecycle()
    val tasksState by app.tasks.collectAsStateWithLifecycle()
    var period by rememberSaveable { mutableStateOf(Period.Year) }
    val today = today()

    // "Others" policies are kept for reminders but left out of the business numbers
    val active = remember(policiesState.items) { policiesState.items.filterNot { it.isOthersPolicy } }
    val inPeriod = remember(active, period) {
        active.filter { policy ->
            val start = parseDay(policy.startDate) ?: policy.createdAt.toLocalDate()
            when (period) {
                Period.All -> true
                Period.Month -> start.year == today.year && start.month == today.month
                else -> !start.isBefore(today.minusDays(period.days!! - 1)) && !start.isAfter(today)
            }
        }
    }
    val expiring = remember(policiesState.items) { expiringPolicies(policiesState.items, today) }
    val leads = leadsState.items
    val followUps = remember(leads) { collectFollowUps(leads, today) }
    val myOpenTasks = tasksState.items.filter { it.status != "completed" && !it.archived && (it.assigneeId == user?.userId || it.participants.any { m -> m.userId == user?.userId }) }
    val overdueTasks = tasksState.items.count { isTaskOverdue(it) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Hello, ${user?.displayName?.substringBefore(' ').orEmpty()}", style = MaterialTheme.typography.headlineSmall)
            Text(today.display(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { ErrorText(policiesState.error) }
        if (policiesState.loading) {
            item { Loading() }
            return@LazyColumn
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Period.entries.forEach { p -> FilterChip(selected = p == period, onClick = { period = p }, label = { Text(p.label) }) }
            }
        }
        item {
            Grid(
                listOf(
                    { m ->
                        StatCard("Policies", "${inPeriod.size}", m, "${active.size} on file", Tone.Brand, Icons.Outlined.Description) {
                            nav.navigate(Section.Policies.route)
                        }
                    },
                    { m -> StatCard("Premium", rupees(inPeriod.sumOf { it.premium() }), m, "Policies starting ${period.label.lowercase()}", Tone.Success, Icons.Outlined.Payments) },
                    { m ->
                        StatCard(
                            "Renewals due", "${expiring.count { it.daysRemaining >= 0 }}", m,
                            "${expiring.count { it.daysRemaining < 0 }} expired in the last 10 days", Tone.Warning, Icons.Outlined.NotificationsActive,
                        ) { nav.navigate(Section.Reminders.route) }
                    },
                    { m ->
                        StatCard("My open tasks", "${myOpenTasks.size}", m, if (overdueTasks > 0) "$overdueTasks overdue" else "None overdue", if (overdueTasks > 0) Tone.Danger else Tone.Info, Icons.Outlined.TaskAlt) {
                            nav.navigate(Section.Tasks.route)
                        }
                    },
                ),
            )
        }

        val byLine = inPeriod.groupBy { lineLabel(it.lineOfBusiness()) }
            .map { (line, list) -> Triple(line, list.size, list.sumOf { it.premium() }) }
            .sortedByDescending { it.third }
        if (byLine.isNotEmpty()) {
            item {
                SectionCard(title = "Premium by line of business") {
                    val max = byLine.maxOf { it.third }.coerceAtLeast(1.0)
                    byLine.forEach { (line, count, premium) ->
                        BarRow(line, "$count · ${rupees(premium)}", (premium / max).toFloat())
                    }
                }
            }
        }

        val byInsurer = inPeriod.groupBy { it.insuranceCompany.trim().ifBlank { "Not set" } }
            .map { (name, list) -> Triple(name, list.size, list.sumOf { it.premium() }) }
            .sortedByDescending { it.third }
            .take(6)
        if (byInsurer.isNotEmpty()) {
            item {
                SectionCard(title = "Top insurers") {
                    val max = byInsurer.maxOf { it.third }.coerceAtLeast(1.0)
                    byInsurer.forEach { (name, count, premium) -> BarRow(name, "$count · ${rupees(premium)}", (premium / max).toFloat()) }
                }
            }
        }

        item {
            val open = leads.count { it.stage in OPEN_STAGES }
            val won = leads.count { it.stage == "won" }
            val lost = leads.count { it.stage == "lost" }
            val conversion = if (won + lost > 0) "${(won * 100.0 / (won + lost)).roundToInt()}% won" else "No closed leads yet"
            val times = leads.map { leadQuoteTimes(it, today) }
            val closed = times.mapNotNull { it.quoteToCloseDays }
            Grid(
                listOf(
                    { m -> StatCard("Open leads", "$open", m, conversion, Tone.Accent, Icons.Outlined.TrackChanges) { nav.navigate(Section.Leads.route) } },
                    { m ->
                        StatCard(
                            "Follow-ups", "${followUps.size}", m,
                            "${followUps.count { it.daysOverdue > 0 }} overdue", if (followUps.any { it.daysOverdue > 0 }) Tone.Danger else Tone.Info, Icons.Outlined.CalendarMonth,
                        ) { nav.navigate(Section.Reminders.route) }
                    },
                    { m ->
                        StatCard(
                            "Quote to close", formatDays(averageDays(closed.map { it })), m,
                            "Average of ${closed.size} closed · quote ${formatDays(averageDays(times.map { it.toQuoteDays }))} after added",
                            Tone.Info, Icons.Outlined.HourglassEmpty,
                        )
                    },
                    { m -> StatCard("Won", "$won", m, "$lost lost", Tone.Success, Icons.Outlined.TrendingUp) },
                ),
            )
        }

        if (leads.isNotEmpty()) {
            item {
                SectionCard(title = "Leads by stage") {
                    val max = LEAD_STAGES.maxOf { s -> leads.count { it.stage == s } }.coerceAtLeast(1)
                    LEAD_STAGES.forEach { stage ->
                        val count = leads.count { it.stage == stage }
                        BarRow(stageLabel(stage), "$count", count.toFloat() / max)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

/** Two cards per row */
@Composable
private fun Grid(cards: List<@Composable (Modifier) -> Unit>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        cards.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { card -> Box(Modifier.weight(1f)) { card(Modifier) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun BarRow(label: String, value: String, fraction: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            drawStopIndicator = {},
        )
    }
}
