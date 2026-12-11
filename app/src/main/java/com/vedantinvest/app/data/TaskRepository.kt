package com.vedantinvest.app.data

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import com.vedantinvest.app.domain.TASK_PRIORITY_LABELS
import com.vedantinvest.app.domain.display
import com.vedantinvest.app.domain.endOfDay
import com.vedantinvest.app.domain.taskVisibleTo
import com.vedantinvest.app.domain.toLocalDate
import com.vedantinvest.app.domain.visibleTo
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date

data class NewTask(
    val title: String,
    val description: String?,
    val assignee: AppUser,
    val participants: List<TaskMember>,
    val observers: List<TaskMember>,
    val deadline: Date?,
    val priority: String,
    val relatedPolicy: Policy? = null,
    val relatedLead: Lead? = null,
    // A cross-sell pitch to a client folder
    val relatedClientFolderId: String? = null,
    val relatedClientFolderName: String? = null,
    val crossSellProduct: String? = null,
)

/**
 * Tasks are private: only the creator, assignee, participants and observers see them (the
 * database rules enforce it too). Same records and history as the website's taskService.
 */
object TaskRepository {
    private val tasks get() = Firebase.firestore.collection("tasks")

    private fun historyEntry(action: String, actor: Actor, text: String? = null) = mapOf(
        "action" to action,
        "byUserId" to actor.userId,
        "byName" to actor.displayName,
        "at" to Timestamp.now(),
        "text" to text,
    ).withoutNulls()

    /**
     * The tasks this person can see, newest first. Tasks saved before visibleTo existed are
     * found by their creator and assignee, whose app adds visibleTo to them.
     */
    fun listen(userId: String): Flow<Result<List<Task>>> = callbackFlow {
        val queries = listOf(
            tasks.whereArrayContains("visibleTo", userId),
            tasks.whereEqualTo("createdById", userId),
            tasks.whereEqualTo("assigneeId", userId),
        )
        val results = arrayOfNulls<Map<String, Task>>(queries.size)
        val healed = mutableSetOf<String>()
        var failed = false
        val registrations = queries.mapIndexed { index, query ->
            query.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (!failed) {
                        failed = true
                        trySend(Result.failure(error))
                    }
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                val list = snapshot.documents.map { it.toTask() }
                results[index] = list.associateBy { it.id }
                list.filter { !it.hasVisibleTo && healed.add(it.id) }.forEach { task ->
                    tasks.document(task.id).update("visibleTo", task.visibleTo())
                }
                if (!failed && results.all { it != null }) {
                    val merged = results.flatMap { it!!.values }.associateBy { it.id }.values
                    trySend(Result.success(merged.sortedByDescending { it.createdAt }))
                }
            }
        }
        awaitClose { registrations.forEach { it.remove() } }
    }

    suspend fun create(input: NewTask, actor: Actor): String = tasks.add(newTaskDoc(input, actor)).await().id

    /**
     * A repeating task, as the website saves it: one task per date, each due at the end of its
     * day, written together and linked by recurrenceId. Returns how many were created.
     */
    suspend fun createRecurring(input: NewTask, dates: List<java.time.LocalDate>, label: String, actor: Actor): Int {
        val recurrenceId = tasks.document().id
        val batch = Firebase.firestore.batch()
        dates.forEachIndexed { i, date ->
            val doc = newTaskDoc(input.copy(deadline = date.endOfDay()), actor) + mapOf(
                "recurrenceId" to recurrenceId,
                "recurrenceIndex" to i + 1,
                "recurrenceCount" to dates.size,
                "recurrenceLabel" to label,
            )
            batch.set(tasks.document(), doc)
        }
        batch.commit().await()
        return dates.size
    }

    suspend fun rename(task: Task, title: String, actor: Actor) = update(
        task,
        mapOf("title" to title.trim()),
        historyEntry("renamed", actor, title.trim()),
    )

    private fun newTaskDoc(input: NewTask, actor: Actor): Map<String, Any> {
        val now = Timestamp.now()
        val data = mutableMapOf<String, Any?>(
            "title" to input.title.trim(),
            "status" to "in_progress", // Work starts as soon as the task is created
            "priority" to input.priority.ifBlank { "medium" },
            "assigneeId" to input.assignee.userId,
            "assigneeName" to input.assignee.displayName,
            "participants" to input.participants.map { it.toMap() },
            "observers" to input.observers.map { it.toMap() },
            "visibleTo" to taskVisibleTo(actor.userId, input.assignee.userId, input.participants.map { it.userId }, input.observers.map { it.userId }),
            "createdById" to actor.userId,
            "createdByName" to actor.displayName,
            "createdAt" to now,
            "updatedAt" to now,
            "history" to listOf(historyEntry("created", actor)),
            "description" to input.description?.trim()?.takeIf { it.isNotEmpty() },
            "deadline" to input.deadline?.let { Timestamp(it) },
            "relatedPolicyId" to input.relatedPolicy?.id,
            "relatedPolicyholderName" to input.relatedPolicy?.policyholderName?.takeIf { it.isNotBlank() },
            "relatedPolicyNumber" to input.relatedPolicy?.policyNumber?.takeIf { it.isNotBlank() },
            "relatedLeadId" to input.relatedLead?.id,
            "relatedLeadName" to input.relatedLead?.name?.takeIf { it.isNotBlank() },
            "relatedClientFolderId" to input.relatedClientFolderId,
            "relatedClientFolderName" to input.relatedClientFolderName?.takeIf { it.isNotBlank() },
            "crossSellProduct" to input.crossSellProduct,
        )
        return data.withoutNulls()
    }

    private suspend fun update(task: Task, fields: Map<String, Any?>, history: Map<String, Any>) {
        tasks.document(task.id).update(
            fields + mapOf("updatedAt" to Timestamp.now(), "history" to FieldValue.arrayUnion(history)),
        ).await()
    }

    suspend fun setStatus(task: Task, status: String, actor: Actor) {
        val action = when {
            status == "completed" -> "completed"
            status == "in_progress" && task.status == "pending" -> "started"
            else -> "reopened"
        }
        update(
            task,
            mapOf("status" to status, "completedAt" to if (status == "completed") Timestamp.now() else null),
            historyEntry(action, actor),
        )
    }

    suspend fun reassign(task: Task, assignee: AppUser, actor: Actor) = update(
        task,
        mapOf(
            "assigneeId" to assignee.userId,
            "assigneeName" to assignee.displayName,
            "visibleTo" to task.copy(assigneeId = assignee.userId).visibleTo(),
        ),
        historyEntry("reassigned", actor, assignee.displayName),
    )

    suspend fun setDeadline(task: Task, deadline: Date?, actor: Actor) = update(
        task,
        mapOf("deadline" to deadline?.let { Timestamp(it) }),
        historyEntry("deadline_changed", actor, deadline?.toLocalDate()?.display()),
    )

    suspend fun setPriority(task: Task, priority: String, actor: Actor) = update(
        task,
        mapOf("priority" to priority),
        historyEntry("priority_changed", actor, TASK_PRIORITY_LABELS[priority]),
    )

    suspend fun setMembers(task: Task, participants: List<TaskMember>, observers: List<TaskMember>, summary: String, actor: Actor) = update(
        task,
        mapOf(
            "participants" to participants.map { it.toMap() },
            "observers" to observers.map { it.toMap() },
            "visibleTo" to task.copy(participants = participants, observers = observers).visibleTo(),
        ),
        historyEntry("members_changed", actor, summary),
    )

    /** When the quotation was given (null clears it); the task closes when completed */
    suspend fun setQuoted(task: Task, quotedAt: Date?, actor: Actor) = update(
        task,
        mapOf("quotedAt" to quotedAt?.let { Timestamp(it) }),
        if (quotedAt != null) historyEntry("quoted", actor, quotedAt.toLocalDate().display()) else historyEntry("unquoted", actor),
    )

    suspend fun setArchived(task: Task, archived: Boolean, actor: Actor) = update(
        task,
        mapOf("archived" to archived, "archivedAt" to if (archived) Timestamp.now() else null),
        historyEntry(if (archived) "archived" else "unarchived", actor),
    )

    private fun messages(taskId: String) = tasks.document(taskId).collection("messages")

    fun listenMessages(taskId: String): Flow<List<TaskMessage>> = callbackFlow {
        val registration = messages(taskId).orderBy("createdAt", Query.Direction.ASCENDING).addSnapshotListener { snapshot, _ ->
            if (snapshot != null) trySend(snapshot.documents.map { it.toTaskMessage() })
        }
        awaitClose { registration.remove() }
    }

    suspend fun sendMessage(context: Context, taskId: String, text: String, files: List<PickedFile>, actor: Actor) {
        val attachments = files.map { Files.uploadTaskAttachment(context, it, taskId) }
        val message = mapOf(
            "attachments" to attachments.map {
                mapOf("name" to it.name, "url" to it.url, "path" to it.path, "size" to it.size, "contentType" to it.contentType)
            },
            "authorId" to actor.userId,
            "authorName" to actor.displayName,
            "createdAt" to Timestamp.now(),
            "text" to text.trim().takeIf { it.isNotEmpty() },
        ).withoutNulls()
        messages(taskId).add(message).await()
        // Count the message for unread badges; the sender has already read it
        tasks.document(taskId).update(
            FieldPath.of("updatedAt"), Timestamp.now(),
            FieldPath.of("messageCount"), FieldValue.increment(1),
            FieldPath.of("readCounts", actor.userId), FieldValue.increment(1),
        ).await()
    }

    suspend fun markRead(task: Task, userId: String) {
        runCatching { tasks.document(task.id).update(FieldPath.of("readCounts", userId), task.messageCount).await() }
    }

    /** Admin only: the task with its chat messages and uploaded files */
    suspend fun delete(task: Task) {
        val list = messages(task.id).get().await().documents
        list.forEach { message ->
            message.toTaskMessage().attachments.forEach { Files.delete(it.path) }
            message.reference.delete().await()
        }
        tasks.document(task.id).delete().await()
    }
}

object UserRepository {
    private var cache: List<AppUser>? = null

    /** Active staff, A-Z, for assigning tasks and leads */
    suspend fun activeUsers(): List<AppUser> {
        cache?.let { return it }
        val users = Firebase.firestore.collection("users").get().await().documents
            .map { AuthRepository.userFrom(it.data.orEmpty()) }
            .filter { it.isActive }
            .sortedBy { it.displayName.lowercase() }
        if (users.isNotEmpty()) cache = users
        return users
    }

    fun clear() {
        cache = null
    }
}
