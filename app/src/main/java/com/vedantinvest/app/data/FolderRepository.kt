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

/** Where to file a policy: an existing folder, or a new one with this name */
sealed interface FolderTarget {
    data class Existing(val folderId: String) : FolderTarget
    data class New(val name: String) : FolderTarget
}

/** Client folders: a client's policies grouped together; a policy is in at most one folder */
object FolderRepository {
    private val folders get() = Firebase.firestore.collection("clientFolders")

    fun listen(): Flow<Result<List<ClientFolder>>> = callbackFlow {
        val registration = folders.orderBy("name", Query.Direction.ASCENDING).addSnapshotListener { snapshot, error ->
            if (error != null) trySend(Result.failure(error))
            else if (snapshot != null) trySend(Result.success(snapshot.documents.map { it.toClientFolder() }))
        }
        awaitClose { registration.remove() }
    }

    private fun creator(actor: Actor?) = actor?.let { mapOf("createdById" to it.userId, "createdByName" to it.displayName) }.orEmpty()

    /** A new policy (not in any folder yet) into a folder. Returns the folder's id. */
    suspend fun addNewPolicy(target: FolderTarget, policyId: String, actor: Actor?): String = when (target) {
        is FolderTarget.Existing -> {
            folders.document(target.folderId).update(mapOf("policyIds" to FieldValue.arrayUnion(policyId), "updatedAt" to Timestamp.now())).await()
            SharedFolders.refresh(target.folderId)
            target.folderId
        }
        is FolderTarget.New -> {
            val now = Timestamp.now()
            folders.add(mapOf("name" to target.name.trim(), "policyIds" to listOf(policyId), "createdAt" to now, "updatedAt" to now) + creator(actor)).await().id
        }
    }

    /** Files policies in one folder, taking each out of whatever folder held it before */
    suspend fun fileInFolder(target: FolderTarget, policyIds: List<String>, all: List<ClientFolder>, actor: Actor?) {
        val now = Timestamp.now()
        val moving = policyIds.toSet()
        val batch = Firebase.firestore.batch()
        val changed = mutableListOf<String>()
        all.forEach { folder ->
            val kept = folder.policyIds.filterNot { it in moving }
            val isTarget = target is FolderTarget.Existing && target.folderId == folder.id
            if (kept.size == folder.policyIds.size && !isTarget) return@forEach
            val next = if (isTarget) (kept + policyIds).distinct() else kept
            batch.update(folders.document(folder.id), mapOf("policyIds" to next, "updatedAt" to now))
            changed += folder.id
        }
        if (target is FolderTarget.New) {
            batch.set(folders.document(), mapOf("name" to target.name.trim(), "policyIds" to policyIds, "createdAt" to now, "updatedAt" to now) + creator(actor))
        }
        batch.commit().await()
        changed.forEach { SharedFolders.refresh(it) }
    }

    /** A renewal joins the folder of the term it renews */
    suspend fun fileRenewal(previousPolicyId: String, policyId: String) {
        folders.whereArrayContains("policyIds", previousPolicyId).get().await().documents.forEach { folder ->
            folder.reference.update(mapOf("policyIds" to FieldValue.arrayUnion(policyId), "updatedAt" to Timestamp.now())).await()
            SharedFolders.refresh(folder.id)
        }
    }

    suspend fun removePolicy(folder: ClientFolder, policyId: String) {
        folders.document(folder.id).update(mapOf("policyIds" to folder.policyIds - policyId, "updatedAt" to Timestamp.now())).await()
        SharedFolders.refresh(folder.id)
    }

    suspend fun rename(folderId: String, name: String) {
        folders.document(folderId).update(mapOf("name" to name.trim(), "updatedAt" to Timestamp.now())).await()
        SharedFolders.refresh(folderId)
    }

    suspend fun addDocument(folderId: String, document: StoredDocument) {
        folders.document(folderId).update(mapOf("documents" to FieldValue.arrayUnion(document.toMap()), "updatedAt" to Timestamp.now())).await()
    }

    suspend fun removeDocument(folder: ClientFolder, document: StoredDocument) {
        folders.document(folder.id).update(
            mapOf("documents" to folder.documents.filter { it.fileId != document.fileId }.map { it.toMap() }, "updatedAt" to Timestamp.now()),
        ).await()
        Files.delete(document.fileId)
    }

    /** The folder, its link and its own documents go; its policies stay */
    suspend fun delete(folder: ClientFolder) {
        SharedFolders.stopSharing(folder.id)
        folders.document(folder.id).delete().await()
        folder.documents.forEach { Files.delete(it.fileId) }
    }
}
