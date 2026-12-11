package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.outlined.Handshake
import com.vedantinvest.app.ui.components.open
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.data.AppUser
import com.vedantinvest.app.domain.collectFollowUps
import com.vedantinvest.app.domain.display
import com.vedantinvest.app.domain.expiringPolicies
import com.vedantinvest.app.domain.isTaskOverdue
import com.vedantinvest.app.domain.isUpcomingRepeat
import com.vedantinvest.app.domain.toLocalDate
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.domain.unreadMessageCount
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.Section
import com.vedantinvest.app.ui.components.Tone
import com.vedantinvest.app.ui.components.color
import java.time.LocalTime
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.vedantinvest.app.domain.matches
import com.vedantinvest.app.ui.components.SearchField

/**
 * The start screen: what needs attention today, the most common jobs as big buttons, and every
 * section of the app one tap away.
 */
@Composable
fun HomeScreen(nav: NavHostController, user: AppUser, go: (Section) -> Unit, modifier: Modifier) {
    val app = LocalAppState.current
    val policies by app.policies.collectAsStateWithLifecycle()
    val leads by app.leads.collectAsStateWithLifecycle()
    val tasks by app.tasks.collectAsStateWithLifecycle()
    val today = today()
    val context = androidx.compose.ui.platform.LocalContext.current
    var update by remember { mutableStateOf<com.vedantinvest.app.data.AppUpdate?>(null) }
    LaunchedEffect(Unit) { update = com.vedantinvest.app.data.UpdateCheck.check() }

    val renewals = remember(policies.items) { expiringPolicies(policies.items, today) }
    val followUps = remember(leads.items) { collectFollowUps(leads.items, today) }
    val myTasksDue = tasks.items.count { task ->
        task.status != "completed" && !task.archived && !isUpcomingRepeat(task) &&
            (task.assigneeId == user.userId || task.participants.any { it.userId == user.userId }) &&
            task.deadline != null && (isTaskOverdue(task) || !task.deadline.toLocalDate().isAfter(today))
    }
    val (clientRows, _) = rememberClientRows()
    val dueClientCount = com.vedantinvest.app.domain.dueClients(clientRows).size
    val unread = tasks.items.sumOf { unreadMessageCount(it, user.userId) }
    val greeting = when (LocalTime.now().hour) {
        in 0..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }

    var query by rememberSaveable { mutableStateOf("") }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text("$greeting, ${user.displayName.substringBefore(' ')}", style = MaterialTheme.typography.headlineSmall)
            Text(today.display(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // A newer version on GitHub: one tap downloads it, then it installs over this one
        update?.let { found ->
            item {
                AttentionRow(
                    Attention(
                        "New version ${found.version} is ready",
                        "Tap to download, then open the file to update. Your data stays.",
                        Icons.Outlined.SystemUpdate,
                        Tone.Brand,
                    ) { context.open(found.downloadUrl) },
                )
            }
        }
        // One search for everything: clients and policies, leads and tasks
        item { SearchField(query, { query = it }, "Search clients, policies, leads, tasks") }
        val q = query.trim()
        if (q.isNotEmpty()) {
            val lower = q.lowercase()
            val policyHits = policies.items.filter { it.matches(q) }
            val leadHits = leads.items.filter { l ->
                listOfNotNull(l.name, l.phone, l.email, l.interestedIn, l.notes).any { it.lowercase().contains(lower) }
            }
            val taskHits = tasks.items.filter { t ->
                listOfNotNull(t.title, t.description, t.relatedPolicyholderName, t.relatedLeadName, t.assigneeName).any { it.lowercase().contains(lower) }
            }
            if (policyHits.isEmpty() && leadHits.isEmpty() && taskHits.isEmpty()) {
                item { AttentionRow(Attention("Nothing found", "No client, policy, lead or task matches \"$q\"", Icons.Outlined.Search, Tone.Neutral, null)) }
            }
            if (policyHits.isNotEmpty()) {
                item { SectionLabel("Policies (${policyHits.size})") }
                policyHits.take(5).forEach { p -> item(key = "p" + p.id) { PolicyCard(p) { nav.navigate(Routes.policy(p.id)) } } }
                if (policyHits.size > 5) item { androidx.compose.material3.TextButton(onClick = { go(Section.Policies) }) { Text("See all in Policies") } }
            }
            if (leadHits.isNotEmpty()) {
                item { SectionLabel("Leads (${leadHits.size})") }
                leadHits.take(5).forEach { l -> item(key = "l" + l.id) { LeadCard(l, user.displayName) { nav.navigate(Routes.lead(l.id)) } } }
            }
            if (taskHits.isNotEmpty()) {
                item { SectionLabel("Tasks (${taskHits.size})") }
                taskHits.take(5).forEach { t -> item(key = "t" + t.id) { TaskCard(t, user, onOpen = { nav.navigate(Routes.task(t.id)) }, onToggle = { nav.navigate(Routes.task(t.id)) }) } }
            }
            return@LazyColumn
        }

        // Today: only what needs doing
        item { SectionLabel("Today") }
        val loading = policies.loading || tasks.loading
        val attention = listOfNotNull(
            renewals.size.takeIf { it > 0 }?.let {
                Attention("$it ${if (it == 1) "policy" else "policies"} to renew", "Send reminders, renew or mark lapsed", Icons.Outlined.NotificationsActive, Tone.Warning) { go(Section.Reminders) }
            },
            myTasksDue.takeIf { it > 0 }?.let {
                Attention("$it ${if (it == 1) "task" else "tasks"} due", "Due today or overdue", Icons.Outlined.TaskAlt, Tone.Danger) { go(Section.Tasks) }
            },
            dueClientCount.takeIf { it > 0 }?.let {
                Attention("$it ${if (it == 1) "client" else "clients"} to call", "Regular check-in, 3 times a quarter", Icons.Outlined.Handshake, Tone.Success) { go(Section.StayInTouch) }
            },
            followUps.size.takeIf { it > 0 }?.let {
                Attention("$it lead ${if (it == 1) "follow-up" else "follow-ups"}", "Customers to call back today", Icons.Outlined.CalendarMonth, Tone.Accent) { go(Section.Reminders) }
            },
            unread.takeIf { it > 0 }?.let {
                Attention("$it new ${if (it == 1) "message" else "messages"}", "In your tasks' chat", Icons.AutoMirrored.Outlined.Chat, Tone.Info) { go(Section.Tasks) }
            },
        )
        if (!loading && attention.isEmpty()) {
            item { AttentionRow(Attention("All caught up", "Nothing due today", Icons.Outlined.CheckCircle, Tone.Success, null)) }
        }
        attention.forEach { a -> item { AttentionRow(a) } }

        // The most common jobs
        item { SectionLabel("Quick actions") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAction("Add policy", Icons.Outlined.AddCircleOutline, primary = true, modifier = Modifier.weight(1f)) { go(Section.AddPolicy) }
                    QuickAction("Find a policy", Icons.Outlined.Search, modifier = Modifier.weight(1f)) { go(Section.Policies) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAction("New task", Icons.Outlined.AddTask, modifier = Modifier.weight(1f)) { nav.navigate(Routes.newTask()) }
                    QuickAction("Add lead", Icons.Outlined.PersonAdd, modifier = Modifier.weight(1f)) { nav.navigate(Routes.NEW_LEAD) }
                }
            }
        }

        // Everything else, one tap away
        item { SectionLabel("Everything") }
        val sections = Section.entries.filter {
            it != Section.Home && it != Section.AddPolicy && (!it.adminOnly || user.isAdmin)
        }
        sections.chunked(2).forEach { row ->
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { section -> SectionTile(section, Modifier.weight(1f)) { go(section) } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

private class Attention(val title: String, val subtitle: String, val icon: ImageVector, val tone: Tone, val onClick: (() -> Unit)?)

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun AttentionRow(item: Attention) {
    val color = item.tone.color()
    val content: @Composable () -> Unit = {
        Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Surface(color = color.copy(alpha = 0.15f), shape = CircleShape, modifier = Modifier.size(44.dp)) {}
                Icon(item.icon, null, tint = color)
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium)
                Text(item.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (item.onClick != null) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    val border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    if (item.onClick != null) {
        Card(onClick = item.onClick, colors = colors, border = border, shape = RoundedCornerShape(16.dp)) { content() }
    } else {
        Card(colors = colors, border = border, shape = RoundedCornerShape(16.dp)) { content() }
    }
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val container = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val content = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.heightIn(min = 64.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, modifier = Modifier.size(26.dp))
            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SectionTile(section: Section, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.heightIn(min = 112.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(section.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
            Text(section.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                section.hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                textAlign = TextAlign.Start,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

