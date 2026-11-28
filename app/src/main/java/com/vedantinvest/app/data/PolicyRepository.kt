package com.vedantinvest.app.data

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** A change made by someone; activity logs and task history name them */
typealias Actor = AppUser

private val db get() = Firebase.firestore

/** Activity log entries (activityLogs), the audit trail shared with the website */
object ActivityLogs {
    fun entry(
        action: String,
        entityType: String,
        entityId: String,
        entityName: String,
        description: String,
        actor: Actor?,
        oldData: Map<String, Any?>? = null,
        newData: Map<String, Any?>? = null,
    ): Map<String, Any> = mapOf(
        "action" to action,
        "entityType" to entityType,
        "entityId" to entityId,
        "entityName" to entityName,
        "description" to description,
        "timestamp" to Timestamp.now(),
        "userId" to actor?.userId,
        "userDisplayName" to actor?.displayName,
        "oldData" to oldData?.withoutNulls(),
        "newData" to newData?.withoutNulls(),
    ).withoutNulls()

    /** Never stops the change it records from going through */
    suspend fun add(
        action: String,
        entityId: String,
        entityName: String,
        description: String,
        actor: Actor?,
        oldData: Map<String, Any?>? = null,
        newData: Map<String, Any?>? = null,
        entityType: String = "POLICY",
    ) {
        runCatching {
            db.collection("activityLogs").add(entry(action, entityType, entityId, entityName, description, actor, oldData, newData)).await()
        }
    }

    suspend fun latest(limit: Long = 100): List<ActivityLog> =
        db.collection("activityLogs").orderBy("timestamp", Query.Direction.DESCENDING).limit(limit).get().await()
            .documents.map { it.toActivityLog() }
}

private fun by(actor: Actor?) = actor?.let { " by ${it.displayName}" }.orEmpty()

/** Policies, lapsed policies, deleted policies and deletion requests */
object PolicyRepository {
    private val policies get() = db.collection("policies")
    private val lapsed get() = db.collection("lapsedPolicies")
    private val deleted get() = db.collection("deletedPolicies")
    private val requests get() = db.collection("policyDeletionRequests")

    fun listen(): Flow<Result<List<Policy>>> = callbackFlow {
        val registration = policies.orderBy("createdAt", Query.Direction.DESCENDING).addSnapshotListener { snapshot, error ->
            if (error != null) trySend(Result.failure(error))
            else if (snapshot != null) trySend(Result.success(snapshot.documents.map { it.toPolicy() }))
        }
        awaitClose { registration.remove() }
    }

    suspend fun get(id: String): Policy? = policies.document(id).get().await().takeIf { it.exists() }?.toPolicy()

    /** Saves a new policy; blank values are left out, as on the website. Returns its id. */
    suspend fun add(fields: Map<String, Any?>, actor: Actor?): String {
        val now = Timestamp.now()
        val clean = fields.filterValues { it != null }
        val data = clean + mapOf(
            "createdAt" to now,
            "updatedAt" to now,
            "businessType" to (clean["businessType"] as? String)?.takeIf { it.isNotBlank() }.orEmpty().ifBlank { "New" },
        )
        val ref = policies.add(data).await()
        val name = clean["policyholderName"].asText()
        ActivityLogs.add("CREATE", ref.id, name, "New policy created for $name${by(actor)}", actor, newData = clean)
        return ref.id
    }

    /**
     * Changes fields on a policy. A null value removes the field; other values are saved as
     * given (the website keeps amounts as text).
     */
    suspend fun update(policy: Policy, updates: Map<String, Any?>, actor: Actor?) {
        val data = updates.mapValues { (_, value) -> value ?: FieldValue.delete() } + ("updatedAt" to Timestamp.now())
        policies.document(policy.id).update(data).await()
        if (SharedFolders.changesOverview(updates.keys)) SharedFolders.policiesChanged(listOf(policy.id))
        val name = (updates["policyholderName"] as? String)?.takeIf { it.isNotBlank() } ?: policy.policyholderName.ifBlank { "Unknown" }
        ActivityLogs.add(
            "UPDATE", policy.id, name, "Policy updated for $name${by(actor)}", actor,
            oldData = updates.keys.associateWith { policy.data[it] },
            newData = updates,
        )
    }

    /** Moves the policy to Restore (deletedPolicies), from where it can be brought back */
    suspend fun delete(id: String, actor: Actor?) {
        val snapshot = policies.document(id).get().await()
        if (!snapshot.exists()) throw IllegalStateException("Policy not found")
        val data = snapshot.data.orEmpty()
        val batch = db.batch()
        batch.set(
            deleted.document(id),
            (data + mapOf(
                "deletedAt" to Timestamp.now(),
                "deletedBy" to actor?.userId,
                "deletedByDisplayName" to actor?.displayName,
            )).withoutNulls(),
        )
        batch.delete(policies.document(id))
        batch.commit().await()
        SharedFolders.policiesChanged(listOf(id))
        val name = data["policyholderName"].asText()
        ActivityLogs.add("DELETE", id, name, "Policy deleted for $name${by(actor)}", actor, oldData = data)
    }

    /** Mark as Lapsed (Reminders): kept under Lapsed with the reason, and taken out of policies */
    suspend fun markLapsed(policy: Policy, reason: String, actor: Actor?) {
        val fresh = policies.document(policy.id).get().await().data ?: policy.data
        lapsed.document(policy.id).set(
            (fresh + mapOf("lapsedAt" to Timestamp.now(), "lapsedReason" to reason)).withoutNulls(),
        ).await()
        delete(policy.id, actor)
    }

    fun listenLapsed(): Flow<Result<List<LapsedPolicy>>> = callbackFlow {
        val registration = lapsed.orderBy("lapsedAt", Query.Direction.DESCENDING).addSnapshotListener { snapshot, error ->
            if (error != null) trySend(Result.failure(error))
            else if (snapshot != null) trySend(Result.success(snapshot.documents.map { it.toLapsedPolicy() }))
        }
        awaitClose { registration.remove() }
    }

    /** Fields on a lapsed policy, such as its commission details from the Commission page */
    suspend fun updateLapsed(id: String, updates: Map<String, Any?>) {
        lapsed.document(id).update(updates.mapValues { (_, value) -> value ?: FieldValue.delete() } + ("updatedAt" to Timestamp.now())).await()
    }

    /** Back to active policies with every field it had; only the lapse details are dropped */
    suspend fun restoreLapsed(policy: LapsedPolicy) {
        val data = policy.data - setOf("lapsedAt", "lapsedReason", "daysRemaining", "newerPolicyExpiry")
        val restored = data + mapOf(
            "claimStatus" to (data["claimStatus"] as? String)?.takeIf { it.isNotBlank() }.orEmpty().ifBlank { "none" },
            "updatedAt" to Timestamp.now(),
        )
        policies.document(policy.id).set(restored.withoutNulls()).await()
        lapsed.document(policy.id).delete().await()
        SharedFolders.policiesChanged(listOf(policy.id))
    }

    suspend fun deletedPolicies(): List<DeletedPolicy> =
        deleted.orderBy("deletedAt", Query.Direction.DESCENDING).get().await().documents.map { it.toDeletedPolicy() }

    suspend fun restoreDeleted(policy: DeletedPolicy, actor: Actor?) {
        val data = policy.data - setOf("deletedAt", "deletedBy", "deletedByDisplayName")
        val batch = db.batch()
        batch.set(policies.document(policy.id), (data + ("updatedAt" to Timestamp.now())).withoutNulls())
        batch.delete(deleted.document(policy.id))
        batch.commit().await()
        SharedFolders.policiesChanged(listOf(policy.id))
        ActivityLogs.add("RESTORE", policy.id, policy.policyholderName, "Policy restored for ${policy.policyholderName}${by(actor)}", actor)
    }

    /** Admin only: gone for good */
    suspend fun deletePermanently(policyId: String, policyholderName: String, actor: Actor) {
        require(actor.isAdmin) { "Only administrators can permanently delete policies" }
        deleted.document(policyId).delete().await()
        ActivityLogs.add("PERMANENT_DELETE", policyId, policyholderName, "Policy permanently deleted for $policyholderName${by(actor)}", actor)
    }

    /** Admins see every request; staff see their own */
    suspend fun deletionRequests(user: AppUser): List<DeletionRequest> {
        val query = if (user.isAdmin) requests.orderBy("requestDate", Query.Direction.DESCENDING)
        else requests.whereEqualTo("requestedBy", user.userId).orderBy("requestDate", Query.Direction.DESCENDING)
        return query.get().await().documents.map { it.toDeletionRequest() }
    }

    suspend fun reviewRequest(request: DeletionRequest, approve: Boolean, comments: String, admin: Actor) {
        requests.document(request.id).update(
            mapOf(
                "status" to if (approve) "approved" else "rejected",
                "reviewedBy" to admin.userId,
                "reviewedByName" to admin.displayName,
                "reviewDate" to Timestamp.now(),
                "reviewComments" to comments,
            ),
        ).await()
        if (approve) deletePermanently(request.policyId, "Approved permanent deletion", admin)
    }
}

/**
 * Keeps the copies behind shared client folder links (sharedFolders/{token}) up to date, as
 * the website does: only the folder's name and its active policies' overviews, never premium,
 * commission, contact details or notes.
 */
object SharedFolders {
    private val OVERVIEW_FIELDS = listOf(
        "policyholderName", "policyNumber", "productType", "insuranceCompany", "registrationNo",
        "startDate", "expiryDate", "renewedForExpiry", "isOneTimePolicy",
    )

    fun changesOverview(fields: Collection<String>) = fields.any { it in OVERVIEW_FIELDS || it == "pdfLink" || it == "driveFileUrl" }

    fun overview(id: String, data: Map<String, Any?>): Map<String, Any> {
        val overview = mutableMapOf<String, Any?>("id" to id, "pdfLink" to (data["pdfLink"].asText().ifBlank { data["driveFileUrl"].asText() }))
        OVERVIEW_FIELDS.forEach { overview[it] = data[it] }
        return overview.filterValues { it != null && it != "" }.mapValues { it.value!! }
    }

    private suspend fun sharedCopy(folderData: Map<String, Any?>): Map<String, Any> {
        val ids = folderData["policyIds"].asStringList()
        val docs = ids.chunked(30).flatMap { chunk ->
            db.collection("policies").whereIn(com.google.firebase.firestore.FieldPath.documentId(), chunk).get().await().documents
        }
        return mapOf(
            "name" to folderData["name"].asText(),
            "policies" to docs.map { overview(it.id, it.data.orEmpty()) },
            "updatedAt" to Timestamp.now(),
        )
    }

    /** Rebuild a folder's link after it changed; folders not shared are skipped */
    suspend fun refresh(folderId: String) {
        runCatching {
            val folder = db.collection("clientFolders").document(folderId).get().await()
            val token = folder.getString("shareToken")
            if (!token.isNullOrBlank()) db.collection("sharedFolders").document(token).set(sharedCopy(folder.data.orEmpty())).await()
        }
    }

    /** After policies change: rebuild each shared folder holding them */
    suspend fun policiesChanged(policyIds: List<String>) {
        runCatching {
            val folders = policyIds.chunked(30).flatMap { chunk ->
                db.collection("clientFolders").whereArrayContainsAny("policyIds", chunk).get().await().documents
            }.distinctBy { it.id }
            folders.forEach { refresh(it.id) }
        }
    }

    /** Start sharing; a folder already shared keeps its link. Returns the token. */
    suspend fun share(folderId: String, actor: Actor?): String {
        val folder = db.collection("clientFolders").document(folderId).get().await()
        if (!folder.exists()) throw IllegalStateException("Folder not found")
        folder.getString("shareToken")?.takeIf { it.isNotBlank() }?.let { return it }
        val bytes = ByteArray(24).also { java.security.SecureRandom().nextBytes(it) }
        val token = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
            .replace('+', '-').replace('/', '_')
        val batch = db.batch()
        batch.set(db.collection("sharedFolders").document(token), sharedCopy(folder.data.orEmpty()))
        batch.update(
            folder.reference,
            mapOf("shareToken" to token, "sharedAt" to Timestamp.now()) +
                (actor?.let { mapOf("sharedByName" to it.displayName) } ?: emptyMap()),
        )
        batch.commit().await()
        return token
    }

    /** The link stops working at once; sharing again makes a new one */
    suspend fun stopSharing(folderId: String) {
        val folder = db.collection("clientFolders").document(folderId).get().await()
        val token = folder.getString("shareToken") ?: return
        val batch = db.batch()
        batch.delete(db.collection("sharedFolders").document(token))
        batch.update(
            folder.reference,
            mapOf("shareToken" to FieldValue.delete(), "sharedAt" to FieldValue.delete(), "sharedByName" to FieldValue.delete()),
        )
        batch.commit().await()
    }
}
