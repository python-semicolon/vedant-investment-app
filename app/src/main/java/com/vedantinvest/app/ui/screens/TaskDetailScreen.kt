package com.vedantinvest.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vedantinvest.app.data.Files
import com.vedantinvest.app.data.MAX_ATTACHMENT_BYTES
import com.vedantinvest.app.data.PickedFile
import com.vedantinvest.app.data.Task
import com.vedantinvest.app.data.TaskMember
import com.vedantinvest.app.data.TaskRepository
import com.vedantinvest.app.domain.TASK_PRIORITIES
import com.vedantinvest.app.domain.TASK_PRIORITY_LABELS
import com.vedantinvest.app.domain.TASK_STATUS_LABELS
import com.vedantinvest.app.domain.canCompleteTask
import com.vedantinvest.app.domain.canEditTaskMembers
import com.vedantinvest.app.domain.canManageTask
import com.vedantinvest.app.domain.describeHistory
import com.vedantinvest.app.domain.displayDay
import com.vedantinvest.app.domain.displayDayTime
import com.vedantinvest.app.domain.endOfDay
import com.vedantinvest.app.domain.formatDays
import com.vedantinvest.app.domain.iso
import com.vedantinvest.app.domain.isTaskOverdue
import com.vedantinvest.app.domain.isTaskParticipant
import com.vedantinvest.app.domain.parseDay
import com.vedantinvest.app.domain.taskQuoteTimes
import com.vedantinvest.app.domain.toDate
import com.vedantinvest.app.domain.toLocalDate
import com.vedantinvest.app.domain.today
import com.vedantinvest.app.ui.LocalAppState
import com.vedantinvest.app.ui.Routes
import com.vedantinvest.app.ui.SubScreen
import com.vedantinvest.app.ui.components.Badge
import com.vedantinvest.app.ui.components.ChoiceField
import com.vedantinvest.app.ui.components.ConfirmDialog
import com.vedantinvest.app.ui.components.DateField
import com.vedantinvest.app.ui.components.DetailRow
import com.vedantinvest.app.ui.components.TextPromptDialog
import androidx.compose.material.icons.outlined.Edit
import com.vedantinvest.app.ui.components.EmptyState
import com.vedantinvest.app.ui.components.Loading
import com.vedantinvest.app.ui.components.SectionCard
import com.vedantinvest.app.ui.components.Tone
import com.vedantinvest.app.ui.components.open
import com.vedantinvest.app.ui.components.rememberRunner

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun TaskDetailScreen(id: String, nav: NavHostController, modifier: Modifier) {
    val app = LocalAppState.current
    val user by app.user.collectAsStateWithLifecycle()
    val tasks by app.allTasks.collectAsStateWithLifecycle() // An upcoming repeat can still be opened
    val members by app.members.collectAsStateWithLifecycle()
    val task = tasks.items.firstOrNull { it.id == id }
    val runner = rememberRunner()
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var files by remember { mutableStateOf(listOf<PickedFile>()) }
    val messages by remember(id) { TaskRepository.listenMessages(id) }.collectAsState(initial = emptyList())

    // Seen: the unread badge clears when the chat is open
    LaunchedEffect(task?.messageCount, user?.userId) {
        val u = user ?: return@LaunchedEffect
        val t = task ?: return@LaunchedEffect
        if ((t.readCounts[u.userId] ?: 0) < t.messageCount) TaskRepository.markRead(t, u.userId)
    }

    val attach = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        val picked = uris.map { Files.describe(context, it) }
        val tooBig = picked.filter { it.size > MAX_ATTACHMENT_BYTES }
        if (tooBig.isNotEmpty()) runner.say("Files over 25 MB can't be attached: ${tooBig.joinToString { it.name }}")
        files = files + (picked - tooBig.toSet())
    }

    SubScreen(
        title = "Task",
        onBack = { nav.popBackStack() },
        modifier = modifier,
        actions = {
            if (task != null && user != null) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More actions") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (task.createdById == user!!.userId) {
                        DropdownMenuItem(
                            text = { Text(if (task.archived) "Restore from archive" else "Archive") },
                            leadingIcon = { Icon(if (task.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, null) },
                            onClick = {
                                menu = false
                                runner.run(if (task.archived) "Task restored" else "Task archived") { TaskRepository.setArchived(task, !task.archived, user!!) }
                            },
                        )
                    }
                    if (user!!.isAdmin) {
                        DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) }, onClick = {
                            menu = false
                            confirmDelete = true
                        })
                    }
                    DropdownMenuItem(text = { Text("History") }, onClick = {
                        menu = false
                        showHistory = !showHistory
                    })
                }
            }
        },
    ) { padding ->
        if (task == null) {
            if (tasks.loading) Loading(Modifier.padding(padding))
            else EmptyState("Task not found", "It may have been deleted, or you're not on it.", modifier = Modifier.padding(padding))
            return@SubScreen
        }
        val me = user ?: return@SubScreen
        val canManage = canManageTask(task, me)
        val canMembers = canEditTaskMembers(task, me)
        val canQuote = canMembers || isTaskParticipant(task, me.userId)
        val done = task.status == "completed"

        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    SectionCard {
                        Row(verticalAlignment = Alignment.Top) {
                            Text(task.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                            if (canManage) {
                                IconButton(onClick = { renaming = true }) { Icon(Icons.Outlined.Edit, "Rename task") }
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Badge(TASK_STATUS_LABELS[task.status].orEmpty(), if (done) Tone.Success else Tone.Info)
                            if (isTaskOverdue(task)) Badge("Overdue", Tone.Danger)
                            if (task.archived) Badge("Archived", Tone.Neutral)
                            if (task.recurrenceId != null) Badge("Repeats · ${task.recurrenceIndex ?: "?"} of ${task.recurrenceCount ?: "?"}", Tone.Accent)
                        }
                        task.recurrenceLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        task.description?.let { Text(it) }
                        val allowed = canCompleteTask(task, me)
                        Button(
                            onClick = {
                                runner.run(if (done) "Task reopened" else "Task completed") {
                                    TaskRepository.setStatus(task, if (done) "in_progress" else "completed", me)
                                }
                            },
                            enabled = allowed && !runner.busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (done) "Reopen task" else "Mark complete") }
                        if (!allowed) {
                            Text(
                                "Only ${task.createdByName} or an admin can ${if (done) "reopen" else "complete"} this task.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item {
                    SectionCard(title = "Details") {
                        if (canManage) {
                            ChoiceField("Assigned to", task.assigneeId, members.map { it.userId to it.displayName }, { newId ->
                                members.firstOrNull { it.userId == newId }?.takeIf { it.userId != task.assigneeId }?.let { assignee ->
                                    runner.run("Reassigned to ${assignee.displayName}") { TaskRepository.reassign(task, assignee, me) }
                                }
                            })
                            DateField("Deadline", task.deadline?.toLocalDate()?.iso().orEmpty(), { value ->
                                runner.run("Deadline changed") { TaskRepository.setDeadline(task, parseDay(value)?.endOfDay(), me) }
                            })
                            Text("Priority", style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TASK_PRIORITIES.forEach { p ->
                                    FilterChip(selected = task.priority == p, onClick = {
                                        if (p != task.priority) runner.run("Priority changed") { TaskRepository.setPriority(task, p, me) }
                                    }, label = { Text(TASK_PRIORITY_LABELS[p].orEmpty()) })
                                }
                            }
                        } else {
                            DetailRow("Assigned to", task.assigneeName)
                            DetailRow("Deadline", task.deadline?.displayDay() ?: "None")
                            DetailRow("Priority", TASK_PRIORITY_LABELS[task.priority])
                        }
                        DetailRow("Created by", "${task.createdByName} · ${task.createdAt.displayDay()}")
                        task.completedAt?.takeIf { done }?.let { DetailRow("Completed", it.displayDay()) }
                        task.relatedPolicyId?.let { pid ->
                            TextButton(onClick = { nav.navigate(Routes.policy(pid)) }) {
                                Text("Policy: ${task.relatedPolicyholderName.orEmpty()} ${task.relatedPolicyNumber.orEmpty()}")
                            }
                        }
                        task.relatedLeadId?.let { lid ->
                            TextButton(onClick = { nav.navigate(Routes.lead(lid)) }) { Text("Lead: ${task.relatedLeadName.orEmpty()}") }
                        }
                        task.relatedClientFolderId?.let { fid ->
                            TextButton(onClick = { nav.navigate(Routes.folder(fid)) }) {
                                Text(
                                    "Cross-sell${task.crossSellProduct?.let { " " + com.vedantinvest.app.domain.displayProductType(it) }.orEmpty()}: " +
                                        "open ${task.relatedClientFolderName.orEmpty()}'s folder",
                                )
                            }
                        }
                    }
                }
                item { QuotationCard(task, canQuote, runner.busy) { date -> runner.run(if (date == null) "Quotation date cleared" else "Quotation time recorded") { TaskRepository.setQuoted(task, date, me) } } }
                item {
                    SectionCard(title = "People") {
                        MemberChips("Participants", task.participants, if (canMembers) ({ picking = "participants" }) else null,
                            if (canMembers) { m -> updateMembers(runner, task, task.participants - m, task.observers, "removed ${m.name}", me) } else null)
                        MemberChips("Observers", task.observers, if (canMembers) ({ picking = "observers" }) else null,
                            if (canMembers) { m -> updateMembers(runner, task, task.participants, task.observers - m, "removed ${m.name}", me) } else null)
                    }
                }
                if (showHistory) {
                    item {
                        SectionCard(title = "History") {
                            task.history.sortedByDescending { it.at }.forEach { entry ->
                                Text("${entry.byName} ${describeHistory(entry.action, entry.text)}", style = MaterialTheme.typography.bodyMedium)
                                Text(entry.at.displayDayTime(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item { Text("Chat", style = MaterialTheme.typography.titleMedium) }
                if (messages.isEmpty()) item { Text("No messages yet", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(messages, key = { it.id }) { message ->
                    val mine = message.authorId == me.userId
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        Surface(
                            color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.widthIn(max = 320.dp),
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "${message.authorName} · ${message.createdAt.displayDayTime()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                message.text?.let { Text(it) }
                                message.attachments.forEach { file ->
                                    TextButton(onClick = { context.open(file.url) }) { Text("📎 ${file.name}") }
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider()
            if (files.isNotEmpty()) {
                FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    files.forEach { f -> TextButton(onClick = { files = files - f }) { Text("${f.name} ×") } }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { attach.launch(arrayOf("*/*")) }) { Icon(Icons.Outlined.AttachFile, "Attach files") }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Message") },
                    maxLines = 4,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    enabled = (draft.isNotBlank() || files.isNotEmpty()) && !runner.busy,
                    onClick = {
                        val text = draft
                        val sending = files
                        runner.run(null, "Couldn't send the message", onDone = {
                            draft = ""
                            files = emptyList()
                        }) { TaskRepository.sendMessage(context, task.id, text, sending, me) }
                    },
                ) { Icon(Icons.AutoMirrored.Outlined.Send, "Send") }
            }
        }

        if (renaming) {
            TextPromptDialog(
                title = "Rename task",
                label = "Task name",
                confirmLabel = "Save",
                initial = task.title,
                onDismiss = { renaming = false },
                onConfirm = { name ->
                    renaming = false
                    if (name.trim() != task.title) runner.run("Task renamed") { TaskRepository.rename(task, name, me) }
                },
            )
        }
        if (confirmDelete) {
            ConfirmDialog(
                "Delete this task?", "The task, its chat and its files are deleted for good.", "Delete",
                destructive = true,
                onDismiss = { confirmDelete = false },
                onConfirm = {
                    confirmDelete = false
                    runner.run("Task deleted", onDone = { nav.popBackStack() }) { TaskRepository.delete(task) }
                },
            )
        }
        picking?.let { which ->
            MemberPickerDialog(
                title = if (which == "participants") "Participants" else "Observers",
                members = members.filter { it.userId != task.assigneeId },
                selected = if (which == "participants") task.participants else task.observers,
                onDismiss = { picking = null },
            ) { chosen ->
                picking = null
                if (which == "participants") {
                    updateMembers(runner, task, chosen, task.observers.filter { o -> chosen.none { it.userId == o.userId } }, "changed the participants", me)
                } else {
                    updateMembers(runner, task, task.participants.filter { p -> chosen.none { it.userId == p.userId } }, chosen, "changed the observers", me)
                }
            }
        }
    }
}

private fun updateMembers(
    runner: com.vedantinvest.app.ui.components.Runner,
    task: Task,
    participants: List<TaskMember>,
    observers: List<TaskMember>,
    summary: String,
    me: com.vedantinvest.app.data.AppUser,
) = runner.run("Members updated") { TaskRepository.setMembers(task, participants, observers, summary, me) }

/** When the quotation was given (the button records now) and when it closed (task completed) */
@Composable
private fun QuotationCard(task: Task, canQuote: Boolean, busy: Boolean, onSet: (java.util.Date?) -> Unit) {
    SectionCard(title = "Quotation") {
        val quoted = task.quotedAt
        if (quoted == null) {
            if (canQuote) {
                OutlinedButton(onClick = { onSet(java.util.Date()) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Quotation given") }
                Text("Records the time now. The quotation closes when the task is completed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("Not given yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@SectionCard
        }
        val times = taskQuoteTimes(task, today())
        if (canQuote) {
            DateField("Quotation given on", quoted.toLocalDate().iso(), { value ->
                parseDay(value)?.let { day -> if (!day.isAfter(today())) onSet(day.toDate()) }
            }, clearable = false)
        } else {
            DetailRow("Given on", quoted.displayDay())
        }
        Text(
            if (times.quoteToCloseDays != null) "Closed ${task.completedAt?.displayDay().orEmpty()}, ${formatDays(times.quoteToCloseDays)} after the quote"
            else "Open for ${formatDays(times.openDays)}; closes when the task is completed",
            fontWeight = FontWeight.Medium,
        )
        if (canQuote) TextButton(onClick = { onSet(null) }, enabled = !busy) { Text("Clear quotation date") }
    }
}
