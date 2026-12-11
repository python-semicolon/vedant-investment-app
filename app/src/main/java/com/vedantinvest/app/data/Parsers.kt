package com.vedantinvest.app.data

import com.google.firebase.firestore.DocumentSnapshot
import java.util.Date

// Firestore documents to app records

fun DocumentSnapshot.toPolicy() = Policy(id, data.orEmpty())
fun DocumentSnapshot.toLapsedPolicy() = LapsedPolicy(id, data.orEmpty())
fun DocumentSnapshot.toDeletedPolicy() = DeletedPolicy(id, data.orEmpty())

@Suppress("UNCHECKED_CAST")
fun DocumentSnapshot.toActivityLog(): ActivityLog {
    val d = data.orEmpty()
    return ActivityLog(
        id = id,
        action = d["action"].asText(),
        entityType = d["entityType"].asText().ifBlank { "POLICY" },
        entityId = d["entityId"].asText(),
        entityName = d["entityName"].asText(),
        description = d["description"].asText(),
        timestamp = d["timestamp"].asDate() ?: Date(0),
        userDisplayName = d["userDisplayName"] as? String,
        oldData = d["oldData"] as? Map<String, Any?>,
        newData = d["newData"] as? Map<String, Any?>,
    )
}

fun DocumentSnapshot.toDeletionRequest(): DeletionRequest {
    val d = data.orEmpty()
    return DeletionRequest(
        id = id,
        policyId = d["policyId"].asText(),
        policyholderName = d["policyholderName"].asText(),
        policyNumber = d["policyNumber"].asText(),
        requestedBy = d["requestedBy"].asText(),
        requestedByName = d["requestedByName"].asText(),
        requestDate = d["requestDate"].asDate() ?: Date(0),
        status = d["status"].asText().ifBlank { "pending" },
        reviewedByName = d["reviewedByName"] as? String,
        reviewDate = d["reviewDate"].asDate(),
        reviewComments = d["reviewComments"] as? String,
        requestReason = d["requestReason"] as? String,
    )
}

fun DocumentSnapshot.toClientFolder(): ClientFolder {
    val d = data.orEmpty()
    return ClientFolder(
        id = id,
        name = d["name"].asText(),
        policyIds = d["policyIds"].asStringList(),
        documents = d["documents"].asMapList().map(StoredDocument::from),
        createdAt = d["createdAt"].asDate() ?: Date(0),
        updatedAt = d["updatedAt"].asDate() ?: Date(0),
        createdByName = d["createdByName"] as? String,
        shareToken = (d["shareToken"] as? String)?.takeIf { it.isNotBlank() },
        sharedAt = d["sharedAt"].asDate(),
        sharedByName = d["sharedByName"] as? String,
    )
}

private fun members(value: Any?) = value.asMapList().map { TaskMember(it["userId"].asText(), it["name"].asText()) }

fun DocumentSnapshot.toTask(): Task {
    val d = data.orEmpty()
    return Task(
        id = id,
        title = d["title"].asText(),
        description = (d["description"] as? String)?.takeIf { it.isNotBlank() },
        status = d["status"].asText().ifBlank { "pending" },
        priority = d["priority"].asText().ifBlank { "medium" },
        assigneeId = d["assigneeId"].asText(),
        assigneeName = d["assigneeName"].asText(),
        participants = members(d["participants"]),
        observers = members(d["observers"]),
        createdById = d["createdById"].asText(),
        createdByName = d["createdByName"].asText(),
        deadline = d["deadline"].asDate(),
        relatedPolicyId = d["relatedPolicyId"] as? String,
        relatedPolicyholderName = d["relatedPolicyholderName"] as? String,
        relatedPolicyNumber = d["relatedPolicyNumber"] as? String,
        relatedLeadId = d["relatedLeadId"] as? String,
        relatedLeadName = d["relatedLeadName"] as? String,
        createdAt = d["createdAt"].asDate() ?: Date(),
        updatedAt = d["updatedAt"].asDate() ?: Date(),
        completedAt = d["completedAt"].asDate(),
        archived = d["archived"].asBool(),
        quotedAt = d["quotedAt"].asDate(),
        history = d["history"].asMapList().map {
            TaskHistoryEntry(
                action = it["action"].asText(),
                byUserId = it["byUserId"].asText(),
                byName = it["byName"].asText(),
                at = it["at"].asDate() ?: Date(),
                text = it["text"] as? String,
            )
        },
        messageCount = d["messageCount"].asNumberOrNull()?.toInt() ?: 0,
        readCounts = (d["readCounts"] as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) -> (k as? String)?.let { key -> key to (v.asNumberOrNull()?.toInt() ?: 0) } }
            ?.toMap().orEmpty(),
        hasVisibleTo = d["visibleTo"] is List<*>,
        recurrenceId = (d["recurrenceId"] as? String)?.takeIf { it.isNotBlank() },
        recurrenceIndex = d["recurrenceIndex"].asNumberOrNull()?.toInt(),
        recurrenceCount = d["recurrenceCount"].asNumberOrNull()?.toInt(),
        recurrenceLabel = d["recurrenceLabel"] as? String,
        relatedClientFolderId = (d["relatedClientFolderId"] as? String)?.takeIf { it.isNotBlank() },
        relatedClientFolderName = d["relatedClientFolderName"] as? String,
        crossSellProduct = (d["crossSellProduct"] as? String)?.takeIf { it.isNotBlank() },
    )
}

fun DocumentSnapshot.toTaskMessage(): TaskMessage {
    val d = data.orEmpty()
    return TaskMessage(
        id = id,
        text = (d["text"] as? String)?.takeIf { it.isNotBlank() },
        attachments = d["attachments"].asMapList().map {
            TaskAttachment(
                name = it["name"].asText(),
                url = it["url"].asText(),
                path = it["path"].asText(),
                size = it["size"].asNumberOrNull()?.toLong() ?: 0,
                contentType = it["contentType"].asText(),
            )
        },
        authorId = d["authorId"].asText(),
        authorName = d["authorName"].asText(),
        createdAt = d["createdAt"].asDate() ?: Date(),
    )
}

private fun staffRef(value: Any?): StaffRef? {
    val map = value as? Map<*, *> ?: return null
    val userId = map["userId"] as? String ?: return null
    return StaffRef(userId, map["name"].asText())
}

fun DocumentSnapshot.toLead(): Lead {
    val d = data.orEmpty()
    fun opt(field: String) = (d[field] as? String)?.takeIf { it.isNotBlank() }
    return Lead(
        id = id,
        name = d["name"].asText(),
        phone = opt("phone"),
        email = opt("email"),
        interestedIn = opt("interestedIn"),
        expectedPremium = (d["expectedPremium"] as? Number)?.toDouble(),
        stage = d["stage"].asText().ifBlank { "new" },
        lostReason = opt("lostReason"),
        leadSource = opt("leadSource"),
        assignedTo = staffRef(d["assignedTo"]),
        nextFollowUpDate = opt("nextFollowUpDate"),
        notes = opt("notes"),
        lastInteractionAt = d["lastInteractionAt"].asDate(),
        lastInteractionSummary = opt("lastInteractionSummary"),
        convertedPolicyId = opt("convertedPolicyId"),
        convertedAt = d["convertedAt"].asDate(),
        quotedAt = d["quotedAt"].asDate(),
        closedAt = d["closedAt"].asDate(),
        createdAt = d["createdAt"].asDate() ?: Date(),
        updatedAt = d["updatedAt"].asDate() ?: Date(),
    )
}

fun DocumentSnapshot.toInteraction(): Interaction {
    val d = data.orEmpty()
    return Interaction(
        id = id,
        type = d["type"].asText().ifBlank { "note" },
        summary = d["summary"].asText(),
        outcome = (d["outcome"] as? String)?.takeIf { it.isNotBlank() },
        date = d["date"].asText(),
        by = staffRef(d["by"]) ?: StaffRef("", ""),
        createdAt = d["createdAt"].asDate() ?: Date(),
    )
}

fun DocumentSnapshot.toClientContact(): ClientContact {
    val d = data.orEmpty()
    return ClientContact(
        id = id,
        name = d["name"].asText(),
        contactDates = d["contactDates"].asStringList(),
        nextFollowUpDate = (d["nextFollowUpDate"] as? String)?.takeIf { it.isNotBlank() },
        lastInteractionAt = d["lastInteractionAt"].asDate(),
        lastInteractionSummary = (d["lastInteractionSummary"] as? String)?.takeIf { it.isNotBlank() },
    )
}
