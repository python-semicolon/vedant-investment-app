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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.data.AppUser
import com.vedantinvest.app.data.Task
import com.vedantinvest.app.data.TaskRepository
import com.vedantinvest.app.domain.TASK_PRIORITY_LABELS
import com.vedantinvest.app.domain.TASK_STATUS_LABELS
import com.vedantinvest.app.domain.canCompleteTask
import com.vedantinvest.app.domain.displayDay
import com.vedantinvest.app.domain.formatDays
import com.vedantinvest.app.domain.isTaskObserver
import com.vedantinvest.app.domain.isTaskOverdue
import com.vedantinvest.app.domain.isTaskParticipant
import com.vedantinvest.app.domain.isUpcomingRepeat
import com.vedantinvest.app.domain.TaskSort
import com.vedantinvest.app.domain.taskComparator
import com.vedantinvest.app.domain.TeamStats
import com.vedantinvest.app.domain.teamStats
import com.vedantinvest.app.ui.components.color
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.remember
import com.vedantinvest.app.domain.taskOrder
import com.vedantinvest.app.domain.taskQuoteTimes
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.domain.unreadMessageCount
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.ErrorText
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SearchField
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.Tone
import com.vedantinvest.app.ui.components.rememberRunner

private enum class TaskView(val label: String, val more: Boolean = false, val adminOnly: Boolean = false) {
    Mine("My tasks"), Created("I created"), All("All open"), Done("Done"),
    Following("Following", more = true), Upcoming("Upcoming repeats", more = true), Archived("Archived", more = true),
    Team("Team performance", more = true, adminOnly = true),
}

/**
 * Tasks and the CRM pipeline. Each person sees only the tasks they created, were given, or
 * were added to as a participant or observer.
 */
@Composable
fun TasksScreen(nav: NavHostController, modifier: Modifier) {
    // Leads have their own button on Home and their own screen
    Column(modifier.fillMaxSize()) { TaskList(nav) }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TaskList(nav: NavHostController) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val visible by app.tasks.collectAsStateWithLifecycle()
    val all by app.allTasks.collectAsStateWithLifecycle()
    val members by app.members.collectAsStateWithLifecycle()
    var view by rememberSaveable { mutableStateOf(TaskView.Mine) }
    var sort by rememberSaveable { mutableStateOf(TaskSort.DeadlineSoonest) }
    var query by rememberSaveable { mutableStateOf("") }
    val me = user?.userId
    val runner = rememberRunner()
    // Repeats more than 3 days away are only in the full list, under "Upcoming repeats"
    val state = if (view == TaskView.Upcoming) all else visible

    val shown = state.items.filter { task ->
        val matchesView = when (view) {
            TaskView.Mine -> !task.archived && task.status != "completed" && (task.assigneeId == me || isTaskParticipant(task, me))
            TaskView.Created -> !task.archived && task.status != "completed" && task.createdById == me
            TaskView.Following -> !task.archived && task.status != "completed" && isTaskObserver(task, me)
            TaskView.All -> !task.archived && task.status != "completed"
            TaskView.Done -> !task.archived && task.status == "completed"
            TaskView.Archived -> task.archived
            TaskView.Upcoming -> isUpcomingRepeat(task)
            TaskView.Team -> false // Shows people, not tasks
        }
        val q = query.trim().lowercase()
        matchesView && (q.isEmpty() || listOfNotNull(task.title, task.description, task.assigneeName, task.relatedPolicyholderName, task.relatedLeadName, task.relatedClientFolderName)
            .any { it.lowercase().contains(q) })
    }.sortedWith(taskComparator(sort))

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SearchField(query, { query = it }, "Search tasks") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TaskView.entries.filterNot { it.more }.forEach { v -> FilterChip(selected = v == view, onClick = { view = v }, label = { Text(v.label) }) }
                    // Less used lists, under More
                    var more by remember { mutableStateOf(false) }
                    Box {
                        FilterChip(
                            selected = view.more,
                            onClick = { more = true },
                            label = { Text(if (view.more) view.label else "More ▾") },
                        )
                        DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                            TaskView.entries.filter { it.more && (!it.adminOnly || user?.isAdmin == true) }.forEach { v ->
                                DropdownMenuItem(text = { Text(v.label) }, onClick = { view = v; more = false })
                            }
                        }
                    }
                }
            }
            if (view == TaskView.Team) {
                val stats = teamStats(visible.items, members)
                item {
                    Text(
                        "Each person's tasks: open, overdue, done this month, done after the deadline, and how long quotations took to close.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(stats, key = { it.userId }) { s -> TeamRow(s) }
                return@LazyColumn
            }
            item {
                // Sort sits apart from the filters: it reorders the list, it hides nothing
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${shown.size} ${if (shown.size == 1) "task" else "tasks"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    SortButton(sort) { sort = it }
                }
            }
            if (view == TaskView.Upcoming) {
                item {
                    Text(
                        "Repeating tasks wait here until 3 days before their date, then show in your normal list.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { ErrorText(state.error) }
            when {
                state.loading -> item { Loading() }
                shown.isEmpty() -> item {
                    EmptyState(
                        "No tasks here",
                        "Tasks are private: you see the ones you created, were given, or were added to.",
                        Icons.Outlined.TaskAlt,
                    )
                }
                else -> items(shown, key = { it.id }) { task ->
                    TaskCard(task, user, onOpen = { nav.navigate(Routes.task(task.id)) }) {
                        val u = user ?: return@TaskCard
                        if (!canCompleteTask(task, u)) {
                            runner.say("Only ${task.createdByName} or an admin can ${if (task.status == "completed") "reopen" else "complete"} this task")
                        } else {
                            val completing = task.status != "completed"
                            runner.run(if (completing) "Task completed" else "Task reopened") {
                                TaskRepository.setStatus(task, if (completing) "completed" else "in_progress", u)
                            }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { nav.navigate(Routes.newTask()) },
            icon = { Icon(Icons.Outlined.Add, null) },
            text = { Text("New task") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

/** One person in Team performance: big numbers that read at a glance */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TeamRow(s: TeamStats) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${s.total} ${if (s.total == 1) "task" else "tasks"}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Open", s.open.toString(), Modifier.weight(1f))
            Stat("Overdue", s.overdue.toString(), Modifier.weight(1f), if (s.overdue > 0) Tone.Danger else null)
            Stat("Done", s.completed.toString(), Modifier.weight(1f), Tone.Success)
            Stat("This month", s.completedThisMonth.toString(), Modifier.weight(1f))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (s.completedLate > 0) Badge("${s.completedLate} done late", Tone.Warning)
            if (s.quotes > 0) Badge("${s.quotes} quotes · avg ${formatDays(s.avgQuoteToCloseDays)} to close", Tone.Info)
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier, tone: Tone? = null) {
    val valueColor = if (tone != null) tone.color() else MaterialTheme.colorScheme.onSurface
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = valueColor)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** "Sort: Deadline" button with the website's sort options */
@Composable
private fun SortButton(sort: TaskSort, onChange: (TaskSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Icon(Icons.AutoMirrored.Outlined.Sort, null)
            Text("  " + sort.label.substringBefore(':'), maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                "Sort tasks by",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            TaskSort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    leadingIcon = { RadioButton(selected = option == sort, onClick = null) },
                    onClick = { onChange(option); open = false },
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun TaskCard(task: Task, user: AppUser?, onOpen: () -> Unit, onToggle: () -> Unit) {
    val done = task.status == "completed"
    val unread = unreadMessageCount(task, user?.userId)
    SectionCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.Top) {
            IconButton(onClick = onToggle) {
                Icon(
                    if (done) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    if (done) "Reopen task" else "Complete task",
                    tint = if (done) Tone.Success.let { com.vedantinvest.app.ui.theme.Success } else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(Modifier.weight(1f).padding(top = 10.dp)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${task.assigneeName}${task.deadline?.let { " · due ${it.displayDay()}" }.orEmpty()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isTaskOverdue(task)) Badge("Overdue", Tone.Danger)
            if (task.priority != "medium") Badge("${TASK_PRIORITY_LABELS[task.priority]} priority", if (task.priority == "high") Tone.Danger else Tone.Neutral)
            if (task.status == "pending") Badge(TASK_STATUS_LABELS[task.status].orEmpty(), Tone.Neutral)
            if (task.quotedAt != null) QuoteBadge(task)
            if (task.recurrenceId != null) Badge("Repeats · ${task.recurrenceIndex ?: "?"}/${task.recurrenceCount ?: "?"}", Tone.Accent)
            if (unread > 0) Badge("$unread new ${if (unread == 1) "message" else "messages"}", Tone.Danger)
            task.relatedPolicyholderName?.let { Badge(it, Tone.Info) }
            task.relatedLeadName?.let { Badge("Lead: $it", Tone.Accent) }
            task.relatedClientFolderName?.let {
                Badge("Cross-sell${task.crossSellProduct?.let { p -> " " + com.vedantinvest.app.domain.displayProductType(p) }.orEmpty()}: $it", Tone.Info)
            }
        }
    }
}

/** Quotation closed N days after it was given, or open N days (amber after a week) */
@Composable
fun QuoteBadge(task: Task) {
    val times = taskQuoteTimes(task, today())
    if (times.quoteToCloseDays != null) Badge("Quote closed in ${formatDays(times.quoteToCloseDays)}", Tone.Success)
    else Badge("Quote open ${formatDays(times.openDays)}", if ((times.openDays ?: 0) > 7) Tone.Warning else Tone.Info)
}
