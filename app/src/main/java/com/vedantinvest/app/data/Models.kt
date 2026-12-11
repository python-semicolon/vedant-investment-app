package com.vedantinvest.app.data

import java.util.Date

// The same records the website keeps (src/types/index.ts in the web repository).

/** A staff account (users/{userId}) */
data class AppUser(
    val userId: String,
    val displayName: String,
    val email: String,
    val role: String,
    val isActive: Boolean,
) {
    val isAdmin: Boolean get() = role == "admin"
}

/** A claim or policy document saved in Storage */
data class StoredDocument(
    val fileName: String,
    val fileId: String, // Storage path
    val downloadURL: String,
    val fileType: String,
    val fileSize: Long,
    val uploadedAt: Date?,
    val uploadedByName: String? = null,
) {
    companion object {
        fun from(map: Map<String, Any?>) = StoredDocument(
            fileName = map["fileName"].asText(),
            fileId = map["fileId"].asText(),
            downloadURL = map["downloadURL"].asText(),
            fileType = map["fileType"].asText(),
            fileSize = map["fileSize"].asNumberOrNull()?.toLong() ?: 0,
            uploadedAt = map["uploadedAt"].asDate(),
            uploadedByName = map["uploadedByName"] as? String,
        )
    }
}

/**
 * A policy, kept as the stored fields so nothing the website saves is lost when the app moves
 * a policy between collections (lapsed, deleted, restored). Typed getters read the fields.
 */
open class Policy(val id: String, val data: Map<String, Any?>) {
    fun text(field: String) = data[field].asText()

    val policyholderName get() = text("policyholderName")
    val policyType get() = text("policyType")
    val insuranceCompany get() = text("insuranceCompany")
    val policyNumber get() = text("policyNumber")
    val startDate get() = text("startDate")
    val expiryDate get() = text("expiryDate")
    val premiumAmount get() = data["premiumAmount"].asNumberOrNull() ?: 0.0
    val pdfLink get() = text("pdfLink")
    val pdfFileName get() = text("pdfFileName")
    val driveFileUrl get() = text("driveFileUrl")
    val documentsFolderLink get() = text("documentsFolderLink")
    val businessType get() = text("businessType")
    val entryBy get() = text("entryBy")
    val checkedBy get() = text("checkedBy")
    val leadSource get() = text("leadSource")
    val contactNo get() = text("contactNo")
    val emailId get() = text("emailId")
    val registrationNo get() = text("registrationNo")
    val engineNo get() = text("engineNo")
    val chasisNo get() = text("chasisNo")
    val hp get() = text("hp")
    val riskLocationAddress get() = text("riskLocationAddress")
    val idv get() = text("idv")
    val netPremium get() = text("netPremium")
    val gst get() = text("gst")
    val totalPremium get() = text("totalPremium")
    val commissionPercent get() = text("commissionPercent")
    val commissionAmount get() = text("commissionAmount")
    val remark get() = text("remark")
    val productType get() = text("productType")
    val referenceFromName get() = text("referenceFromName")
    val isOneTimePolicy get() = data["isOneTimePolicy"].asBool()
    val ncbPercentage get() = text("ncbPercentage")
    val isRenewed get() = data["isRenewed"].asBool()
    val renewedForExpiry get() = text("renewedForExpiry")
    val renewedFromPolicyId get() = text("renewedFromPolicyId")
    val isOthersPolicy get() = data["isOthersPolicy"].asBool()
    val lastClaimDate get() = text("lastClaimDate")
    val lastClaimAmount get() = text("lastClaimAmount")
    val hasClaimLastYear get() = data["hasClaimLastYear"].asBool()
    val claimStatus get() = text("claimStatus").ifBlank { "none" }
    val hasClaimSettled get() = data["hasClaimSettled"].asBool()
    val settledAmount get() = text("settledAmount")
    val settlementDate get() = text("settlementDate")
    val claimDocuments get() = data["claimDocuments"].asMapList().map(StoredDocument::from)
    val notes get() = text("notes")
    val fromLeadId get() = text("fromLeadId")
    val createdAt: Date get() = data["createdAt"].asDate() ?: Date(0)
    val updatedAt: Date get() = data["updatedAt"].asDate() ?: Date(0)

    /** The policy document to open: the uploaded PDF, else the Google Drive file */
    val documentUrl get() = pdfLink.ifBlank { driveFileUrl }

    /** Uploaded documents folder (older policies) */
    val folderFiles: List<StoredDocument>
        get() = ((data["documentsFolder"] as? Map<*, *>)?.get("files")).asMapList().map(StoredDocument::from)
}

class LapsedPolicy(id: String, data: Map<String, Any?>) : Policy(id, data) {
    val lapsedAt: Date get() = data["lapsedAt"].asDate() ?: Date(0)
    val lapsedReason get() = text("lapsedReason")
}

class DeletedPolicy(id: String, data: Map<String, Any?>) : Policy(id, data) {
    val deletedAt: Date get() = data["deletedAt"].asDate() ?: Date(0)
    val deletedByName get() = text("deletedByDisplayName")
}

data class ActivityLog(
    val id: String,
    val action: String,
    val entityType: String,
    val entityId: String,
    val entityName: String,
    val description: String,
    val timestamp: Date,
    val userDisplayName: String?,
    val oldData: Map<String, Any?>?,
    val newData: Map<String, Any?>?,
)

data class DeletionRequest(
    val id: String,
    val policyId: String,
    val policyholderName: String,
    val policyNumber: String,
    val requestedBy: String,
    val requestedByName: String,
    val requestDate: Date,
    val status: String,
    val reviewedByName: String?,
    val reviewDate: Date?,
    val reviewComments: String?,
    val requestReason: String?,
)

data class ClientFolder(
    val id: String,
    val name: String,
    val policyIds: List<String>,
    val documents: List<StoredDocument>,
    val createdAt: Date,
    val updatedAt: Date,
    val createdByName: String?,
    val shareToken: String?,
    val sharedAt: Date?,
    val sharedByName: String?,
)

// Tasks

data class TaskMember(val userId: String, val name: String) {
    fun toMap() = mapOf("userId" to userId, "name" to name)
}

data class TaskHistoryEntry(
    val action: String,
    val byUserId: String,
    val byName: String,
    val at: Date,
    val text: String?,
)

data class Task(
    val id: String,
    val title: String,
    val description: String?,
    val status: String, // pending | in_progress | completed
    val priority: String, // high | medium | low
    val assigneeId: String,
    val assigneeName: String,
    val participants: List<TaskMember>,
    val observers: List<TaskMember>,
    val createdById: String,
    val createdByName: String,
    val deadline: Date?,
    val relatedPolicyId: String?,
    val relatedPolicyholderName: String?,
    val relatedPolicyNumber: String?,
    val relatedLeadId: String?,
    val relatedLeadName: String?,
    val createdAt: Date,
    val updatedAt: Date,
    val completedAt: Date?,
    val archived: Boolean,
    val quotedAt: Date?,
    val history: List<TaskHistoryEntry>,
    val messageCount: Int,
    val readCounts: Map<String, Int>,
    val hasVisibleTo: Boolean,
    // A recurring task is saved as one task per date, linked by recurrenceId (set on the website)
    val recurrenceId: String? = null,
    val recurrenceIndex: Int? = null,
    val recurrenceCount: Int? = null,
    val recurrenceLabel: String? = null,
    // A cross-sell pitch of a product to a client folder (Client Folders)
    val relatedClientFolderId: String? = null,
    val relatedClientFolderName: String? = null,
    val crossSellProduct: String? = null, // Canonical code, e.g. MARINE
)

data class TaskAttachment(
    val name: String,
    val url: String,
    val path: String,
    val size: Long,
    val contentType: String,
)

data class TaskMessage(
    val id: String,
    val text: String?,
    val attachments: List<TaskAttachment>,
    val authorId: String,
    val authorName: String,
    val createdAt: Date,
)

// CRM

data class StaffRef(val userId: String, val name: String) {
    fun toMap() = mapOf("userId" to userId, "name" to name)
}

data class Lead(
    val id: String,
    val name: String,
    val phone: String?,
    val email: String?,
    val interestedIn: String?,
    val expectedPremium: Double?,
    val stage: String,
    val lostReason: String?,
    val leadSource: String?,
    val assignedTo: StaffRef?,
    val nextFollowUpDate: String?,
    val notes: String?,
    val lastInteractionAt: Date?,
    val lastInteractionSummary: String?,
    val convertedPolicyId: String?,
    val convertedAt: Date?,
    val quotedAt: Date?,
    val closedAt: Date?,
    val createdAt: Date,
    val updatedAt: Date,
)

data class Interaction(
    val id: String,
    val type: String, // call | whatsapp | email | meeting | note
    val summary: String,
    val outcome: String?,
    val date: String, // yyyy-MM-dd
    val by: StaffRef,
    val createdAt: Date,
)

/**
 * Staying in touch with an existing client (Stay in Touch): clientContacts/{clientKey}, with
 * their calls and notes in clientContacts/{clientKey}/interactions. Same record as the website.
 */
data class ClientContact(
    val id: String, // The client key
    val name: String,
    val contactDates: List<String>, // yyyy-MM-dd of every call, message or meeting (not notes)
    val nextFollowUpDate: String?, // A reminder set by hand; otherwise worked out from the last contact
    val lastInteractionAt: Date?,
    val lastInteractionSummary: String?,
)
