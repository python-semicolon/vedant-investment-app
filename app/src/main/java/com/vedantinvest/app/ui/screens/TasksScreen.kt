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

private enum class TaskView(val label: String, val more: Boolean = false) {
    Mine("My tasks"), Created("I created"), All("All open"), Done("Done"),
    Following("Following", more = true), Upcoming("Upcoming repeats", more = true), Archived("Archived", more = true),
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
    val state by app.tasks.collectAsStateWithLifecycle()
    var view by rememberSaveable { mutableStateOf(TaskView.Mine) }
    var query by rememberSaveable { mutableStateOf("") }
    val me = user?.userId
    val runner = rememberRunner()

    val shown = state.items.filter { task ->
        val matchesView = when (view) {
            TaskView.Mine -> !task.archived && task.status != "completed" && (task.assigneeId == me || isTaskParticipant(task, me))
            TaskView.Created -> !task.archived && task.status != "completed" && task.createdById == me
            TaskView.Following -> !task.archived && task.status != "completed" && isTaskObserver(task, me)
            TaskView.All -> !task.archived && task.status != "completed"
            TaskView.Done -> !task.archived && task.status == "completed"
            TaskView.Archived -> task.archived
            TaskView.Upcoming -> isUpcomingRepeat(task)
        }
        // Repeats more than 3 days away wait under "Upcoming repeats"
        val waiting = view != TaskView.Upcoming && isUpcomingRepeat(task)
        val q = query.trim().lowercase()
        matchesView && !waiting && (q.isEmpty() || listOfNotNull(task.title, task.description, task.assigneeName, task.relatedPolicyholderName, task.relatedLeadName)
            .any { it.lowercase().contains(q) })
    }.sortedWith(taskOrder)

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
                            TaskView.entries.filter { it.more }.forEach { v ->
                                DropdownMenuItem(text = { Text(v.label) }, onClick = { view = v; more = false })
                            }
                        }
                    }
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
