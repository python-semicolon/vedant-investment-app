package com.vedantinvest.app.domain

import com.vedantinvest.app.data.AppUser
import com.vedantinvest.app.data.Task
import java.time.LocalDate
import java.util.Date

// Ported from the website's src/services/taskService.ts helpers

val TASK_STATUS_LABELS = mapOf("pending" to "Pending", "in_progress" to "In progress", "completed" to "Completed")
val TASK_PRIORITY_LABELS = mapOf("high" to "High", "medium" to "Medium", "low" to "Low")
val TASK_PRIORITIES = listOf("high", "medium", "low")

/**
 * Who can see a task: its creator, assignee, participants and observers; nobody else, admins
 * included. Saved on the task as visibleTo, which the database rules check.
 */
fun taskVisibleTo(createdById: String, assigneeId: String, participantIds: List<String>, observerIds: List<String>): List<String> =
    (listOf(createdById, assigneeId) + participantIds + observerIds).filter { it.isNotBlank() }.distinct()

fun Task.visibleTo() = taskVisibleTo(createdById, assigneeId, participants.map { it.userId }, observers.map { it.userId })

fun isTaskParticipant(task: Task, userId: String?) = userId != null && task.participants.any { it.userId == userId }
fun isTaskObserver(task: Task, userId: String?) = userId != null && task.observers.any { it.userId == userId }
fun isTaskMember(task: Task, userId: String?) = userId != null &&
    (task.createdById == userId || task.assigneeId == userId || isTaskParticipant(task, userId) || isTaskObserver(task, userId))

/** Chat messages a task member hasn't seen yet; archived tasks don't count */
fun unreadMessageCount(task: Task, userId: String?): Int =
    if (userId == null || task.archived || !isTaskMember(task, userId)) 0
    else maxOf(0, task.messageCount - (task.readCounts[userId] ?: 0))

/** Only the creator or an admin can complete or reopen a task */
fun canCompleteTask(task: Task, user: AppUser?) = user != null && (user.isAdmin || task.createdById == user.userId)

/** The creator and admins manage a task; the assignee can also change its members */
fun canManageTask(task: Task, user: AppUser?) = user != null && (user.isAdmin || task.createdById == user.userId)
fun canEditTaskMembers(task: Task, user: AppUser?) = canManageTask(task, user) || user?.userId == task.assigneeId

/** A recurring task shows up this many days before its date, as on the website */
const val REPEAT_SHOWS_DAYS_BEFORE = 3

/** A repeat more than 3 days away waits under "Upcoming repeats" so a long series doesn't fill the list */
fun isUpcomingRepeat(task: Task, today: LocalDate = today()) =
    task.recurrenceId != null && !task.archived && task.status != "completed" && task.deadline != null &&
        daysBetween(today, task.deadline.toLocalDate()) > REPEAT_SHOWS_DAYS_BEFORE

fun isTaskOverdue(task: Task, now: Date = Date()) =
    task.status != "completed" && !task.archived && task.deadline != null && task.deadline.before(now)

private val PRIORITY_RANK = mapOf("high" to 0, "medium" to 1, "low" to 2)

/** Open first; then overdue, then by deadline (none last), then priority, newest first */
val taskOrder: Comparator<Task> = compareBy<Task> { if (it.status == "completed") 1 else 0 }
    .thenBy { if (isTaskOverdue(it)) 0 else 1 }
    .thenBy { it.deadline?.time ?: Long.MAX_VALUE }
    .thenBy { PRIORITY_RANK[it.priority] ?: 1 }
    .thenByDescending { it.createdAt.time }

/** Higher priority first; tasks without a priority count as medium (the website's compareTaskPriority) */
val taskPriorityOrder: Comparator<Task> = compareBy { PRIORITY_RANK[it.priority] ?: 1 }

/** How a task list can be ordered, as on the website's Tasks page (TASK_SORT_LABELS) */
enum class TaskSort(val label: String) {
    DeadlineSoonest("Deadline: soonest first"),
    Priority("Priority: high first"),
    DeadlineLatest("Deadline: latest first"),
    Newest("Newest created"),
    Oldest("Oldest created"),
}

/**
 * The website's compareTasks: tasks without a deadline go last when sorting by deadline, and
 * priority breaks ties. Within a priority, newest first.
 */
fun taskComparator(sort: TaskSort): Comparator<Task> = when (sort) {
    TaskSort.Priority -> taskPriorityOrder.thenByDescending { it.createdAt.time }
    TaskSort.Newest -> compareByDescending { it.createdAt.time }
    TaskSort.Oldest -> compareBy { it.createdAt.time }
    TaskSort.DeadlineSoonest -> compareBy<Task> { it.deadline == null }.thenBy { it.deadline?.time ?: 0L }
        .then(taskPriorityOrder).thenByDescending { it.createdAt.time }
    TaskSort.DeadlineLatest -> compareBy<Task> { it.deadline == null }.thenByDescending { it.deadline?.time ?: 0L }
        .then(taskPriorityOrder).thenByDescending { it.createdAt.time }
}

/** One person's row in the Team performance view (admins), as on the website's Tasks page */
data class TeamStats(
    val userId: String,
    val name: String,
    val total: Int,
    val open: Int,
    val completed: Int,
    val completedThisMonth: Int,
    val completedLate: Int,
    val overdue: Int,
    val quotes: Int,
    val avgQuoteToCloseDays: Double?,
)

fun teamStats(tasks: List<Task>, members: List<AppUser>, today: LocalDate = today()): List<TeamStats> {
    val monthStart = today.withDayOfMonth(1)
    val ids = (members.map { it.userId } + tasks.map { it.assigneeId }).filter { it.isNotBlank() }.distinct()
    return ids.map { id ->
        val mine = tasks.filter { it.assigneeId == id }
        val completed = mine.filter { it.status == "completed" }
        TeamStats(
            userId = id,
            name = members.firstOrNull { it.userId == id }?.displayName ?: mine.firstOrNull()?.assigneeName ?: id,
            total = mine.size,
            open = mine.count { it.status != "completed" && !it.archived },
            completed = completed.size,
            completedThisMonth = completed.count { t -> t.completedAt?.let { !it.toLocalDate().isBefore(monthStart) } == true },
            completedLate = completed.count { t -> t.deadline != null && t.completedAt != null && t.completedAt.after(t.deadline) },
            overdue = mine.count { isTaskOverdue(it) },
            quotes = mine.count { it.quotedAt != null },
            avgQuoteToCloseDays = averageDays(mine.map { taskQuoteTimes(it, today).quoteToCloseDays }),
        )
    }.sortedWith(compareByDescending<TeamStats> { it.completed }.thenBy { it.name.lowercase() })
}

data class TaskQuoteTimes(val quoteToCloseDays: Long?, val openDays: Long?)

/** A task's quotation is given with "Quotation given" and closes when the task is completed */
fun taskQuoteTimes(task: Task, today: LocalDate): TaskQuoteTimes {
    val quoted = task.quotedAt ?: return TaskQuoteTimes(null, null)
    val closed = task.completedAt.takeIf { task.status == "completed" }
    return if (closed != null) {
        TaskQuoteTimes(maxOf(0, daysBetween(quoted.toLocalDate(), closed.toLocalDate())), null)
    } else {
        TaskQuoteTimes(null, maxOf(0, daysBetween(quoted.toLocalDate(), today)))
    }
}

fun describeHistory(action: String, text: String?): String = when (action) {
    "created" -> "created the task"
    "started" -> "started work"
    "completed" -> "completed the task"
    "reopened" -> "reopened the task"
    "reassigned" -> "reassigned it to ${text.orEmpty()}"
    "commented" -> "commented"
    "members_changed" -> text?.takeIf { it.isNotBlank() } ?: "changed the members"
    "archived" -> "archived the task"
    "unarchived" -> "restored the task from the archive"
    "deadline_changed" -> if (text.isNullOrBlank()) "removed the deadline" else "changed the deadline to $text"
    "priority_changed" -> "changed the priority to ${text.orEmpty()}"
    "quoted" -> "marked the quotation given on ${text.orEmpty()}"
    "unquoted" -> "cleared the quotation date"
    "renamed" -> "renamed the task to \"${text.orEmpty()}\""
    else -> action
}

/**
 * How the Reminders lists can be ordered, like Tasks. The deadline is each list's own date:
 * a renewal's expiry, a lead's follow-up, a task's deadline, a client's next call.
 */
enum class ReminderSort(val label: String) {
    DeadlineSoonest("Deadline: soonest first"),
    DeadlineLatest("Deadline: latest first"),
    NameAZ("Name: A to Z"),
    Newest("Newest added"),
}

/** Orders any reminder list; items without a date go last when sorting by deadline */
fun <T> reminderComparator(sort: ReminderSort, deadline: (T) -> LocalDate?, name: (T) -> String, added: (T) -> Long): Comparator<T> {
    val byName = compareBy<T> { name(it).trim().lowercase() }
    return when (sort) {
        ReminderSort.DeadlineSoonest -> compareBy<T> { deadline(it) == null }.thenBy { deadline(it) ?: LocalDate.MAX }.then(byName)
        ReminderSort.DeadlineLatest -> compareBy<T> { deadline(it) == null }.thenByDescending { deadline(it) ?: LocalDate.MIN }.then(byName)
        ReminderSort.NameAZ -> byName.thenBy { deadline(it) ?: LocalDate.MAX }
        ReminderSort.Newest -> compareByDescending<T> { added(it) }.then(byName)
    }
}
