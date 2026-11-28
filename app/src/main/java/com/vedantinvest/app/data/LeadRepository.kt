package com.vedantinvest.app.data

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.firestore
import com.vedantinvest.app.domain.StageChange
import com.vedantinvest.app.domain.leadStageStamps
import com.vedantinvest.app.domain.stageLabel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date

/** The details typed in on the lead form */
data class LeadInput(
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
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "name" to name.trim(),
        "phone" to phone?.trim()?.ifEmpty { null },
        "email" to email?.trim()?.ifEmpty { null },
        "interestedIn" to interestedIn?.ifEmpty { null },
        "expectedPremium" to expectedPremium,
        "stage" to stage,
        "lostReason" to lostReason?.trim()?.ifEmpty { null },
        "leadSource" to leadSource?.trim()?.ifEmpty { null },
        "assignedTo" to assignedTo?.toMap(),
        "nextFollowUpDate" to nextFollowUpDate?.ifEmpty { null },
        "notes" to notes?.trim()?.ifEmpty { null },
    )
}

val INTERACTION_TYPE_LABELS = mapOf("call" to "Call", "whatsapp" to "WhatsApp", "email" to "Email", "meeting" to "Meeting", "note" to "Note")

/** CRM leads and their calls, messages and notes; same records as the website's leadService */
object LeadRepository {
    private val db get() = Firebase.firestore
    private val leads get() = db.collection("leads")

    private fun log(batch: WriteBatch, action: String, id: String, name: String, description: String, actor: Actor,
                    oldData: Map<String, Any?>? = null, newData: Map<String, Any?>? = null) {
        batch.set(
            db.collection("activityLogs").document(),
            ActivityLogs.entry(action, "LEAD", id, name, "$description by ${actor.displayName}", actor, oldData, newData),
        )
    }

    fun listen(): Flow<Result<List<Lead>>> = callbackFlow {
        val registration = leads.orderBy("createdAt", Query.Direction.DESCENDING).addSnapshotListener { snapshot, error ->
            if (error != null) trySend(Result.failure(error))
            else if (snapshot != null) trySend(Result.success(snapshot.documents.map { it.toLead() }))
        }
        awaitClose { registration.remove() }
    }

    suspend fun create(input: LeadInput, actor: Actor): String {
        val now = Timestamp.now()
        // Added straight at Quote sent, Negotiation, Won or Lost: the quote / close date is now
        val stamps = leadStageStamps("new", null, null, input.stage, now.toDate())
        val data = input.toMap() + mapOf(
            "quotedAt" to stamps.quotedAt?.let { now },
            "closedAt" to stamps.closedAt?.let { now },
        )
        val ref = leads.document()
        val batch = db.batch()
        batch.set(ref, (data + mapOf("createdAt" to now, "updatedAt" to now)).withoutNulls())
        log(batch, "CREATE", ref.id, input.name.trim(), "Lead ${input.name.trim()} created", actor, newData = data.withoutNulls())
        batch.commit().await()
        return ref.id
    }

    /**
     * Details only; stage changes go through [move]. Blank values clear the field. The quote and
     * close dates can be corrected here ([quotedAt], [closedAt]: null leaves them, a date sets it).
     */
    suspend fun update(lead: Lead, input: LeadInput, actor: Actor, quotedAt: Date? = null, closedAt: Date? = null, clearQuoted: Boolean = false, clearClosed: Boolean = false) {
        val fields = input.toMap() - setOf("stage", "lostReason")
        val changes = fields.mapValues { (_, value) -> value ?: FieldValue.delete() }.toMutableMap<String, Any>()
        when {
            quotedAt != null -> changes["quotedAt"] = Timestamp(quotedAt)
            clearQuoted -> changes["quotedAt"] = FieldValue.delete()
        }
        when {
            closedAt != null -> changes["closedAt"] = Timestamp(closedAt)
            clearClosed -> changes["closedAt"] = FieldValue.delete()
        }
        val name = input.name.trim().ifEmpty { lead.name }
        val batch = db.batch()
        batch.update(leads.document(lead.id), changes + ("updatedAt" to Timestamp.now()))
        log(batch, "UPDATE", lead.id, name, "Lead $name updated", actor, newData = fields.withoutNulls())
        batch.commit().await()
    }

    /** Apply a change checked by stageChange() */
    suspend fun move(lead: Lead, change: StageChange.Ok, actor: Actor) {
        val now = Timestamp.now()
        val stamps = leadStageStamps(lead.stage, lead.quotedAt, lead.closedAt, change.stage, now.toDate())
        val update = mutableMapOf<String, Any>(
            "stage" to change.stage,
            "lostReason" to (change.lostReason ?: FieldValue.delete()),
            "updatedAt" to now,
        )
        if (stamps.quotedAt != null) update["quotedAt"] = now
        if (stamps.closedAt != null) update["closedAt"] = now else if (stamps.clearClosed) update["closedAt"] = FieldValue.delete()
        val batch = db.batch()
        batch.update(leads.document(lead.id), update)
        log(
            batch, "UPDATE", lead.id, lead.name,
            "Lead ${lead.name} moved from ${stageLabel(lead.stage)} to ${stageLabel(change.stage)}" +
                (change.lostReason?.let { " ($it)" } ?: ""),
            actor,
            oldData = mapOf("stage" to lead.stage, "lostReason" to lead.lostReason),
            newData = mapOf("stage" to change.stage, "lostReason" to change.lostReason),
        )
        batch.commit().await()
    }

    /** A won lead's policy was added on Add Policy */
    suspend fun markConverted(lead: Lead, policyId: String, actor: Actor) {
        val now = Timestamp.now()
        val batch = db.batch()
        batch.update(leads.document(lead.id), mapOf("convertedPolicyId" to policyId, "convertedAt" to now, "updatedAt" to now))
        log(batch, "UPDATE", lead.id, lead.name, "Policy added for won lead ${lead.name}", actor, newData = mapOf("convertedPolicyId" to policyId))
        batch.commit().await()
    }

    /** Admin only (the database rules enforce it); its interactions go with it */
    suspend fun delete(lead: Lead, actor: Actor) {
        interactions(lead.id).get().await().documents.forEach { it.reference.delete().await() }
        val batch = db.batch()
        batch.delete(leads.document(lead.id))
        log(batch, "DELETE", lead.id, lead.name, "Lead ${lead.name} deleted", actor, oldData = mapOf("name" to lead.name, "stage" to lead.stage))
        batch.commit().await()
    }

    private fun interactions(leadId: String) = leads.document(leadId).collection("interactions")

    fun listenInteractions(leadId: String): Flow<List<Interaction>> = callbackFlow {
        val registration = interactions(leadId).orderBy("createdAt", Query.Direction.DESCENDING).addSnapshotListener { snapshot, _ ->
            if (snapshot != null) {
                trySend(snapshot.documents.map { it.toInteraction() }
                    .sortedWith(compareByDescending<Interaction> { it.date }.thenByDescending { it.createdAt }))
            }
        }
        awaitClose { registration.remove() }
    }

    /**
     * Log a contact and note it on the lead as their latest contact. [nextFollowUpDate]: null
     * leaves it, "" clears it, a date sets it.
     */
    suspend fun addInteraction(lead: Lead, type: String, summary: String, outcome: String?, date: String, actor: Actor, nextFollowUpDate: String?) {
        val now = Timestamp.now()
        val data = mapOf(
            "type" to type,
            "summary" to summary.trim(),
            "outcome" to outcome?.trim()?.ifEmpty { null },
            "date" to date,
            "by" to mapOf("userId" to actor.userId, "name" to actor.displayName),
            "createdAt" to now,
        ).withoutNulls()
        val batch = db.batch()
        batch.set(interactions(lead.id).document(), data)
        val leadUpdate = mutableMapOf<String, Any>(
            "lastInteractionAt" to now,
            "lastInteractionSummary" to "${INTERACTION_TYPE_LABELS[type]}: ${summary.trim()}".take(200),
            "updatedAt" to now,
        )
        if (nextFollowUpDate != null) leadUpdate["nextFollowUpDate"] = nextFollowUpDate.ifEmpty { FieldValue.delete() }
        batch.update(leads.document(lead.id), leadUpdate)
        log(batch, "UPDATE", lead.id, lead.name, "${INTERACTION_TYPE_LABELS[type]} with ${lead.name} logged", actor,
            newData = mapOf("interaction" to data, "nextFollowUpDate" to nextFollowUpDate))
        batch.commit().await()
    }
}

