package com.vedantinvest.app.data

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import com.vedantinvest.app.domain.displayStoredDate
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Stay in Touch: one record per existing client (clientContacts/{clientKey}) with the dates
 * they were contacted, and their calls and notes in .../interactions. Same records and activity
 * logs as the website's clientContactService and interactionService ({ kind: 'client' }).
 */
object ClientContactRepository {
    private val db get() = Firebase.firestore
    private val contacts get() = db.collection("clientContacts")
    private fun interactions(clientKey: String) = contacts.document(clientKey).collection("interactions")

    private fun logEntry(clientKey: String, name: String, description: String, actor: Actor, newData: Map<String, Any?>) =
        ActivityLogs.entry("UPDATE", "CLIENT", clientKey, name, "$description by ${actor.displayName}", actor, newData = newData)

    fun listen(): Flow<Result<List<ClientContact>>> = callbackFlow {
        val registration = contacts.addSnapshotListener { snapshot, error ->
            if (error != null) trySend(Result.failure(error))
            else if (snapshot != null) trySend(Result.success(snapshot.documents.map { it.toClientContact() }))
        }
        awaitClose { registration.remove() }
    }

    fun listenInteractions(clientKey: String): Flow<List<Interaction>> = callbackFlow {
        val registration = interactions(clientKey).orderBy("createdAt", Query.Direction.DESCENDING).addSnapshotListener { snapshot, _ ->
            if (snapshot != null) {
                trySend(snapshot.documents.map { it.toInteraction() }
                    .sortedWith(compareByDescending<Interaction> { it.date }.thenByDescending { it.createdAt }))
            }
        }
        awaitClose { registration.remove() }
    }

    /** Set the next contact date by hand ("" goes back to the automatic one) */
    suspend fun setReminder(clientKey: String, name: String, date: String, actor: Actor) {
        val batch = db.batch()
        batch.set(
            contacts.document(clientKey),
            mapOf("name" to name, "nextFollowUpDate" to (date.ifEmpty { null } ?: FieldValue.delete()), "updatedAt" to Timestamp.now()),
            SetOptions.merge(),
        )
        batch.set(
            db.collection("activityLogs").document(),
            logEntry(
                clientKey, name,
                if (date.isNotEmpty()) "Reminder to contact $name set for ${displayStoredDate(date)}" else "Reminder to contact $name cleared",
                actor, mapOf("nextFollowUpDate" to date.ifEmpty { null }),
            ),
        )
        batch.commit().await()
    }

    /**
     * Log a call, message, meeting or note with a client. Calls, messages and meetings (not
     * notes) count towards their contacts this quarter. [nextFollowUpDate]: null leaves the
     * reminder, "" clears it (back to automatic), a date sets it.
     */
    suspend fun addContact(clientKey: String, name: String, type: String, summary: String, outcome: String?, date: String, actor: Actor, nextFollowUpDate: String?) {
        val now = Timestamp.now()
        val data = mapOf(
            "type" to type,
            "summary" to summary.trim(),
            "outcome" to outcome?.trim()?.ifEmpty { null },
            "date" to date,
            "by" to mapOf("userId" to actor.userId, "name" to actor.displayName),
            "createdAt" to now,
        ).withoutNulls()
        val update = mutableMapOf<String, Any>(
            "name" to name,
            "lastInteractionAt" to now,
            "lastInteractionSummary" to "${INTERACTION_TYPE_LABELS[type]}: ${summary.trim()}".take(200),
            "updatedAt" to now,
        )
        if (type != "note") update["contactDates"] = FieldValue.arrayUnion(date)
        if (nextFollowUpDate != null) update["nextFollowUpDate"] = nextFollowUpDate.ifEmpty { null } ?: FieldValue.delete()
        val batch = db.batch()
        batch.set(interactions(clientKey).document(), data)
        // The client's record is created with their first contact
        batch.set(contacts.document(clientKey), update, SetOptions.merge())
        batch.set(
            db.collection("activityLogs").document(),
            logEntry(clientKey, name, "${INTERACTION_TYPE_LABELS[type]} with $name logged", actor,
                mapOf("interaction" to data, "nextFollowUpDate" to nextFollowUpDate)),
        )
        batch.commit().await()
    }
}
